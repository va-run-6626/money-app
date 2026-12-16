package com.moneytracker.ui.endofday

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.moneytracker.capture.Notifier
import com.moneytracker.domain.Money
import com.moneytracker.domain.MoneyClock
import com.moneytracker.domain.nudge.EndOfDay
import com.moneytracker.ui.common.container
import com.moneytracker.ui.common.factoryOf
import com.moneytracker.ui.common.label
import com.moneytracker.ui.common.txTitle
import com.moneytracker.ui.design.InstrumentSans
import com.moneytracker.ui.design.InstrumentSerif
import com.moneytracker.ui.design.LocalMoney
import com.moneytracker.ui.design.MoneyDims
import com.moneytracker.ui.design.Rule
import com.moneytracker.ui.design.gutter
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.launch

private val clock = DateTimeFormatter.ofPattern("HH:mm")

/** The sheet stops this far below the top of the window, so Home shows behind it. */
private val SHEET_TOP = 76.dp

/**
 * The type the Dec 16 redesign gives this sheet. It sits here until the redesign's foundations
 * move the whole app onto the same scale; then these become the theme's own styles.
 */
private object SheetType {
    private const val TNUM = "tnum"
    val caption = TextStyle(fontFamily = InstrumentSans, fontSize = 12.sp, letterSpacing = 0.08.em)
    val question = TextStyle(
        fontFamily = InstrumentSerif,
        fontSize = 30.sp,
        lineHeight = 36.sp,
        letterSpacing = (-0.01).em,
    )
    val tab = TextStyle(fontFamily = InstrumentSans, fontSize = 13.sp, lineHeight = 17.sp)
    val name = TextStyle(fontFamily = InstrumentSans, fontSize = 15.sp, lineHeight = 20.sp)
    val second = TextStyle(fontFamily = InstrumentSans, fontSize = 12.sp, lineHeight = 16.sp, fontFeatureSettings = TNUM)
    val tap = TextStyle(fontFamily = InstrumentSans, fontSize = 14.sp, lineHeight = 18.sp, fontFeatureSettings = TNUM)
    val day = TextStyle(fontFamily = InstrumentSans, fontSize = 14.sp, lineHeight = 18.sp, fontFeatureSettings = TNUM)
    val dayNote = TextStyle(fontFamily = InstrumentSans, fontSize = 13.sp, lineHeight = 17.sp, fontFeatureSettings = TNUM)
    val button = TextStyle(
        fontFamily = InstrumentSans,
        fontSize = 15.5.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Medium,
    )
    val quiet = TextStyle(fontFamily = InstrumentSans, fontSize = 13.sp, lineHeight = 17.sp)
}

/**
 * What the 21:30 notification opens: a bottom sheet over Home asking about money that came in,
 * with the day as one line under it. It opens at its full height; swipe it down, press Back or
 * Close to put it away, or answer it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EndOfDaySheet(
    /** The sheet is gone: answered, closed or swiped away. */
    onDismiss: () -> Unit,
    /** Which tab is showing, kept by the caller so it survives a trip to a lending and back. */
    tab: Int,
    onTab: (Int) -> Unit,
    /** Opens a lending, where money that came back is logged. */
    onLending: (Long) -> Unit,
    /** Opens Quick add for money in. */
    onMoneyIn: () -> Unit,
    onOpenTransaction: (Long) -> Unit,
) {
    val appContainer = container()
    val viewModel: EndOfDayViewModel = viewModel(factory = factoryOf { EndOfDayViewModel(appContainer) })
    val state by viewModel.state.collectAsStateWithLifecycle()
    val palette = LocalMoney.current
    val context = LocalContext.current
    val now = remember { MoneyClock.zoned(MoneyClock.now()).format(clock) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()

    // Opened, from the notification or not: the ask has been seen.
    LaunchedEffect(Unit) { Notifier.cancelEndOfDay(context) }

    // Close, Done and "Nothing came in" each leave once, sliding the sheet down first.
    var leaving by remember { mutableStateOf(false) }
    fun slideAway() {
        scope.launch { sheetState.hide() }.invokeOnCompletion { onDismiss() }
    }
    val close = { if (!leaving) { leaving = true; slideAway() } }
    // Slide first, then mark the day done: the mark takes the sheet out of Home at once, which
    // would cut the slide short. The view model outlives the sheet, so the write still lands.
    val done = {
        if (!leaving) {
            leaving = true
            scope.launch { sheetState.hide() }.invokeOnCompletion { viewModel.markDone { onDismiss() } }
        }
    }

    val density = LocalDensity.current
    val windowHeight: Dp = with(density) { LocalWindowInfo.current.containerSize.height.toDp() }
    // On a short window the sheet still stops below the status bar.
    val statusBar: Dp = with(density) { WindowInsets.statusBars.getTop(this).toDp() }
    val sheetHeight = windowHeight - maxOf(SHEET_TOP, statusBar)

    ModalBottomSheet(
        onDismissRequest = { if (!leaving) { leaving = true; onDismiss() } },
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = palette.sheet,
        contentColor = palette.ink,
        tonalElevation = 0.dp,
        scrimColor = Color.Black.copy(alpha = 0.45f),
        dragHandle = null,
        contentWindowInsets = { WindowInsets(0) },
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(sheetHeight)
                .drawBehind {
                    // The wash, centred this time, and a hairline along the rounded top edge.
                    drawRect(
                        Brush.radialGradient(
                            colors = listOf(palette.accent.copy(alpha = 0.07f), Color.Transparent),
                            center = Offset(size.width / 2f, 0f),
                            radius = size.width * 0.72f,
                        ),
                        size = Size(size.width, 260.dp.toPx()),
                    )
                    val corner = 28.dp.toPx()
                    clipRect(bottom = corner) {
                        drawRoundRect(
                            color = palette.ink.copy(alpha = 0.08f),
                            size = Size(size.width, size.height + corner),
                            cornerRadius = CornerRadius(corner),
                            style = Stroke(width = 1.dp.toPx()),
                        )
                    }
                },
        ) {
            Column(Modifier.fillMaxSize().navigationBarsPadding().padding(bottom = 18.dp)) {
                // The grabber, then the time and Close.
                Box(
                    Modifier
                        .padding(top = 10.dp)
                        .size(width = 32.dp, height = 3.dp)
                        .background(palette.ink.copy(alpha = 0.16f), RoundedCornerShape(2.dp))
                        .align(Alignment.CenterHorizontally),
                )
                Row(
                    Modifier.fillMaxWidth().gutter().padding(top = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "Today · $now".uppercase(),
                        style = SheetType.caption,
                        color = palette.label,
                        modifier = Modifier.weight(1f),
                    )
                    Tap("Close", color = palette.label, onClick = close)
                }

                Text(
                    "Anything come in today?",
                    style = SheetType.question,
                    color = palette.ink,
                    modifier = Modifier.gutter().padding(top = 6.dp),
                )

                Row(
                    Modifier.gutter().padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    SheetTab("Someone paid me back", chosen = tab == 0, onClick = { onTab(0) })
                    SheetTab("Other money in", chosen = tab == 1, onClick = { onTab(1) })
                }

                Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())) {
                    if (state.loaded) {
                        Spacer(Modifier.height(10.dp))
                        if (tab == 0) {
                            state.owed.forEach { owed ->
                                val back = owed.backTodayMinor
                                SheetRow(
                                    name = owed.line.lending.person,
                                    sub = if (owed.settled) {
                                        "paid back in full"
                                    } else {
                                        Money.format(EndOfDay.roundRupee(owed.line.standing.outstandingMinor)) + " still out"
                                    },
                                    action = if (back > 0) "+ " + Money.format(EndOfDay.roundRupee(back)) else "Add",
                                    actionColor = if (back > 0) palette.accent else palette.label,
                                    flagged = back > 0,
                                    onClick = {
                                        val payback = owed.lastBackTodayId
                                        when {
                                            !owed.settled -> onLending(owed.line.lending.id)
                                            payback != null -> onOpenTransaction(payback)
                                        }
                                    },
                                )
                            }
                            SheetRow(
                                name = "Someone else",
                                nameColor = palette.muted,
                                action = "Add",
                                actionColor = palette.label,
                                onClick = onMoneyIn,
                            )
                        } else {
                            state.otherIn.forEach { tx ->
                                SheetRow(
                                    name = txTitle(tx),
                                    sub = tx.incomeKind?.label() ?: "Money in",
                                    action = "+ " + Money.format(EndOfDay.roundRupee(tx.amountMinor)),
                                    actionColor = palette.good,
                                    onClick = { onOpenTransaction(tx.id) },
                                )
                            }
                            SheetRow(
                                name = if (state.otherIn.isEmpty()) "Cash, a refund, anything else" else "Something else",
                                nameColor = palette.muted,
                                action = "Add",
                                actionColor = palette.label,
                                onClick = onMoneyIn,
                            )
                        }

                        Rule(Modifier.padding(top = 14.dp))

                        // The day, as one line.
                        Row(
                            Modifier.fillMaxWidth().gutter().height(48.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "Spent today " + Money.format(EndOfDay.roundRupee(state.spentMinor)),
                                style = SheetType.day,
                                color = palette.ink,
                                modifier = Modifier.weight(1f),
                            )
                            val plan = state.todayPlanMinor
                            val left = plan?.let { EndOfDay.underBy(state.dailySpentMinor, it) }
                            Text(
                                EndOfDay.planLine(state.dailySpentMinor, plan),
                                style = SheetType.dayNote,
                                color = when {
                                    left == null -> palette.label
                                    left >= 0 -> palette.good
                                    else -> palette.owed
                                },
                            )
                        }
                    }
                }

                // Kept in reach at the bottom, however many people owe you.
                Box(
                    Modifier
                        .padding(top = 12.dp)
                        .gutter()
                        .fillMaxWidth()
                        .background(palette.accent, RoundedCornerShape(MoneyDims.buttonRadius))
                        .clickable(onClick = done)
                        .padding(vertical = 15.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("Done for today", style = SheetType.button, color = palette.page)
                }
                Box(
                    Modifier
                        .gutter()
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable(onClick = done),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("Nothing came in", style = SheetType.quiet, color = palette.muted)
                }
            }
        }
    }
}

/**
 * A text button with a 48dp touch area: Close, Add, "+ ₹509". The touch area reaches 6dp into the
 * margin, but the text itself stays on the margin, in line with the rest of the sheet.
 */
@Composable
private fun Tap(text: String, color: Color, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier
            .offset(x = 6.dp)
            .widthIn(min = 48.dp)
            .heightIn(min = 48.dp)
            .clickable(onClick = onClick)
            .padding(end = 6.dp),
        contentAlignment = Alignment.CenterEnd,
    ) {
        Text(text, style = SheetType.tap, color = color, textAlign = TextAlign.End)
    }
}

/** Tabs are text: the chosen one is lit and underlined. The touch area runs 14dp above it. */
@Composable
private fun SheetTab(text: String, chosen: Boolean, onClick: () -> Unit) {
    val palette = LocalMoney.current
    Text(
        text,
        style = SheetType.tab,
        color = if (chosen) palette.ink else palette.label,
        modifier = Modifier
            .clickable(onClick = onClick)
            .padding(top = 14.dp)
            .drawBehind {
                if (chosen) {
                    val stroke = 1.5.dp.toPx()
                    val y = size.height - stroke / 2f
                    drawLine(palette.accent, Offset(0f, y), Offset(size.width, y), strokeWidth = stroke)
                }
            }
            .padding(bottom = 7.dp),
    )
}

/** One person or one payment in: 48dp, held to the next by space, not a line. */
@Composable
private fun SheetRow(
    name: String,
    action: String,
    actionColor: Color,
    onClick: () -> Unit,
    sub: String? = null,
    nameColor: Color? = null,
    flagged: Boolean = false,
) {
    val palette = LocalMoney.current
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .gutter()
            .height(48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(MoneyDims.flagDot)) {
            if (flagged) Box(Modifier.size(MoneyDims.flagDot).background(palette.accent, CircleShape))
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(name, style = SheetType.name, color = nameColor ?: palette.ink, maxLines = 1)
            if (sub != null) Text(sub, style = SheetType.second, color = palette.label, maxLines = 1)
        }
        Spacer(Modifier.width(10.dp))
        Tap(action, color = actionColor, onClick = onClick)
    }
}
