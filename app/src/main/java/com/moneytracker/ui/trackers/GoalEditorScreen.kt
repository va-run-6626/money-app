package com.moneytracker.ui.trackers

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.moneytracker.ui.common.container
import com.moneytracker.ui.common.factoryOf
import com.moneytracker.ui.design.Caption
import com.moneytracker.ui.design.LocalMoney
import com.moneytracker.ui.design.LocalMoneyType
import com.moneytracker.ui.design.MoneyScreen
import com.moneytracker.ui.design.PrimaryButton
import com.moneytracker.ui.design.QuietButton
import com.moneytracker.ui.design.Rule
import com.moneytracker.ui.design.gutter
import java.time.format.DateTimeFormatter

private val shortMonthYear = DateTimeFormatter.ofPattern("MMM yyyy")

/** Adding a goal, or moving one along: what it is, the target, what's saved so far, and by when. */
@Composable
fun GoalEditorScreen(goalId: Long?, onBack: () -> Unit, onDone: () -> Unit) {
    val appContainer = container()
    val viewModel: GoalEditorViewModel = viewModel(
        key = "goal-edit-${goalId ?: "new"}",
        factory = factoryOf { GoalEditorViewModel(appContainer, goalId) },
    )
    val form by viewModel.form.collectAsStateWithLifecycle()
    val loaded by viewModel.loaded.collectAsStateWithLifecycle()
    val palette = LocalMoney.current
    val type = LocalMoneyType.current

    MoneyScreen(washAtX = 0.18f) {
        Column(Modifier.imePadding().verticalScroll(rememberScrollState())) {
            BackBar(back = "Goals", title = if (goalId == null) "New goal" else "Goal", onBack = onBack)

            Caption("The goal", Modifier.gutter().padding(top = 24.dp, bottom = 4.dp))
            InputRow("Name", "what you are saving for", form.name, "Goal name", "Emergency fund", numeric = false) { v ->
                viewModel.update { it.copy(name = v.take(40)) }
            }
            InputRow("Target", "the whole amount", form.target, "Goal target", "₹0", grouped = true) { v ->
                viewModel.update { it.copy(target = v.filter { c -> c.isDigit() }.take(10)) }
            }
            InputRow("Saved so far", "what is put aside for it today", form.saved, "Goal saved so far", "₹0", grouped = true) { v ->
                viewModel.update { it.copy(saved = v.filter { c -> c.isDigit() }.take(10)) }
            }
            InputRow("Note", "optional, a line about it", form.note, "Goal note", "Six months of rent", numeric = false) { v ->
                viewModel.update { it.copy(note = v.take(60)) }
            }

            Spacer(Modifier.height(10.dp))
            Rule()
            Caption("By when", Modifier.gutter().padding(top = 16.dp, bottom = 4.dp))
            Stepper(
                label = "Full by",
                value = form.by?.format(shortMonthYear) ?: "no date",
                description = "Goal date",
                onLess = viewModel::sooner,
                onMore = viewModel::later,
            )

            Spacer(Modifier.height(24.dp))
            val ready = viewModel.canSave(form)
            PrimaryButton(
                if (goalId == null) "Save the goal" else "Save the changes",
                onClick = { viewModel.save(onDone) },
                enabled = ready && loaded,
                modifier = Modifier.gutter(),
            )
            if (!ready) {
                Text(
                    "Give it a name and a target to save it.",
                    style = type.caption,
                    color = palette.faint,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().gutter().padding(top = 8.dp),
                )
            }
            if (goalId != null) {
                QuietButton("Remove this goal", onClick = { viewModel.delete(onDone) }, modifier = Modifier.gutter())
            }
            Spacer(Modifier.height(40.dp))
        }
    }
}
