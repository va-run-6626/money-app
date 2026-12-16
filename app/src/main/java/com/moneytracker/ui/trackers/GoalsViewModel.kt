package com.moneytracker.ui.trackers

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.moneytracker.data.local.GoalEntity
import com.moneytracker.di.AppContainer
import com.moneytracker.domain.Money
import com.moneytracker.domain.MoneyClock
import java.time.YearMonth
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class GoalsState(val goals: List<GoalEntity> = emptyList(), val loaded: Boolean = false)

/** Everything being saved towards, the one that matters most first. */
class GoalsViewModel(container: AppContainer) : ViewModel() {
    val state: StateFlow<GoalsState> = container.trackers.goals
        .map { GoalsState(it, loaded = true) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), GoalsState())
}

/** What the goal form holds while it is being typed. Amounts are rupees as typed. */
data class GoalForm(
    val id: Long = 0,
    val name: String = "",
    val target: String = "",
    val saved: String = "",
    val note: String = "",
    /** The month it should be full by, or null for no date. */
    val by: YearMonth? = null,
    val sortOrder: Int = 0,
)

/** Adding a goal, or moving one along. */
class GoalEditorViewModel(private val container: AppContainer, private val goalId: Long?) : ViewModel() {

    val form = MutableStateFlow(GoalForm())
    private var existing: GoalEntity? = null

    /** False until the goal being changed has loaded, so Save can't add a second one. */
    val loaded = MutableStateFlow(goalId == null)

    init {
        viewModelScope.launch {
            val goals = container.trackers.allGoals()
            val goal = goalId?.let { id -> goals.firstOrNull { it.id == id } }
            if (goal == null) {
                // A new goal goes after the others, so the first one keeps the outer ring.
                // Only the order: anything already typed stays.
                update { it.copy(sortOrder = (goals.maxOfOrNull { g -> g.sortOrder } ?: -1) + 1) }
                return@launch
            }
            existing = goal
            form.value = GoalForm(
                id = goal.id,
                name = goal.name,
                target = (goal.targetMinor / 100).toString(),
                saved = if (goal.currentMinor > 0) (goal.currentMinor / 100).toString() else "",
                note = goal.note.orEmpty(),
                by = goal.byDate?.let { MoneyClock.monthOf(it) },
                sortOrder = goal.sortOrder,
            )
            loaded.value = true
        }
    }

    fun update(transform: (GoalForm) -> GoalForm) {
        form.value = transform(form.value)
    }

    /** One month later, starting six months out when there is no date yet. */
    fun later() = update { it.copy(by = (it.by ?: thisMonth().plusMonths(5)).plusMonths(1)) }

    /** One month sooner; going back past this month clears the date. */
    fun sooner() = update { f ->
        val next = f.by?.minusMonths(1)
        f.copy(by = next?.takeIf { it >= thisMonth() })
    }

    private fun thisMonth(): YearMonth = MoneyClock.monthOf(MoneyClock.now())

    fun canSave(f: GoalForm): Boolean = f.name.isNotBlank() && (Money.parse(f.target) ?: 0) > 0

    /** Set from the first tap on Save, so a second tap can't add the goal twice. */
    private var saving = false

    fun save(onDone: () -> Unit) {
        val f = form.value
        if (saving || !loaded.value || !canSave(f)) return
        val target = Money.parse(f.target) ?: return
        saving = true
        viewModelScope.launch {
            val before = existing?.let { e -> container.trackers.allGoals().firstOrNull { it.id == e.id } }
            if (f.id != 0L && before == null) {
                saving = false
                return@launch
            }
            container.trackers.save(
                (before ?: GoalEntity(name = f.name, targetMinor = target)).copy(
                    name = f.name.trim(),
                    targetMinor = target,
                    currentMinor = Money.parse(f.saved) ?: 0,
                    note = f.note.trim().ifEmpty { null },
                    byDate = f.by?.let { MoneyClock.startOfDay(it.atEndOfMonth()) },
                    sortOrder = f.sortOrder,
                ),
            )
            onDone()
        }
    }

    fun delete(onDone: () -> Unit) {
        val id = form.value.id.takeIf { it != 0L } ?: return
        viewModelScope.launch {
            container.trackers.allGoals().firstOrNull { it.id == id }?.let { container.trackers.delete(it) }
            onDone()
        }
    }
}
