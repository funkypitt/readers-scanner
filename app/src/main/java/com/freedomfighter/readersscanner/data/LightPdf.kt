package com.freedomfighter.readersscanner.data

import java.io.File
import java.io.RandomAccessFile

/**
 * A copy of a PDF light enough to be sent: the same pages at the same size, the same text under
 * them, and each page's picture smaller and compressed harder. Only the pictures are rewritten,
 * every other object is carried over byte for byte. It reads the PDFs made here, by Tesseract
 * and by the desktop app (a plain cross-reference table, pictures in JPEG); the same method as
 * the desktop app's `lighter_pdf`.
 */
object LightPdf {
    /** An A4 sheet at 150 dots per inch. */
    const val SIDE = 1754
    const val QUALITY = 50

    /** A picture made smaller: its JPEG, its size, and 1 component (grey) or 3 (colour). */
    class Picture(val jpeg: ByteArray, val width: Int, val height: Int, val components: Int)

    private val latin = Charsets.ISO_8859_1

    /**
     * Writes [out] from [src], every picture passed through [shrink] (null: left as it is).
     * False, and nothing written, for a PDF not made as ours are.
     */
    fun write(src: File, out: File, shrink: (ByteArray) -> Picture?): Boolean {
        val tmp = File(out.path + ".tmp")
        val ok = runCatching { RandomAccessFile(src, "r").use { f -> rewrite(f, tmp, shrink) } }.getOrDefault(false)
        if (!ok) { tmp.delete(); return false }
        out.delete()
        return tmp.renameTo(out)
    }

    private fun rewrite(f: RandomAccessFile, tmp: File, shrink: (ByteArray) -> Picture?): Boolean {
        val size = f.length()
        fun read(from: Long, count: Int): ByteArray { val b = ByteArray(count); f.seek(from); f.readFully(b); return b }
        val tailFrom = maxOf(0L, size - 2048)
        val tail = String(read(tailFrom, (size - tailFrom).toInt()), latin)
        val table = Regex("startxref\\s+(\\d+)").findAll(tail).lastOrNull()?.groupValues?.get(1)?.toLong() ?: return false
        if (table <= 0 || table >= size || size - table > 8_000_000) return false
        val end = String(read(table, (size - table).toInt()), latin)
        val trailerAt = end.indexOf("trailer")
        if (!end.startsWith("xref") || trailerAt < 0) return false
        val trailer = end.substring(trailerAt)
        val root = Regex("/Root\\s+(\\d+)\\s+0\\s+R").find(trailer)?.groupValues?.get(1) ?: return false
        val info = Regex("/Info\\s+(\\d+)\\s+0\\s+R").find(trailer)?.groupValues?.get(1)
        if ("/Prev" in trailer || "/Encrypt" in trailer) return false
        val words = end.substring(4, trailerAt).trim().split(Regex("\\s+"))
        val offsets = HashMap<Int, Long>()
        var i = 0
        while (i + 1 < words.size) {
            val first = words[i].toInt(); val count = words[i + 1].toInt(); i += 2
            for (n in first until first + count) {
                if (words[i + 2] == "n") offsets[n] = words[i].toLong()
                i += 3
            }
        }
        if (offsets.isEmpty()) return false
        val order = offsets.entries.sortedBy { it.value }
        val ends = order.drop(1).map { it.value } + table
        fun whole(n: Int): ByteArray? {
            val at = order.indexOfFirst { it.key == n }
            return if (at < 0) null else read(order[at].value, (ends[at] - order[at].value).toInt())
        }
        /** A length written in the picture's description, or in an object of its own. */
        fun number(ref: String): Int? =
            if ("R" !in ref) ref.trim().toIntOrNull()
            else whole(ref.trim().split(Regex("\\s+"))[0].toInt())?.let { Regex("obj\\s+(\\d+)").find(String(it, latin))?.groupValues?.get(1)?.toIntOrNull() }

        val where = HashMap<Int, Long>()
        tmp.outputStream().buffered(1 shl 16).use { o ->
            var pos = 0L
            fun put(b: ByteArray) { o.write(b); pos += b.size }
            fun put(s: String) = put(s.toByteArray(latin))
            val first = String(read(0, minOf(size, 16L).toInt()), latin).substringBefore('\n').trimEnd('\r')
            put(if (first.startsWith("%PDF-")) first + "\n" else "%PDF-1.5\n")
            put("%\u00e2\u00e3\u00cf\u00d3\n")
            for ((at, entry) in order.withIndex()) {
                val n = entry.key
                val body = read(entry.value, (ends[at] - entry.value).toInt())
                val head = String(body, 0, minOf(body.size, 4096), latin)
                val start = Regex("^\\s*$n\\s+0\\s+obj").find(head) ?: return false
                where[n] = pos
                val stream = Regex(">>\\s*stream\\r?\\n").find(head, start.range.last + 1)
                val lighter = stream?.let { s ->
                    val about = head.substring(start.range.last + 1, s.range.first + 2)
                    val length = Regex("/Length\\s+(\\d+(?:\\s+0\\s+R)?)").find(about)
                    val space = Regex("/ColorSpace\\s*/Device(RGB|Gray)\\b").find(about)
                    val count = length?.let { number(it.groupValues[1]) }
                    if (!Regex("/Subtype\\s*/Image").containsMatchIn(about) || !Regex("/Filter\\s*(?:\\[\\s*)?/DCTDecode\\s*(?:]|/|>|\\s)").containsMatchIn(about)
                        || "/SMask" in about || length == null || space == null || count == null || s.range.last + 1 + count > body.size) null
                    else shrink(body.copyOfRange(s.range.last + 1, s.range.last + 1 + count))?.takeIf { it.jpeg.size <= 0.9 * count }?.let { p ->
                        var a = about.replaceFirst(Regex("/Width\\s+\\d+"), "/Width ${p.width}").replaceFirst(Regex("/Height\\s+\\d+"), "/Height ${p.height}")
                        a = a.replace(length.value, "/Length ${p.jpeg.size}").replace(space.value, if (p.components == 1) "/ColorSpace /DeviceGray" else "/ColorSpace /DeviceRGB")
                        a to p.jpeg
                    }
                }
                if (lighter == null) {
                    put(body)
                    if (body.isNotEmpty() && body.last() != '\n'.code.toByte()) put("\n")
                } else {
                    put("$n 0 obj\n" + lighter.first.trimStart() + "\nstream\n"); put(lighter.second); put("\nendstream\nendobj\n")
                }
            }
            val xref = pos
            val count = (where.keys.maxOrNull() ?: 0) + 1
            put("xref\n0 $count\n")
            for (n in 0 until count) put(where[n]?.let { "%010d 00000 n \n".format(it) } ?: "0000000000 65535 f \n")
            put("trailer\n<< /Size $count /Root $root 0 R" + (info?.let { " /Info $it 0 R" } ?: "") + " >>\nstartxref\n$xref\n%%EOF\n")
        }
        return true
    }
}
