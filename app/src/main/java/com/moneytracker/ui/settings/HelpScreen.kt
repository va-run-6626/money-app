package com.moneytracker.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.moneytracker.ui.design.Caption
import com.moneytracker.ui.design.LocalMoney
import com.moneytracker.ui.design.LocalMoneyType
import com.moneytracker.ui.design.MoneyScreen
import com.moneytracker.ui.design.Rule
import com.moneytracker.ui.design.gutter

/**
 * What the app expects of you, and what it does on its own. Written for someone who has just
 * been handed the app and has no idea why it keeps asking them things.
 */
@Composable
fun HelpScreen(onBack: () -> Unit) {
    val palette = LocalMoney.current
    val type = LocalMoneyType.current

    MoneyScreen(washAtX = 0.2f) {
        Column(Modifier.verticalScroll(rememberScrollState())) {

            Row(
                Modifier.fillMaxWidth().gutter().padding(top = 22.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "Settings",
                    style = type.secondary,
                    color = palette.dim,
                    modifier = Modifier.weight(1f).clickable(onClick = onBack),
                )
                Caption("How this works")
                Spacer(Modifier.weight(1f))
            }

            Spacer(Modifier.height(26.dp))
            Text(
                "You log what you spend.\nThe app does the rest.",
                style = type.question,
                color = palette.ink,
                modifier = Modifier.gutter(),
            )
            Text(
                "There is no bank feed. Nothing here knows what you paid unless you tell it, " +
                    "which is why the whole app is built around telling it quickly.",
                style = type.secondary,
                color = palette.dim,
                modifier = Modifier.gutter().padding(top = 13.dp, end = 16.dp),
            )

            Section("Three ways a payment gets in")
            Point(
                "The gold button",
                "Three taps: the amount, which group, done. No date field and no keyboard. " +
                    "Tap “today” on that screen to walk back a day at a time if you are " +
                    "catching up — it goes back a week.",
            )
            Point(
                "The nudge",
                "A few seconds after you close GPay or Slice, one notification asks whether you " +
                    "paid. Tap an amount and it is logged without opening the app. Asked once " +
                    "per visit, never after half past eleven.",
            )
            Point(
                "The end of the day",
                "At half past nine it asks whether anything came in — cash, or someone paying " +
                    "you back. Nobody logs that in the moment.",
            )

            Section("Fixing things")
            Point(
                "Tap any row in Activity",
                "That opens the full form, where you can change anything about it — the amount, " +
                    "the date, which account — or delete it with the bin at the top.",
            )
            Point(
                "A gold dot means the app guessed",
                "It caught the amount but not what it was for. Tap the row and tell it; it " +
                    "remembers that payee next time.",
            )

            Section("What it does on its own")
            Point(
                "Rebuilds the plan each month",
                "Your day types are laid across the real calendar, so a month with five " +
                    "Fridays plans for five Fridays.",
            )
            Point(
                "Carries the Fun pot",
                "What you do not spend rolls into next month. What you overspend comes out of it.",
            )
            Point(
                "Never counts a move as spending",
                "Money between your own accounts, and the corrections from reconciling, change " +
                    "balances without touching the month's figures.",
            )

            Section("What it needs from you")
            Point(
                "The monthly check",
                "Once a month, open your bank app and type what it says. The app corrects " +
                    "itself. A ledger is only as true as the last time somebody checked it.",
            )
            Point(
                "The figures it cannot see",
                "Investments and EPF are numbers you type after looking them up. The app will " +
                    "remind you, and it will never pretend to know them.",
            )

            Section("What it cannot do")
            Text(
                "It has no connection to any bank. It holds internet permission for one thing, " +
                    "signing you in, and sends nothing else. There is no server, no sync and no " +
                    "analytics: your ledger is a file on this phone, so back it up.",
                style = type.secondary,
                color = palette.dim,
                modifier = Modifier.gutter().padding(top = 14.dp, end = 16.dp),
            )

            Spacer(Modifier.height(48.dp))
        }
    }
}

@Composable
private fun Section(title: String) {
    Spacer(Modifier.height(26.dp))
    Rule()
    Caption(title, Modifier.gutter().padding(top = 16.dp))
}

@Composable
private fun Point(title: String, body: String) {
    val palette = LocalMoney.current
    val type = LocalMoneyType.current
    Column(Modifier.gutter().padding(top = 16.dp)) {
        Text(title, style = type.row, color = palette.ink)
        Spacer(Modifier.height(4.dp))
        Text(body, style = type.footnote, color = palette.dim, modifier = Modifier.padding(end = 16.dp))
    }
}
