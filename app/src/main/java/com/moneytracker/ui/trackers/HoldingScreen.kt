package com.moneytracker.ui.trackers

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.moneytracker.domain.MoneyClock
import com.moneytracker.domain.track.Passbook
import com.moneytracker.ui.common.container
import com.moneytracker.ui.common.factoryOf
import com.moneytracker.ui.design.Caption
import com.moneytracker.ui.design.FieldRow
import com.moneytracker.ui.design.LocalMoney
import com.moneytracker.ui.design.LocalMoneyType
import com.moneytracker.ui.design.MoneyScreen
import com.moneytracker.ui.design.PrimaryButton
import com.moneytracker.ui.design.Rule
import com.moneytracker.ui.design.gutter
import java.time.format.DateTimeFormatter

private val dayMonth = DateTimeFormatter.ofPattern("d MMMM")

/**
 * A balance only its passbook knows, EPF above all: what is in it, what this year added and
 * from where, and when to copy it in again. Nothing here is read from anywhere; it is typed.
 */
@Composable
fun HoldingScreen(holdingId: Long, onBack: () -> Unit, onUpdate: () -> Unit) {
    val appContainer = container()
    val viewModel: HoldingViewModel = viewModel(
        key = "holding-$holdingId",
        factory = factoryOf { HoldingViewModel(appContainer, holdingId) },
    )
    val state by viewModel.state.collectAsStateWithLifecycle()
    val palette = LocalMoney.current
    val type = LocalMoneyType.current

    MoneyScreen(washAtX = 0.18f) {
        Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                val holding = state.holding
                BackBar(back = "Trackers", title = holding?.name ?: "EPF", onBack = onBack)
                if (holding == null) {
                    if (state.loaded) {
                        Text(
                            "This balance has been removed.",
                            style = type.question,
                            color = palette.ink,
                            modifier = Modifier.gutter().padding(top = 40.dp),
                        )
                    }
                    return@Column
                }
                val added = Passbook.addedThisYear(holding.yourShareMinor, holding.employerShareMinor, holding.interestMinor)
                val checked = holding.updatedAt.takeIf { it > 0 }?.let { MoneyClock.dateOf(it) }

                Caption("In your ${holding.name}", Modifier.gutter().padding(top = 22.dp))
                Spacer(Modifier.height(8.dp))
                Text(whole(holding.balanceMinor), style = type.figure, color = palette.ink, modifier = Modifier.gutter())
                Row(Modifier.gutter().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (added > 0) {
                        Text("+${whole(added)} this year", style = type.secondary, color = palette.good)
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(
                        checked?.let { "you last checked on ${it.format(dayMonth)}" } ?: "not checked yet",
                        style = type.secondary,
                        color = palette.dim,
                    )
                }

                Spacer(Modifier.height(20.dp))
                YearLine(
                    startMinor = Passbook.atStartOfYear(holding.balanceMinor, added),
                    endMinor = holding.balanceMinor,
                    endMonth = checked?.monthValue ?: MoneyClock.monthOf(MoneyClock.now()).monthValue,
                )
                Row(Modifier.fillMaxWidth().gutter().padding(top = 8.dp)) {
                    Text("Apr", style = type.secondary, color = palette.muted, modifier = Modifier.weight(1f))
                    Text("Mar", style = type.secondary, color = palette.muted, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
                }

                Spacer(Modifier.height(16.dp))
                Rule()
                Caption("Where this year’s ${whole(added)} came from", Modifier.gutter().padding(top = 16.dp, bottom = 2.dp))
                FieldRow("Your share", whole(holding.yourShareMinor), divider = false)
                FieldRow("What they put in", whole(holding.employerShareMinor))
                FieldRow("Interest credited", whole(holding.interestMinor), valueColor = palette.good)

                Spacer(Modifier.height(14.dp))
                Rule()
                Caption("The account", Modifier.gutter().padding(top = 16.dp, bottom = 2.dp))
                FieldRow("Counts towards", "net worth, not spendable", divider = false)
                FieldRow("Trackers asks again on", checked?.let { Passbook.nextCheck(it).format(dayMonth) } ?: "now")

                Spacer(Modifier.height(14.dp))
                Rule()
                Text(
                    "There is no EPFO feed a phone can read, so this is a number you copy from the passbook. " +
                        "Every three months the trackers list asks you for it again. The year here is the " +
                        "passbook's, April to March.",
                    style = type.footnote,
                    color = palette.faint,
                    modifier = Modifier.gutter().padding(top = 17.dp, end = 8.dp),
                )
                Spacer(Modifier.height(110.dp))
            }

            if (state.holding != null) {
                Column(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(palette.page)
                        .gutter().padding(bottom = 20.dp, top = 8.dp),
                ) {
                    PrimaryButton("Update the balance", onClick = onUpdate)
                }
            }
        }
    }
}

/** The balance through the passbook year: where it began, a straight line to the last figure copied in. */
@Composable
private fun YearLine(startMinor: Long, endMinor: Long, endMonth: Int) {
    val palette = LocalMoney.current
    Canvas(
        Modifier.fillMaxWidth().height(100.dp)
            .semantics { contentDescription = "The balance this year, from ${whole(startMinor)} to ${whole(endMinor)}" },
    ) {
        val top = 14.dp.toPx()
        val bottom = size.height - 8.dp.toPx()
        // Not to scale: a balance far above nothing would show as a flat line. The rise is drawn
        // in proportion to how much the year added, so a good year still looks like one.
        val rise = if (endMinor > startMinor && endMinor > 0) {
            (0.15f + 3f * (endMinor - startMinor).toFloat() / endMinor).coerceAtMost(0.55f)
        } else {
            0f
        }
        val startY = top + (bottom - top) * (if (rise > 0f) 0.75f else 0.5f)
        val endY = startY - (bottom - top) * rise
        val startX = 0f
        // The passbook's year runs April to March.
        val endX = size.width * (Math.floorMod(endMonth - 4, 12) + 0.5f) / 12f
        val line = Path().apply {
            moveTo(startX, startY)
            lineTo(endX, endY)
        }
        val fill = Path().apply {
            addPath(line)
            lineTo(endX, size.height)
            lineTo(startX, size.height)
            close()
        }
        drawPath(fill, Brush.verticalGradient(listOf(palette.accent.copy(alpha = 0.18f), palette.accent.copy(alpha = 0f))))
        drawPath(line, palette.accent, style = Stroke(1.6.dp.toPx(), cap = StrokeCap.Round))
        drawCircle(palette.accent, radius = 3.2.dp.toPx(), center = Offset(endX, endY))
    }
}
