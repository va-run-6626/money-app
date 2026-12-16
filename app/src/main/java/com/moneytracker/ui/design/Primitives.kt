package com.moneytracker.ui.design

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** The side margin. Hairlines and charts deliberately ignore it and run to the edges. */
fun Modifier.gutter(): Modifier = padding(horizontal = MoneyDims.gutter)

/**
 * The only decoration in the app: one soft gold wash at the top of a screen, transparent well
 * before it reaches the content. It is drawn, not an image, and it is never a card.
 */
@Composable
fun TopWash(modifier: Modifier = Modifier, height: Dp = 400.dp, atX: Float = 0.18f) {
    val accent = LocalMoney.current.accent
    Box(
        modifier
            .fillMaxWidth()
            .height(height)
            .drawWithCache {
                val brush = Brush.radialGradient(
                    colors = listOf(accent.copy(alpha = 0.10f), Color.Transparent),
                    center = Offset(size.width * atX, 0f),
                    radius = size.width * 1.15f,
                )
                onDrawBehind { drawRect(brush) }
            },
    )
}

/**
 * A screen: the page colour, the wash behind everything, and a column with **no** horizontal
 * padding — so that [Rule] and the charts can bleed to both edges. Content applies
 * [Modifier.gutter] itself, item by item.
 */
@Composable
fun MoneyScreen(
    modifier: Modifier = Modifier,
    wash: Boolean = true,
    washAtX: Float = 0.18f,
    content: @Composable ColumnScope.() -> Unit,
) {
    val palette = LocalMoney.current
    Box(modifier.fillMaxSize().background(palette.page)) {
        if (wash) TopWash(atX = washAtX)
        Column(Modifier.fillMaxSize().systemBarsPadding(), content = content)
    }
}

/** A section divider, full bleed. [faint] is for dividing rows inside one section. */
@Composable
fun Rule(modifier: Modifier = Modifier, faint: Boolean = false) {
    val palette = LocalMoney.current
    Box(
        modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(if (faint) palette.hairlineFaint else palette.hairline),
    )
}

/** A section label: nine point, tracked out, upper case. */
@Composable
fun Caption(text: String, modifier: Modifier = Modifier, color: Color? = null) {
    val palette = LocalMoney.current
    Text(
        text = text.uppercase(),
        modifier = modifier,
        style = LocalMoneyType.current.caption,
        color = color ?: palette.dim,
    )
}

/** How far through a flow you are. Hairlines, not pills, and never a spinner. */
@Composable
fun StepBar(total: Int, done: Int, modifier: Modifier = Modifier) {
    val palette = LocalMoney.current
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        repeat(total) { index ->
            Box(
                Modifier
                    .weight(1f)
                    .height(MoneyDims.track)
                    .background(if (index < done) palette.accent else palette.trackBase),
            )
        }
    }
}

/**
 * A 2dp meter. [accent] marks the one group a screen is about; everything else passes
 * [MoneyPalette.inkSoft], so a screen never has two things shouting.
 */
@Composable
fun Track(
    fraction: Float,
    modifier: Modifier = Modifier,
    color: Color? = null,
    height: Dp = MoneyDims.track,
) {
    val palette = LocalMoney.current
    Box(
        modifier
            .fillMaxWidth()
            .height(height)
            .background(palette.trackBase, RoundedCornerShape(height / 2)),
    ) {
        Box(
            Modifier
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .height(height)
                .background(color ?: palette.accent, RoundedCornerShape(height / 2)),
        )
    }
}

/**
 * One line of the ledger. The dot slot is always reserved, whether or not the row is
 * [flagged], so names stay on one left edge down the whole list.
 */
@Composable
fun LedgerRow(
    name: String,
    modifier: Modifier = Modifier,
    sub: String? = null,
    amount: String? = null,
    nameColor: Color? = null,
    subColor: Color? = null,
    amountColor: Color? = null,
    flagged: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    val palette = LocalMoney.current
    val type = LocalMoneyType.current
    Row(
        modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .gutter()
            .heightIn(min = MoneyDims.row),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(MoneyDims.flagDot).padding(end = 0.dp)) {
            if (flagged) {
                Box(Modifier.size(MoneyDims.flagDot).background(palette.accent, CircleShape))
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(name, style = type.row, color = nameColor ?: palette.ink)
            if (sub != null) {
                Text(sub, style = type.footnote, color = subColor ?: palette.dim)
            }
        }
        if (amount != null) {
            Spacer(Modifier.width(10.dp))
            Text(amount, style = type.rowAmount, color = amountColor ?: palette.ink)
        }
    }
}

/** A label on the left, a value on the right, a faint rule above. Settings and detail screens. */
@Composable
fun FieldRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color? = null,
    divider: Boolean = true,
    onClick: (() -> Unit)? = null,
) {
    val palette = LocalMoney.current
    val type = LocalMoneyType.current
    Column(modifier.fillMaxWidth()) {
        if (divider) Rule(faint = true)
        Row(
            Modifier
                .fillMaxWidth()
                .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
                .gutter()
                .heightIn(min = MoneyDims.fieldRow),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, style = type.secondary, color = palette.dim, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(12.dp))
            Text(value, style = type.row, color = valueColor ?: palette.ink)
        }
    }
}

/** A choice. The dot fills gold when chosen; nothing else about the row changes. */
@Composable
fun PickRow(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    sub: String? = null,
    enabled: Boolean = true,
    trailing: @Composable (() -> Unit)? = null,
    divider: Boolean = true,
) {
    val palette = LocalMoney.current
    val type = LocalMoneyType.current
    Column(modifier.fillMaxWidth()) {
        if (divider) Rule(faint = true)
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(enabled = enabled, onClick = onClick)
                .gutter()
                .padding(vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Dot(selected = selected, enabled = enabled)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = type.row,
                    color = when {
                        !enabled -> palette.faint
                        selected -> palette.ink
                        else -> palette.muted
                    },
                )
                if (sub != null) Text(sub, style = type.footnote, color = palette.faint)
            }
            if (trailing != null) {
                Spacer(Modifier.width(12.dp))
                trailing()
            }
        }
    }
}

@Composable
private fun Dot(selected: Boolean, enabled: Boolean) {
    val palette = LocalMoney.current
    Box(
        Modifier
            .size(17.dp)
            .then(
                if (selected) Modifier.background(palette.accent, CircleShape)
                else Modifier.border(1.dp, palette.outline.copy(alpha = if (enabled) 0.16f else 0.07f), CircleShape),
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            Box(
                Modifier
                    .size(17.dp)
                    .drawBehind {
                        val w = size.width
                        drawLineTick(w, palette.page)
                    },
            )
        }
    }
}

/** The check inside a chosen dot, drawn rather than shipped as an icon. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawLineTick(w: Float, color: Color) {
    val stroke = w * 0.1f
    drawLine(
        color = color,
        start = Offset(w * 0.28f, w * 0.52f),
        end = Offset(w * 0.44f, w * 0.68f),
        strokeWidth = stroke,
        cap = androidx.compose.ui.graphics.StrokeCap.Round,
    )
    drawLine(
        color = color,
        start = Offset(w * 0.44f, w * 0.68f),
        end = Offset(w * 0.74f, w * 0.32f),
        strokeWidth = stroke,
        cap = androidx.compose.ui.graphics.StrokeCap.Round,
    )
}

/** On, off. No labels, no animation beyond the colour change. */
@Composable
fun MoneySwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val palette = LocalMoney.current
    Box(
        modifier
            .width(34.dp)
            .height(19.dp)
            .clickable { onCheckedChange(!checked) }
            .then(
                if (checked) Modifier.background(palette.accent, RoundedCornerShape(10.dp))
                else Modifier.border(1.dp, palette.outline, RoundedCornerShape(10.dp)),
            )
            .padding(horizontal = 2.5.dp),
        contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        Box(
            Modifier
                .size(13.dp)
                .background(if (checked) palette.page else palette.ink.copy(alpha = 0.3f), CircleShape),
        )
    }
}

/** The one solid button a screen is allowed, and it says the amount back to you. */
@Composable
fun PrimaryButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val palette = LocalMoney.current
    Box(
        modifier
            .fillMaxWidth()
            .background(
                if (enabled) palette.accent else palette.ink.copy(alpha = 0.1f),
                RoundedCornerShape(MoneyDims.buttonRadius),
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 15.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = LocalMoneyType.current.button,
            color = if (enabled) palette.page else palette.faint,
        )
    }
}

/** A bordered button, for the one alternative that is not the main path. */
@Composable
fun OutlineButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leading: @Composable (() -> Unit)? = null,
) {
    val palette = LocalMoney.current
    Box(
        modifier
            .fillMaxWidth()
            .border(1.dp, palette.ink.copy(alpha = 0.18f), RoundedCornerShape(MoneyDims.buttonRadius))
            .clickable(onClick = onClick)
            .padding(vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (leading != null) {
                leading()
                Spacer(Modifier.width(11.dp))
            }
            Text(label, style = LocalMoneyType.current.button, color = palette.ink)
        }
    }
}

/** Everything secondary is quiet text, never a second filled button. */
@Composable
fun QuietButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val palette = LocalMoney.current
    Box(
        modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 13.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = LocalMoneyType.current.secondary, color = palette.dim)
    }
}

/** Tabs are text. The chosen one is lit and underlined — never a filled pill. */
@Composable
fun TextTabs(
    labels: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    spacing: Dp = 20.dp,
) {
    val palette = LocalMoney.current
    val type = LocalMoneyType.current
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(spacing)) {
        labels.forEachIndexed { index, label ->
            val chosen = index == selected
            Text(
                text = label,
                style = type.secondary,
                color = if (chosen) palette.ink else palette.dim,
                modifier = Modifier
                    .clickable { onSelect(index) }
                    .drawBehind {
                        // The padding below is part of this node, so the underline sits on its
                        // bottom edge — clear of the text, and clear of whatever follows.
                        if (chosen) {
                            val stroke = 1.5.dp.toPx()
                            val y = size.height - stroke / 2f
                            drawLine(
                                color = palette.accent,
                                start = Offset(0f, y),
                                end = Offset(size.width, y),
                                strokeWidth = stroke,
                            )
                        }
                    }
                    .padding(bottom = 7.dp),
            )
        }
    }
}

/**
 * A figure you type, in the serif, with a gold caret. Used for balances and amounts — the
 * places where the number *is* the screen.
 */
@Composable
fun SerifInput(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    prefix: String? = "₹",
    style: TextStyle? = null,
    numeric: Boolean = true,
    /**
     * Whether the field itself takes the whole row. Off, it is only as wide as what is in it —
     * right for a figure at the end of a row, wrong for a field you have to hit with a thumb,
     * which is why the name and account fields switch it on.
     */
    fill: Boolean = false,
    /** How the text is shown while typing, without changing what is stored. */
    visualTransformation: VisualTransformation = VisualTransformation.None,
) {
    val palette = LocalMoney.current
    val type = LocalMoneyType.current
    // A colour the caller chose wins (an owed card is red, a deposit is dim); otherwise ink.
    val textStyle = (style ?: type.amount).let {
        if (it.color == Color.Unspecified) it.copy(color = palette.ink) else it
    }
    Row(modifier, verticalAlignment = Alignment.Bottom) {
        if (prefix != null) {
            Text(prefix, style = textStyle.copy(color = palette.faint))
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = if (fill) Modifier.fillMaxWidth() else Modifier,
            textStyle = textStyle,
            singleLine = true,
            cursorBrush = SolidColor(palette.accent),
            visualTransformation = visualTransformation,
            keyboardOptions = KeyboardOptions(
                keyboardType = if (numeric) KeyboardType.Number else KeyboardType.Text,
            ),
            decorationBox = { inner ->
                val end = textStyle.textAlign == TextAlign.End
                Box(contentAlignment = if (end) Alignment.CenterEnd else Alignment.TopStart) {
                    if (value.isEmpty()) {
                        Text(placeholder, style = textStyle.copy(color = palette.faint))
                    }
                    inner()
                }
            },
        )
    }
}
