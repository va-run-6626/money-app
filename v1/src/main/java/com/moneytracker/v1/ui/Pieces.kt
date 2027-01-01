package com.moneytracker.v1.ui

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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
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
import com.moneytracker.v1.domain.Rupees

object Ink {
    val page = Color(0xFF0A0A0B)
    val text = Color(0xFFF5F5F3)
    val label = Color(0xFFA9A9A2)
    val hint = Color(0xFF8F8F89)
    val gold = Color(0xFFD9A94C)
    val field = Color(0xFF17171A)
    val outline = Color(0xFF55555A)
    val line = Color(0xFF2A2A2D)
    val bar = Color(0xFF5FB487)
    val good = Color(0xFF7CCBA1)
    val bad = Color(0xFFF0897D)
}

@OptIn(ExperimentalTextApi::class)
private fun sans(weight: Int) = Font(
    R.font.instrument_sans, FontWeight(weight),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight), FontVariation.width(100f)),
)

private val Sans = FontFamily(sans(400), sans(600))

fun words(size: TextUnit = 16.sp, color: Color = Ink.text, bold: Boolean = false) = TextStyle(
    color = color, fontSize = size, lineHeight = size * 1.35f, fontFamily = Sans,
    fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal, fontFeatureSettings = "tnum",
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

@Composable fun Body(text: String, modifier: Modifier = Modifier, bold: Boolean = false, color: Color = Ink.text, align: TextAlign = TextAlign.Start) =
    Text(text, modifier, style = words(color = color, bold = bold), textAlign = align)

@Composable fun Label(text: String, modifier: Modifier = Modifier) = Text(text, modifier, style = words(14.sp, Ink.label))

@Composable fun Title(text: String) =
    Text(text, Modifier.semantics { heading() }, style = words(24.sp, bold = true))

@Composable
fun Group(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) =
    Column(modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp), content = content)

/** A screen: what scrolls, and what stays in reach at the bottom, above the keyboard. */
@Composable
fun Page(foot: @Composable ColumnScope.() -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Column {
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp, 20.dp, 20.dp, 16.dp),
            Arrangement.spacedBy(20.dp), content = content,
        )
        Foot(foot)
    }
}

@Composable
fun Foot(content: @Composable ColumnScope.() -> Unit) {
    Line()
    Column(Modifier.fillMaxWidth().padding(20.dp, 12.dp, 20.dp, 12.dp), Arrangement.spacedBy(8.dp), content = content)
}

@Composable fun Line() = Box(Modifier.fillMaxWidth().height(1.dp).background(Ink.line))

private val Round = RoundedCornerShape(10.dp)
private val Small = RoundedCornerShape(8.dp)

@Composable
fun MainButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) = Box(
    modifier.fillMaxWidth().heightIn(min = 52.dp).clip(Round).background(Ink.gold).clickable(role = Role.Button, onClick = onClick),
    Alignment.Center,
) { Body(text, bold = true, color = Ink.page) }

@Composable
fun SideButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) = Box(
    modifier.heightIn(min = 52.dp).clip(Round).border(1.dp, Ink.outline, Round).clickable(role = Role.Button, onClick = onClick),
    Alignment.Center,
) { Body(text) }

@Composable
fun Link(text: String, color: Color = Ink.gold, onClick: () -> Unit) = Box(
    Modifier.heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onClick), Alignment.CenterStart,
) { Body(text, color = color) }

/** The two buttons every form ends with, and above them what is stopping a save. */
@Composable
fun ColumnScope.FormFoot(error: String?, back: String, onBack: () -> Unit, save: String, onSave: () -> Unit) {
    Problem(error)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SideButton(back, Modifier.width(100.dp), onBack)
        MainButton(save, Modifier.weight(1f), onSave)
    }
}

@Composable
fun Problem(error: String?) {
    if (error != null) Text(error, Modifier.semantics { liveRegion = LiveRegionMode.Assertive }, style = words(15.sp, Ink.bad))
}

@Composable
fun Message(text: String) =
    Text(text, Modifier.fillMaxWidth().clip(Small).background(Ink.field).padding(12.dp), style = words(15.sp))

@Composable
fun Bar(part: Long, whole: Long) = Box(
    Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(Ink.line),
) {
    val share = if (whole > 0) (part.toFloat() / whole).coerceIn(0f, 1f) else 0f
    Box(Modifier.fillMaxWidth(share).fillMaxHeight().background(Ink.bar))
}

@Composable
fun Choice(text: String, on: Boolean, modifier: Modifier = Modifier, onPick: () -> Unit) = Box(
    modifier.heightIn(min = 48.dp).clip(Small).background(if (on) Ink.text else Ink.page)
        .border(1.dp, if (on) Ink.text else Ink.outline, Small)
        .selectable(on, role = Role.RadioButton, onClick = onPick).padding(horizontal = 14.dp, vertical = 8.dp),
    Alignment.Center,
) { Body(text, bold = on, color = if (on) Ink.page else Ink.text, align = TextAlign.Center) }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> Choices(label: String, options: List<Pair<T, String>>, picked: T?, onPick: (T) -> Unit) = Group {
    Label(label)
    FlowRow(Modifier.selectableGroup(), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) {
        options.forEach { (value, name) -> Choice(name, value == picked) { onPick(value) } }
    }
}

@Composable
fun ListRow(title: String, end: String, sub: String? = null, bold: Boolean = false, onClick: (() -> Unit)? = null) {
    Column {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp)
                .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
                .padding(vertical = 8.dp),
            Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Body(title, bold = bold)
                if (sub != null) Label(sub)
            }
            Body(end, bold = bold)
        }
        Line()
    }
}

/** [name] is what a screen reader calls the field, for when there is no [label] above it. */
@Composable
fun Field(
    value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier,
    label: String? = null, name: String = label.orEmpty(), hint: String = "", money: Boolean = false, big: Boolean = false, link: Boolean = false,
) = Column(modifier, Arrangement.spacedBy(6.dp)) {
    val focus = remember { FocusRequester() }
    // Tapping the label starts typing, as tapping the box does. The field itself carries the name.
    if (label != null) {
        Label(label, Modifier.fillMaxWidth().pointerInput(Unit) { detectTapGestures { focus.requestFocus() } }.clearAndSetSemantics {})
    }
    BasicTextField(
        value = value,
        onValueChange = { onChange(if (money) Rupees.clean(it) else it.take(if (link) 300 else 60)) },
        modifier = Modifier.fillMaxWidth().focusRequester(focus).semantics { contentDescription = name },
        singleLine = true,
        textStyle = words(if (big) 32.sp else 16.sp),
        cursorBrush = SolidColor(Ink.gold),
        keyboardOptions = if (money) KeyboardOptions(keyboardType = KeyboardType.Decimal)
        else if (link) KeyboardOptions(keyboardType = KeyboardType.Uri)
        else KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        visualTransformation = if (money) GroupedRupees else VisualTransformation.None,
        decorationBox = { field ->
            FieldBox(if (big) 64.dp else 48.dp) {
                if (value.isEmpty()) Text(if (money) "\u20B90" else hint, style = words(if (big) 32.sp else 16.sp, Ink.hint), maxLines = 1)
                field()
            }
        },
    )
}

@Composable
fun FieldBox(height: Dp, modifier: Modifier = Modifier, content: @Composable () -> Unit) = Box(
    modifier.fillMaxWidth().heightIn(min = height).clip(Small).background(Ink.field)
        .border(1.dp, Ink.outline, Small).padding(horizontal = 12.dp),
    Alignment.CenterStart,
) { content() }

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
