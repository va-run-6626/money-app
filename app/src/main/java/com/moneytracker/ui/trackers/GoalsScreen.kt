package com.moneytracker.ui.trackers

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.moneytracker.data.local.GoalEntity
import com.moneytracker.domain.MoneyClock
import com.moneytracker.domain.track.Goals
import com.moneytracker.ui.common.container
import com.moneytracker.ui.common.factoryOf
import com.moneytracker.ui.design.Caption
import com.moneytracker.ui.design.ConcentricRings
import com.moneytracker.ui.design.LocalMoney
import com.moneytracker.ui.design.LocalMoneyType
import com.moneytracker.ui.design.MoneyPalette
import com.moneytracker.ui.design.MoneyScreen
import com.moneytracker.ui.design.RingSpec
import com.moneytracker.ui.design.Rule
import com.moneytracker.ui.design.gutter
import java.time.format.DateTimeFormatter

private val monthYear = DateTimeFormatter.ofPattern("MMMM yyyy")

/** The ring colours, outermost first. The first goal is the one that matters most. */
internal fun ringColors(palette: MoneyPalette): List<Color> = listOf(palette.accent, palette.good, palette.muted, palette.owed)

/**
 * Everything being saved towards, as rings inside one another: never a donut, because goals
 * don't add up to a whole. The outer ring, and the figure in the middle, is the first goal.
 */
@Composable
fun GoalsScreen(back: String, onBack: () -> Unit, onOpen: (Long) -> Unit, onAdd: () -> Unit) {
    val appContainer = container()
    val viewModel: GoalsViewModel = viewModel(factory = factoryOf { GoalsViewModel(appContainer) })
    val state by viewModel.state.collectAsStateWithLifecycle()
    val palette = LocalMoney.current
    val type = LocalMoneyType.current
    val colors = ringColors(palette)
    val ringed = state.goals.take(colors.size)

    MoneyScreen(washAtX = 0.5f) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            BackBar(back = back, title = "Goals", onBack = onBack)

            val first = state.goals.firstOrNull()
            if (first != null) {
                Box(Modifier.fillMaxWidth().padding(top = 28.dp), contentAlignment = Alignment.Center) {
                    ConcentricRings(
                        rings = ringed.mapIndexed { i, g -> RingSpec(Goals.fraction(g.currentMinor, g.targetMinor), colors[i]) },
                        modifier = Modifier.size(230.dp).semantics {
                            contentDescription = ringed.joinToString { "${it.name} ${Goals.percent(it.currentMinor, it.targetMinor)}%" }
                        },
                    )
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Caption(first.name, color = palette.accent)
                        Text(
                            "${Goals.percent(first.currentMinor, first.targetMinor)}%",
                            style = type.figure.copy(fontSize = 40.sp),
                            color = palette.ink,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                        Text(
                            "${whole(first.currentMinor)} of ${whole(first.targetMinor)}",
                            style = type.footnote,
                            color = palette.dim,
                        )
                    }
                }
                val about = listOfNotNull(first.note, first.byDate?.let { "full by ${MoneyClock.monthOf(it).format(monthYear)}" })
                if (about.isNotEmpty()) {
                    Text(
                        about.joinToString(" · "),
                        style = type.footnote,
                        color = palette.dim,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().gutter().padding(top = 18.dp),
                    )
                }
                Spacer(Modifier.height(18.dp))
            } else if (state.loaded) {
                Text(
                    "Nothing you’re saving towards yet.",
                    style = type.question,
                    color = palette.ink,
                    modifier = Modifier.gutter().padding(top = 40.dp, bottom = 20.dp),
                )
            }

            state.goals.forEachIndexed { index, goal ->
                Rule(faint = index > 0)
                GoalRow(goal, colors.getOrNull(index), onClick = { onOpen(goal.id) })
            }

            Rule()
            Text(
                "+  Add a goal",
                style = type.secondary,
                color = palette.dim,
                modifier = Modifier.fillMaxWidth().clickable(onClick = onAdd).gutter().padding(vertical = 18.dp),
            )
            Spacer(Modifier.height(40.dp))
        }
    }
}

@Composable
private fun GoalRow(goal: GoalEntity, color: Color?, onClick: () -> Unit) {
    val palette = LocalMoney.current
    val type = LocalMoneyType.current
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).gutter().padding(vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(12.dp).height(2.dp).background(color ?: palette.faint))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(goal.name, style = type.row, color = palette.ink)
            Text(
                listOfNotNull(
                    "${whole(goal.currentMinor)} of ${whole(goal.targetMinor)}",
                    goal.note,
                    goal.byDate?.let { "by ${MoneyClock.monthOf(it).format(monthYear)}" },
                ).joinToString(" · "),
                style = type.footnote,
                color = palette.dim,
            )
        }
        Spacer(Modifier.width(10.dp))
        Text("${Goals.percent(goal.currentMinor, goal.targetMinor)}%", style = type.rowAmount, color = palette.ink)
    }
}
