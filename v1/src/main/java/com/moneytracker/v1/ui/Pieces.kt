package com.moneytracker.v1.ui

import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.moneytracker.v1.R
import com.moneytracker.v1.domain.Art
import com.moneytracker.v1.domain.Heat
import com.moneytracker.v1.domain.Rupees
import com.moneytracker.v1.domain.Square

object Ink {
    val page = Color(0xFF0A0A0B)
    val text = Color(0xFFF5F5F3)
    val label = Color(0xFF94948D)
    val hint = Color(0xFF85857F)
    val gold = Color(0xFFD9A94C)
    val field = Color(0xFF17171A)
    val line = Color(0xFF242427)
    val bar = Color(0xFF5FB487)
    val good = Color(0xFF7CCBA1)
    val bad = Color(0xFFF0897D)

    val empty = Color(0xFF5C5C63)
    val none = Color(0xFF1A1A1D)
    val far = Color(0xFFFF8B7A)
}

/** One colour in four shades: the further over budget, the brighter. */
val Heat.shade: Color
    get() = when (this) {
        Heat.WITHIN -> Color(0xFF512D27)
        Heat.LITTLE -> Color(0xFF8A4338)
        Heat.OVER -> Color(0xFFD05848)
        Heat.FAR -> Ink.far
        Heat.EMPTY -> Ink.empty
        Heat.NONE -> Ink.none
    }

@OptIn(ExperimentalTextApi::class)
private fun sans(weight: Int) = Font(
    R.font.instrument_sans, FontWeight(weight),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight), FontVariation.width(100f)),
)

private val Sans = FontFamily(sans(400), sans(500))

fun words(size: TextUnit = 15.sp, color: Color = Ink.text, bold: Boolean = false, align: TextAlign = TextAlign.Start) = TextStyle(
    color = color, fontSize = size, lineHeight = size * 1.4f, fontFamily = Sans, textAlign = align,
    fontWeight = if (bold) FontWeight.Medium else FontWeight.Normal, fontFeatureSettings = "tnum",
)

@Composable
fun MoneyTheme(content: @Composable () -> Unit) = MaterialTheme(
    // Material draws only the calendar; everything else is drawn here.
    colorScheme = darkColorScheme(
        primary = Ink.gold, onPrimary = Ink.page, background = Ink.page, surface = Ink.page,
        surfaceContainerHigh = Ink.field, onSurface = Ink.text, onSurfaceVariant = Ink.label,
    ),
    content = content,
)

@Composable fun Body(text: String, modifier: Modifier = Modifier, bold: Boolean = false, color: Color = Ink.text) =
    Text(text, modifier, style = words(color = color, bold = bold))

@Composable fun Quiet(text: String, modifier: Modifier = Modifier) = Body(text, modifier, color = Ink.label)

@Composable fun Label(text: String, modifier: Modifier = Modifier) = Text(text, modifier, style = words(13.sp, Ink.label))

@Composable
fun Title(text: String, under: String? = null) = Column {
    Text(text, Modifier.semantics { heading() }, style = words(17.sp, bold = true))
    if (under != null) Quiet(under)
}

/** A screen: what scrolls, and one line of actions that stays in reach, above the keyboard. */
@Composable
fun Page(gap: Dp = 28.dp, error: String? = null, foot: (@Composable RowScope.() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) = Column {
    Column(
        Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp, 28.dp, 24.dp, 12.dp),
        Arrangement.spacedBy(gap), content = content,
    )
    if (error != null) Problem(error, Modifier.padding(horizontal = 24.dp, vertical = 4.dp))
    if (foot != null) Foot(foot)
}

@Composable
fun Foot(content: @Composable RowScope.() -> Unit) =
    Row(Modifier.fillMaxWidth().heightIn(min = 72.dp).padding(24.dp, 8.dp, 24.dp, 14.dp), Arrangement.SpaceBetween, Alignment.CenterVertically, content)

/** The one gold button of a screen. */
@Composable
fun Go(text: String, onClick: () -> Unit) = Box(
    Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(22.dp)).background(Ink.gold)
        .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 26.dp),
    Alignment.Center,
) { Body(text, bold = true, color = Ink.page) }

@Composable
fun Link(text: String, modifier: Modifier = Modifier, color: Color = Ink.gold, onClick: () -> Unit) = Box(
    modifier.heightIn(min = 44.dp).clickable(role = Role.Button, onClick = onClick), Alignment.CenterStart,
) { Body(text, color = color) }

@Composable fun SideLink(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) = Link(text, modifier, Ink.label, onClick)

@Composable
fun Problem(error: String, modifier: Modifier = Modifier) =
    Text(error, modifier.semantics { liveRegion = LiveRegionMode.Assertive }, style = words(color = Ink.bad))

@Composable
fun Bar(part: Long, whole: Long, color: Color = Ink.bar) = Box(Modifier.fillMaxWidth().height(2.dp).background(Ink.line)) {
    val share = if (whole > 0) (part.toFloat() / whole).coerceIn(0f, 1f) else if (part > 0) 1f else 0f
    Box(Modifier.fillMaxWidth(share).fillMaxHeight().background(color))
}

/** One of a few words to pick from. The picked one is underlined in gold, or [gold] itself. */
@Composable
fun Choice(text: String, on: Boolean, modifier: Modifier = Modifier, gold: Boolean = false, role: Role = Role.RadioButton, onPick: () -> Unit) = Box(
    modifier.heightIn(min = 44.dp).selectable(on, role = role, onClick = onPick), Alignment.CenterStart,
) {
    Body(
        text, color = if (!on) Ink.label else if (gold) Ink.gold else Ink.text,
        modifier = if (!on || gold) Modifier else Modifier.drawBehind {
            drawRect(Ink.gold, Offset(0f, size.height + 2.dp.toPx()), Size(size.width, 1.5.dp.toPx()))
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> Choices(options: List<Pair<T, String>>, picked: T?, modifier: Modifier = Modifier, end: Boolean = false, gold: Boolean = false, onPick: (T) -> Unit) =
    FlowRow(modifier.fillMaxWidth().selectableGroup(), if (end) Arrangement.spacedBy(20.dp, Alignment.End) else Arrangement.spacedBy(20.dp)) {
        options.forEach { (value, name) -> Choice(name, value == picked, gold = gold) { onPick(value) } }
    }

@Composable
fun ListRow(title: String, end: String, modifier: Modifier = Modifier, color: Color = Ink.text, endColor: Color = color, bold: Boolean = false, onClick: (() -> Unit)? = null) = Row(
    modifier.fillMaxWidth().heightIn(min = 44.dp)
        .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier.semantics(mergeDescendants = true) {}),
    Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
) {
    Body(title, Modifier.weight(1f), color = color)
    Body(end, bold = bold, color = endColor)
}

/** Where something is typed. [name] is what a screen reader calls it. */
@Composable
fun Input(
    value: String, onChange: (String) -> Unit, name: String, modifier: Modifier = Modifier, hint: String = "",
    money: Boolean = false, big: Boolean = false, link: Boolean = false, end: Boolean = false, focus: FocusRequester = remember { FocusRequester() },
) {
    val size = if (big) 44.sp else 15.sp
    val align = if (end) TextAlign.End else TextAlign.Start
    BasicTextField(
        value = value,
        onValueChange = { onChange(if (money) Rupees.clean(it) else it.take(if (link) 300 else 60)) },
        modifier = modifier.focusRequester(focus).semantics { contentDescription = name },
        singleLine = true,
        textStyle = words(size, bold = big, align = align),
        cursorBrush = SolidColor(Ink.gold),
        keyboardOptions = if (money) KeyboardOptions(keyboardType = KeyboardType.Decimal)
        else if (link) KeyboardOptions(keyboardType = KeyboardType.Uri)
        else KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        visualTransformation = if (money) GroupedRupees else VisualTransformation.None,
        decorationBox = { field ->
            Box(Modifier.fillMaxWidth().heightIn(min = 44.dp), if (end) Alignment.CenterEnd else Alignment.CenterStart) {
                if (value.isEmpty()) Text(hint.ifEmpty { if (money) "\u20B90" else "" }, style = words(size, Ink.hint, big, align), maxLines = 1)
                field()
            }
        },
    )
}

/** The one large amount of a form. With [start], typing can begin at once. */
@Composable
fun BigAmount(value: String, onChange: (String) -> Unit, name: String, start: Boolean = false) {
    val focus = remember { FocusRequester() }
    Input(value, onChange, name, Modifier.fillMaxWidth(), money = true, big = true, focus = focus)
    if (start) LaunchedEffect(Unit) { focus.requestFocus() }
}

/** A word on the left and what is typed for it on the right. Tapping either starts typing. */
@Composable
fun FieldRow(label: String, value: String, onChange: (String) -> Unit, hint: String = "", money: Boolean = false, quiet: Boolean = false) =
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
        val focus = remember { FocusRequester() }
        Body(label, Modifier.pointerInput(Unit) { detectTapGestures { focus.requestFocus() } }.clearAndSetSemantics {}, color = if (quiet) Ink.label else Ink.text)
        Input(value, onChange, label, Modifier.weight(1f), hint, money, end = true, focus = focus)
    }

/** A day as a small square. One with nothing entered is only an outline. */
@Composable
fun DaySquare(heat: Heat, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(2.dp)
    Box(modifier.aspectRatio(1f).then(if (heat == Heat.EMPTY) Modifier.border(1.dp, heat.shade, shape) else Modifier.background(heat.shade, shape)))
}

/** A boss. The words beside it say the same, so a screen reader skips the picture. */
@Composable
fun Boss(art: Art, side: Dp, gap: Dp, modifier: Modifier = Modifier) {
    val rows = art.squares.size / art.cols
    Canvas(modifier.size(side * art.cols + gap * (art.cols - 1), side * rows + gap * (rows - 1))) {
        art.squares.forEachIndexed { i, square ->
            val color = when (square) {
                Square.NONE -> return@forEachIndexed
                Square.GONE -> Ink.line
                Square.FRESH -> Ink.good
                Square.LEFT -> Ink.text
            }
            val step = (side + gap).toPx()
            drawRoundRect(color, Offset(i % art.cols * step, i / art.cols * step), Size(side.toPx(), side.toPx()), CornerRadius(side.toPx() / 5))
        }
    }
}

/** A day in the calendar. */
@Composable
fun DayCell(number: Int, heat: Heat, picked: Boolean, say: String, onPick: (() -> Unit)?) = Box(
    Modifier.fillMaxWidth().height(44.dp)
        .then(if (onPick != null) Modifier.selectable(picked, role = Role.Button, onClick = onPick) else Modifier)
        .clearAndSetSemantics { contentDescription = say },
    Alignment.Center,
) {
    if (picked) Box(Modifier.size(41.dp).border(1.5.dp, Ink.text, RoundedCornerShape(10.dp)))
    val shape = RoundedCornerShape(7.dp)
    Box(
        Modifier.size(34.dp).then(
            if (heat.counts) Modifier.background(heat.shade, shape) else if (heat == Heat.EMPTY) Modifier.border(1.dp, heat.shade, shape) else Modifier,
        ),
        Alignment.Center,
    ) {
        val ink = when (heat) {
            Heat.WITHIN, Heat.LITTLE -> Ink.text
            Heat.OVER, Heat.FAR -> Ink.page
            Heat.EMPTY -> Ink.label
            Heat.NONE -> Ink.hint
        }
        Text("$number", style = words(13.sp, ink))
    }
}

/** A weekday to switch on or off. */
@Composable
fun WeekdayDot(letter: String, name: String, on: Boolean, onTap: () -> Unit) = Box(
    Modifier.width(38.dp).height(44.dp).toggleable(on, role = Role.Switch) { onTap() }.semantics { contentDescription = name }, Alignment.Center,
) {
    Box(Modifier.size(32.dp).background(if (on) Ink.text else Ink.page, CircleShape), Alignment.Center) {
        Body(letter, Modifier.clearAndSetSemantics {}, color = if (on) Ink.page else Ink.label)
    }
}

/** Shows `100000.5` as `₹1,00,000.5` while the field keeps what was typed. */
object GroupedRupees : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val raw = text.text
        if (raw.isEmpty()) return TransformedText(text, OffsetMapping.Identity)
        val whole = raw.substringBefore('.')
        val shown = "\u20B9" + Rupees.group(whole) + raw.drop(whole.length)
        // Where each typed character ends up, so the cursor lands beside it.
        val places = shown.indices.filter { shown[it].isDigit() || shown[it] == '.' }
        return TransformedText(AnnotatedString(shown), object : OffsetMapping {
            override fun originalToTransformed(offset: Int) = if (offset == 0) 1 else places[offset - 1] + 1
            override fun transformedToOriginal(offset: Int) = places.count { it < offset }
        })
    }
}
