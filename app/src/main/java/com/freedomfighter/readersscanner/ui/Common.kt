package com.freedomfighter.readersscanner.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import com.freedomfighter.readersscanner.R
import androidx.compose.ui.res.stringResource

// ---------------------------------------------------------------------------------------------
// Text primitives. Everything on screen goes through these so the look stays uniform.
// ---------------------------------------------------------------------------------------------

@Composable
fun T(
    text: String,
    modifier: Modifier = Modifier,
    size: TextUnit = LocalTypo.current.tile,
    color: Color = LocalColors.current.fg,
    align: TextAlign = LocalTypo.current.textAlign,
    maxLines: Int = Int.MAX_VALUE,
    lineHeightMul: Float = 1.25f,
    softWrap: Boolean = true
) {
    BasicText(
        text = text,
        modifier = modifier,
        style = TextStyle(
            color = color,
            fontFamily = LocalTypo.current.family,
            fontWeight = LocalTypo.current.weight,
            fontSize = size,
            lineHeight = size * lineHeightMul,
            textAlign = align
        ),
        maxLines = maxLines,
        softWrap = softWrap,
        overflow = if (softWrap) TextOverflow.Ellipsis else TextOverflow.Clip
    )
}

@Composable
fun Small(text: String, modifier: Modifier = Modifier, color: Color = LocalColors.current.dim, maxLines: Int = 2, align: TextAlign = LocalTypo.current.textAlign) =
    T(text, modifier, size = LocalTypo.current.small, color = color, maxLines = maxLines, align = align)

/** Hairline rule in the foreground colour; with tiles, the rows are set apart by space instead. */
@Composable
fun Rule(modifier: Modifier = Modifier, color: Color = LocalColors.current.rule) {
    if (LocalColors.current.tiles) { Spacer(modifier.height(4.dp)); return }
    val c = color
    Canvas(modifier.fillMaxWidth().height(1.dp)) { drawRect(c) }
}

/** Padding used by every text row. */
val rowPadH = 28.dp
val rowPadV = 20.dp

/** Tiles: the margin around a card, its inner padding, its corner. */
val tileGap = 12.dp
val tileCorner = 18.dp

/** True inside a sheet or a card: the rows in it are flat, the card is the surface. */
val LocalInTile = compositionLocalOf { false }

/** Cards side by side: a card drops half of its page margin on the side it shares with a neighbour. */
data class CardEdges(val start: Boolean = true, val end: Boolean = true)
val LocalCardEdges = compositionLocalOf { CardEdges() }

/** Wrap each card of a row: the first one with `end = false`, the last with `start = false`, the middle ones with both false. */
@Composable
fun Side(start: Boolean = true, end: Boolean = true, content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalCardEdges provides CardEdges(start, end), content = content)

/** The horizontal margins of a card on the page: full at the page edge, half towards a neighbour. */
@Composable
fun cardMargins(): PaddingValues {
    val e = LocalCardEdges.current
    return PaddingValues(start = if (e.start) tileGap else tileGap / 2, end = if (e.end) tileGap else tileGap / 2)
}

/**
 * The card of a hand-made tappable block (not a TextRow): margin, rounded corners, surface; nothing
 * in the inks. The side margins come from [cardMargins] (half towards a neighbour, see [Side]);
 * [horizontal] overrides both for the cells of a grid or the pills of a chip row.
 */
@Composable
fun Modifier.tileCard(bg: Color = LocalColors.current.tile, vertical: Dp = 4.dp, horizontal: Dp? = null): Modifier {
    if (!LocalColors.current.tiles || LocalInTile.current) return this
    val m = cardMargins()
    val start = horizontal ?: m.calculateStartPadding(LayoutDirection.Ltr)
    val end = horizontal ?: m.calculateEndPadding(LayoutDirection.Ltr)
    return this.padding(start = start, end = end, top = vertical, bottom = vertical).clip(RoundedCornerShape(tileCorner)).background(bg)
}

/** The press colour of a card under the finger, from the source its clickable was given. */
@Composable
fun pressedTile(interaction: MutableInteractionSource): Color {
    val pressed by interaction.collectIsPressedAsState()
    val colors = LocalColors.current
    return if (pressed) colors.press else colors.tile
}

fun Modifier.noRippleClickable(enabled: Boolean = true, onClick: () -> Unit): Modifier = this.then(
    Modifier.clickable(
        interactionSource = MutableInteractionSource(),
        indication = null,
        enabled = enabled,
        onClick = onClick
    )
)

/** A tappable line of text — the universal control of this launcher. */
@Composable
fun TextRow(
    text: String,
    modifier: Modifier = Modifier,
    inverted: Boolean = false,
    secondary: String? = null,
    size: TextUnit = LocalTypo.current.tile,
    color: Color? = null,
    onClick: (() -> Unit)? = null
) {
    val colors = LocalColors.current
    val tiles = colors.tiles
    val inTile = LocalInTile.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val bg = when {
        inverted -> colors.accent
        tiles && pressed && onClick != null -> colors.press
        tiles && !inTile -> colors.tile
        else -> Color.Transparent
    }
    val fg = color ?: if (inverted) colors.onAccent else colors.fg
    val dim = if (inverted) colors.onAccent.copy(alpha = 0.6f) else (color?.copy(alpha = 0.6f) ?: colors.dim)
    // a card: outer margin, rounded, then the same text inset as the page's free text
    val m = cardMargins()
    val shape = if (tiles) Modifier.padding(
        start = if (inTile) 0.dp else m.calculateStartPadding(LayoutDirection.Ltr),
        end = if (inTile) 0.dp else m.calculateEndPadding(LayoutDirection.Ltr),
        top = if (inTile) 0.dp else 4.dp, bottom = if (inTile) 0.dp else 4.dp
    ).clip(RoundedCornerShape(if (inTile) 0.dp else tileCorner)) else Modifier
    Column(
        modifier
            .fillMaxWidth()
            .then(shape)
            .background(bg)
            .then(if (onClick != null) Modifier.clickable(interactionSource = interaction, indication = null, onClick = onClick) else Modifier)
            .padding(horizontal = if (tiles && !inTile) rowPadH - tileGap else rowPadH, vertical = rowPadV * 0.7f)
    ) {
        T(text, size = size, color = fg, maxLines = 1)
        if (secondary != null) Small(secondary, color = dim, maxLines = 1)
    }
}

/** Title line at the top of a screen. Tapping it goes back. */
@Composable
fun ScreenTitle(title: String, onBack: (() -> Unit)?, trailing: String? = null, onTrailing: (() -> Unit)? = null, onTitle: (() -> Unit)? = null) {
    val colors = LocalColors.current
    Row(
        Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(horizontal = rowPadH, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            Modifier.weight(1f).then(
                if (onBack != null) Modifier.noRippleClickable(onClick = onBack)
                else if (onTitle != null) Modifier.noRippleClickable(onClick = onTitle) else Modifier
            ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (onBack != null) {
                T("←", size = LocalTypo.current.title, color = colors.dim, align = TextAlign.Start)
                Spacer(Modifier.height(0.dp).padding(horizontal = 8.dp))
            }
            T(title, size = LocalTypo.current.title, color = colors.dim, maxLines = 1, align = TextAlign.Start)
        }
        if (trailing != null) {
            T(
                trailing,
                Modifier.then(if (onTrailing != null) Modifier.noRippleClickable(onClick = onTrailing) else Modifier),
                size = LocalTypo.current.title,
                align = TextAlign.End
            )
        }
    }
    Rule()
}

/** Title line with several actions on the right (search, menu…). */
@Composable
fun ScreenTitleActions(title: String, onBack: (() -> Unit)?, actions: List<Pair<String, () -> Unit>>, onTitle: (() -> Unit)? = null, asked: Boolean = false) {
    val colors = LocalColors.current
    // A title that can be changed is a field: underlined, in the ink of what is written (dim
    // while it only asks for a name), and a touch on it opens it. « ← » alone goes back.
    if (onTitle != null) {
        Row(
            Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.statusBars).padding(start = rowPadH, end = rowPadH - 10.dp, top = 14.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (onBack != null) T("←  ", Modifier.noRippleClickable(onClick = onBack), size = LocalTypo.current.title, color = colors.dim, align = TextAlign.Start, maxLines = 1)
            val line = colors.dim
            T(title, Modifier.weight(1f).noRippleClickable(onClick = onTitle)
                .drawBehind { drawLine(line, Offset(0f, size.height + 4.dp.toPx()), Offset(size.width, size.height + 4.dp.toPx()), 1.dp.toPx()) },
                size = LocalTypo.current.title, color = if (asked) colors.dim else colors.fg, maxLines = 1, align = TextAlign.Start)
            actions.forEach { (label, action) ->
                T(label, Modifier.noRippleClickable(onClick = action).padding(horizontal = 10.dp), size = LocalTypo.current.title, align = TextAlign.End, maxLines = 1)
            }
        }
        Rule()
        return
    }
    Row(
        Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.statusBars).padding(start = rowPadH, end = rowPadH - 10.dp, top = 14.dp, bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(Modifier.weight(1f).then(if (onBack != null) Modifier.noRippleClickable(onClick = onBack) else Modifier), verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) T("←  ", size = LocalTypo.current.title, color = colors.dim, align = TextAlign.Start, maxLines = 1)
            T(title, size = LocalTypo.current.title, color = colors.dim, maxLines = 1, align = TextAlign.Start)
        }
        actions.forEach { (label, action) ->
            T(label, Modifier.noRippleClickable(onClick = action).padding(horizontal = 10.dp), size = LocalTypo.current.title, align = TextAlign.End, maxLines = 1)
        }
    }
    Rule()
}

/** Full-screen page frame with the theme background. */
@Composable
fun Page(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().background(LocalColors.current.bg)) { content() }
}

// ---------------------------------------------------------------------------------------------
// Menus and prompts: text-only bottom sheets.
// ---------------------------------------------------------------------------------------------

data class MenuItem(val label: String, val secondary: String? = null, val action: () -> Unit)

/**
 * A menu is a sheet of text lines anchored at the bottom, above a scrim.
 * Tapping outside or pressing back dismisses it.
 */
@Composable
fun TextMenu(title: String?, items: List<MenuItem>, onDismiss: () -> Unit, footer: List<MenuItem> = emptyList()) {
    val colors = LocalColors.current
    BackHandler(onBack = onDismiss)
    Box(
        Modifier
            .fillMaxSize()
            .background(colors.bg.copy(alpha = 0.6f))
            .noRippleClickable(onClick = onDismiss)
    ) {
        val tiles = colors.tiles
        CompositionLocalProvider(LocalInTile provides true) {
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .then(if (tiles) Modifier.padding(horizontal = tileGap).clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)) else Modifier)
                .background(if (tiles) colors.tile else colors.bg)
                .noRippleClickable { }
                .windowInsetsPadding(WindowInsets.navigationBars)
        ) {
            if (tiles) Spacer(Modifier.height(10.dp)) else Rule(color = colors.fg)
            if (title != null) {
                Small(title, Modifier.padding(horizontal = rowPadH).padding(top = 14.dp, bottom = 2.dp), maxLines = 1)
            }
            Column(Modifier.verticalScroll(rememberScrollState())) {
                items.forEach { item ->
                    TextRow(item.label, secondary = item.secondary, onClick = {
                        // the item first: it may open a prompt that the menu's closing must not dismiss
                        item.action()
                        onDismiss()
                    })
                }
                if (footer.isNotEmpty()) {
                    // tiles: a hairline in the pressed colour, where the inks draw a rule
                    if (tiles) { if (items.isNotEmpty()) Canvas(Modifier.fillMaxWidth().padding(horizontal = rowPadH, vertical = 6.dp).height(1.dp)) { drawRect(colors.press) } }
                    else Rule(Modifier.padding(vertical = 6.dp))
                    footer.forEach { item ->
                        TextRow(item.label, secondary = item.secondary, size = LocalTypo.current.title, onClick = {
                            item.action()
                            onDismiss()
                        })
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
        }
        }
    }
}

/** Single-line text prompt. [selectAll]: a pre-filled value opens selected, the first key replaces it. */
@Composable
fun TextPrompt(
    title: String,
    initial: String = "",
    confirm: String = stringResource(R.string.action_ok),
    password: Boolean = false,
    selectAll: Boolean = false,
    allowEmpty: Boolean = false,
    capitalize: Boolean = false,
    onDone: (String) -> Unit,
    onCancel: () -> Unit
) {
    val colors = LocalColors.current
    val typo = LocalTypo.current
    var value by remember { mutableStateOf(androidx.compose.ui.text.input.TextFieldValue(initial, androidx.compose.ui.text.TextRange(if (selectAll) 0 else initial.length, initial.length))) }
    val focus = remember { FocusRequester() }
    val ok = allowEmpty || value.text.isNotBlank()
    fun done() { if (ok) onDone(value.text.trim()) }
    BackHandler(onBack = onCancel)
    LaunchedEffect(Unit) { focus.requestFocus() }
    // Centred in whatever the keyboard leaves free, never under it.
    Box(
        Modifier
            .fillMaxSize()
            .background(colors.bg.copy(alpha = 0.6f))
            .noRippleClickable(onClick = onCancel)
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars)
            .imePadding()
    ) {
        val tiles = colors.tiles
        CompositionLocalProvider(LocalInTile provides true) {
        Column(
            Modifier
                .align(Alignment.Center)
                .fillMaxWidth()
                .then(if (tiles) Modifier.padding(horizontal = tileGap).clip(RoundedCornerShape(28.dp)) else Modifier)
                .background(if (tiles) colors.tile else colors.bg)
                .noRippleClickable { }
        ) {
            if (tiles) Spacer(Modifier.height(10.dp)) else Rule(color = colors.fg)
            Small(title, Modifier.padding(horizontal = rowPadH).padding(top = 14.dp), maxLines = 3)
            BasicTextField(
                value = value,
                onValueChange = { value = it },
                modifier = Modifier.fillMaxWidth().padding(horizontal = rowPadH, vertical = 10.dp).focusRequester(focus),
                singleLine = true,
                textStyle = TextStyle(color = colors.fg, fontFamily = typo.family, fontWeight = typo.weight, fontSize = typo.tile),
                cursorBrush = SolidColor(colors.fg),
                keyboardOptions = KeyboardOptions(
                    imeAction = ImeAction.Done,
                    keyboardType = if (password) androidx.compose.ui.text.input.KeyboardType.Password else androidx.compose.ui.text.input.KeyboardType.Text,
                    capitalization = if (capitalize && !password) androidx.compose.ui.text.input.KeyboardCapitalization.Sentences else androidx.compose.ui.text.input.KeyboardCapitalization.None
                ),
                visualTransformation = if (password) androidx.compose.ui.text.input.PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
                keyboardActions = KeyboardActions(onAny = { done() })
            )
            Rule()
            Row(Modifier.fillMaxWidth()) {
                Box(Modifier.weight(1f)) { TextRow(stringResource(R.string.action_cancel), onClick = onCancel) }
                Box(Modifier.weight(1f)) { TextRow(confirm, inverted = ok, onClick = { done() }) }
            }
            if (tiles) Spacer(Modifier.height(6.dp)) else Rule(color = colors.fg)
        }
        }
    }
}

@Composable
fun ReaderTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    imeAction: ImeAction = ImeAction.Search,
    onImeAction: () -> Unit = {},
    password: Boolean = false,
    keyboard: androidx.compose.ui.text.input.KeyboardType = androidx.compose.ui.text.input.KeyboardType.Text,
    capitalize: Boolean = false
) {
    val colors = LocalColors.current
    val typo = LocalTypo.current
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        singleLine = true,
        textStyle = TextStyle(color = colors.fg, fontFamily = typo.family, fontWeight = typo.weight, fontSize = typo.tile),
        cursorBrush = SolidColor(colors.fg),
        keyboardOptions = KeyboardOptions(imeAction = imeAction, keyboardType = if (password) androidx.compose.ui.text.input.KeyboardType.Password else keyboard,
            capitalization = if (capitalize) androidx.compose.ui.text.input.KeyboardCapitalization.Sentences else androidx.compose.ui.text.input.KeyboardCapitalization.None),
        visualTransformation = if (password) androidx.compose.ui.text.input.PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
        keyboardActions = KeyboardActions(onAny = { onImeAction() }),
        decorationBox = { inner ->
            Box {
                if (value.isEmpty()) T(placeholder, color = colors.dim, align = TextAlign.Start)
                inner()
            }
        }
    )
}

@Composable
fun VSpace(h: Dp) = Spacer(Modifier.height(h))

/** Tap and long press on the same row, without ripple. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
fun Modifier.pressable(onClick: () -> Unit, onLongPress: () -> Unit, interaction: MutableInteractionSource = MutableInteractionSource()): Modifier = this.then(
    Modifier.combinedClickable(interactionSource = interaction, indication = null, onLongClick = onLongPress, onClick = onClick)
)

/** One haptic tick, if enabled. */
@Composable
fun rememberTick(): () -> Unit {
    val haptic = LocalHapticFeedback.current
    val enabled = LocalHaptics.current
    return remember(enabled) { { if (enabled) haptic.performHapticFeedback(HapticFeedbackType.LongPress) } }
}
