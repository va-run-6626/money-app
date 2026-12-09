package com.moneytracker.ui.onboarding

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.moneytracker.auth.GoogleSignIn
import com.moneytracker.ui.common.container
import com.moneytracker.ui.common.factoryOf
import com.moneytracker.ui.design.Caption
import com.moneytracker.ui.design.LocalMoney
import com.moneytracker.ui.design.LocalMoneyType
import com.moneytracker.ui.design.MoneyScreen
import com.moneytracker.ui.design.StepBar
import com.moneytracker.ui.design.gutter

/**
 * Setup: six questions, one to a screen. Nothing is written until the last one, so leaving
 * half way through leaves no half-built ledger behind.
 *
 * The plan — what a day costs, the bills, the pots — is deliberately not in here. Nobody can
 * answer that in their first minute with an app, so screen six offers it as "now, or later".
 */
@Composable
fun OnboardingFlow(onDone: () -> Unit) {
    val container = container()
    val context = LocalContext.current
    val viewModel: OnboardingViewModel = viewModel(
        factory = factoryOf { OnboardingViewModel(container, GoogleSignIn(context)) },
    )
    val state by viewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(state.finished) { if (state.finished) onDone() }

    BackHandler(enabled = state.step > STEP_SIGN_IN) { viewModel.back() }

    when (state.step) {
        STEP_SIGN_IN -> SignInStep(state, viewModel, context as? Activity)
        STEP_ACCOUNTS -> AccountsStep(state, viewModel)
        STEP_ROLES -> RolesStep(state, viewModel)
        STEP_CARD -> CardStep(state, viewModel)
        STEP_BALANCES -> BalancesStep(state, viewModel)
        else -> ReadyStep(state, viewModel)
    }
}

/**
 * Every setup screen has the same shape: progress, which step this is, the question in the
 * serif, a line of plain English, the answer, and the button. [content] scrolls; [footer]
 * stays on the bottom edge, in thumb reach.
 */
@Composable
internal fun StepScaffold(
    step: Int,
    caption: String,
    question: String,
    blurb: String? = null,
    content: @Composable ColumnScope.() -> Unit,
    footer: @Composable ColumnScope.() -> Unit,
) {
    val type = LocalMoneyType.current
    val palette = LocalMoney.current
    MoneyScreen {
        Spacer(Modifier.height(26.dp))
        StepBar(total = STEP_COUNT, done = step, modifier = Modifier.gutter())
        Spacer(Modifier.height(14.dp))
        Caption(caption, Modifier.gutter())

        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
        ) {
            Spacer(Modifier.height(18.dp))
            Text(question, style = type.question, color = palette.ink, modifier = Modifier.gutter())
            if (blurb != null) {
                Spacer(Modifier.height(13.dp))
                Text(
                    blurb,
                    style = type.secondary,
                    color = palette.dim,
                    modifier = Modifier.gutter().padding(end = 24.dp),
                )
            }
            content()
            Spacer(Modifier.height(24.dp))
        }

        Column(Modifier.fillMaxWidth().gutter().padding(bottom = 20.dp)) { footer() }
    }
}
