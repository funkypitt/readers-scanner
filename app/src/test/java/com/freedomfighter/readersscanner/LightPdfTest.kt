package com.freedomfighter.readersscanner

import com.freedomfighter.readersscanner.data.LightPdf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File

class LightPdfTest {
    private val latin = Charsets.ISO_8859_1

    /** A picture's bytes: the writer never looks inside them, the shrinker does (BitmapFactory on the phone). */
    private fun page(w: Int, h: Int): ByteArray = ByteArray(w * h / 10).also { java.util.Random((w * 31 + h).toLong()).nextBytes(it) }

    /** The shrinker of the tests: half the size each way, a fifth of the bytes. */
    private fun shrink(b: ByteArray): LightPdf.Picture? =
        if (b.size < 60_000) LightPdf.Picture(b, 0, 0, 3)          // nothing to gain: the writer must leave it
        else LightPdf.Picture(b.copyOf(b.size / 5), 1240, 1754, 3)

    /** A PDF as Pdf.write lays it out, two pages, the picture's length direct or in an object of its own. */
    private fun pdf(f: File, pictures: List<ByteArray>, w: Int, h: Int, lengthApart: Boolean = false) {
        val out = ByteArrayOutputStream()
        val offsets = sortedMapOf<Int, Int>()
        fun str(s: String) = out.write(s.toByteArray(latin))
        fun obj(n: Int, body: () -> Unit) { offsets[n] = out.size(); str("$n 0 obj\n"); body(); str("\nendobj\n") }
        str("%PDF-1.4\n%\u00e2\u00e3\u00cf\u00d3\n")
        obj(1) { str("<< /Type /Catalog /Pages 2 0 R >>") }
        obj(2) { str("<< /Type /Pages /Count ${pictures.size} /Kids [ ${pictures.indices.joinToString(" ") { "${5 + it * 4} 0 R" }} ] >>") }
        obj(3) { str("<< /Title (Essai) /Producer (Reader's Scanner) >>") }
        obj(4) { str("<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>") }
        pictures.forEachIndexed { i, p ->
            val page = 5 + i * 4
            obj(page) { str("<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595.00 842.00] /Resources << /XObject << /Im0 ${page + 2} 0 R >> /Font << /F1 4 0 R >> >> /Contents ${page + 1} 0 R >>") }
            val draw = "q 595.00 0 0 842.00 0 0 cm /Im0 Do Q\nBT 3 Tr\n/F1 12 Tf 1 0 0 1 100 700 Tm (Facture page ${i + 1} ) Tj\nET"
            obj(page + 1) { str("<< /Length ${draw.length} >>\nstream\n$draw\nendstream") }
            obj(page + 2) {
                str("<< /Type /XObject /Subtype /Image /Width $w /Height $h /ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode /Length ${if (lengthApart) "${page + 3} 0 R" else p.size.toString()} >>\nstream\n")
                out.write(p); str("\nendstream")
            }
            obj(page + 3) { str(p.size.toString()) }
        }
        val xref = out.size()
        str("xref\n0 ${offsets.size + 1}\n0000000000 65535 f \n")
        offsets.values.forEach { str("%010d 00000 n \n".format(it)) }
        str("trailer\n<< /Size ${offsets.size + 1} /Root 1 0 R /Info 3 0 R >>\nstartxref\n$xref\n%%EOF\n")
        f.writeBytes(out.toByteArray())
    }

    /** Every object found where the cross-reference table says; the pictures' sizes and bytes. */
    private fun sound(f: File): List<Triple<Int, Int, ByteArray>> {
        val s = String(f.readBytes(), latin)
        val table = Regex("startxref\\s+(\\d+)").findAll(s).last().groupValues[1].toInt()
        assertTrue(s.startsWith("%PDF-1.4\n") && s.substring(table).startsWith("xref\n"))
        val lines = s.substring(table).lines()
        val count = lines[1].split(" ")[1].toInt()
        val pictures = ArrayList<Triple<Int, Int, ByteArray>>()
        for (n in 1 until count) {
            val at = lines[1 + n + 1].substring(0, 10).toInt()
            assertTrue("object $n", s.startsWith("$n 0 obj\n", at))
            val body = s.substring(at, s.indexOf("endobj", at))
            if ("/Subtype /Image" in body) {
                val length = Regex("/Length (\\d+)(?: 0 R)? >>").find(body)!!
                val count = if (" 0 R" in length.value) s.substring(s.indexOf("${length.groupValues[1]} 0 obj\n") + "${length.groupValues[1]} 0 obj\n".length).substringBefore("\n").toInt() else length.groupValues[1].toInt()
                val from = at + body.indexOf("stream\n") + 7
                assertTrue("picture $n ends where its length says", s.startsWith("\nendstream", from + count))
                pictures.add(Triple(Regex("/Width (\\d+)").find(body)!!.groupValues[1].toInt(), Regex("/Height (\\d+)").find(body)!!.groupValues[1].toInt(), s.substring(from, from + count).toByteArray(latin)))
            }
        }
        return pictures
    }

    @Test fun lighterAndStillSound() {
        val dir = createTempDir()
        try {
            val p = page(2480, 3508)
            for (apart in listOf(false, true)) {
                val src = File(dir, "doc.pdf"); val out = File(dir, "light.pdf")
                pdf(src, listOf(p, p), 2480, 3508, apart)
                assertTrue(LightPdf.write(src, out) { shrink(it) })
                assertTrue("${src.length()} → ${out.length()}", out.length() < src.length() / 3)
                val pictures = sound(out)
                assertEquals(2, pictures.size)
                assertEquals(1240, pictures[0].first); assertEquals(1754, pictures[0].second)
                assertTrue(pictures[1].third.contentEquals(p.copyOf(p.size / 5)))
                val text = String(out.readBytes(), latin)
                assertTrue("(Facture page 1 ) Tj" in text && "(Facture page 2 ) Tj" in text && "/MediaBox [0 0 595.00 842.00]" in text && "/Title (Essai)" in text)
                // made lighter once more: nothing to gain, every picture left as it is
                val again = File(dir, "again.pdf")
                assertTrue(LightPdf.write(out, again) { LightPdf.Picture(it, 1, 1, 3) })
                assertTrue(again.length() > 0.9 * out.length())
                assertEquals(1240, sound(again)[0].first)
            }
        } finally { dir.deleteRecursively() }
    }

    @Test fun whatIsNotOursIsLeftAlone() {
        val dir = createTempDir()
        try {
            val notPdf = File(dir, "page.jpg").apply { writeBytes(page(300, 400)) }
            val out = File(dir, "out.pdf")
            assertFalse(LightPdf.write(notPdf, out) { shrink(it) })
            assertFalse(out.exists()); assertFalse(File(out.path + ".tmp").exists())
            // a shrinker that cannot read the pictures: the same PDF, sound
            val src = File(dir, "doc.pdf"); pdf(src, listOf(page(1000, 1400)), 1000, 1400)
            assertTrue(LightPdf.write(src, out) { null })
            assertEquals(1000, sound(out)[0].first)
        } finally { dir.deleteRecursively() }
    }
}
