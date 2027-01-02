package com.moneytracker.v1.ui

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.app.AppOpsManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Process
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.SavedStateHandle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.moneytracker.v1.MainActivity
import com.moneytracker.v1.data.Backup
import com.moneytracker.v1.data.Files
import com.moneytracker.v1.data.MoneyDb
import com.moneytracker.v1.data.SheetSync
import com.moneytracker.v1.data.Store
import com.moneytracker.v1.domain.EntryType
import com.moneytracker.v1.domain.QuietDay
import com.moneytracker.v1.domain.SpendGroup
import com.moneytracker.v1.nudge.Nudge
import com.moneytracker.v1.nudge.WatchService
import java.io.File
import java.io.IOException
import java.time.LocalDate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/**
 * Taps through the real screens, over a real database, the way a person would. Pictures of each
 * step go to build/screens when the V1_SCREENS environment variable is set.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xhdpi")
class WalkTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private lateinit var db: MoneyDb
    private val kept = SavedStateHandle()
    private var day = LocalDate.of(2027, 1, 2)
    private lateinit var model: MoneyViewModel
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val nudge by lazy { Nudge(app) }

    @Before fun start() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), MoneyDb::class.java)
            .allowMainThreadQueries().build()
        model = MoneyViewModel(Store(db), kept, sheet(), backup(), { day })
        compose.setContent { MoneyApp(model, nudge) }
        see("What you have")
    }

    private val posted = mutableListOf<String>()
    private var answer: () -> String = { """{"ok":true,"changed":1,"checks":[{"name":"SBI","app":800000,"sheet":800000}],"skipped":[]}""" }
    private fun sheet() = SheetSync(
        Store(db), ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("sheet", Context.MODE_PRIVATE),
        CoroutineScope(Dispatchers.Main.immediate), { day },
    ) { _, body -> posted += body; answer() }

    private val disk = mutableMapOf<String, String>()
    private var full = false
    private fun backup() = Backup(
        Store(db), app.getSharedPreferences("backup", Context.MODE_PRIVATE), CoroutineScope(Dispatchers.Main.immediate),
        object : Files {
            override fun keep(uri: String) = Unit
            override fun read(uri: String) = disk[uri] ?: throw IOException()
            override fun write(uri: String, text: String) { if (full) throw SecurityException() else disk[uri] = text }
        },
    )

    @After fun close() = db.close()

    private fun see(text: String) {
        compose.waitUntil(5_000) { compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }
    }
    private fun tap(text: String) {
        see(text)
        val node = compose.onAllNodesWithText(text).let { all -> all[all.fetchSemanticsNodes().lastIndex] }
        runCatching { node.performScrollTo() }
        node.performClick()
        compose.waitForIdle()
    }
    private fun gone(text: String) =
        compose.waitUntil(5_000) { ShadowLooper.idleMainLooper(); compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isEmpty() }
    private fun add() {
        compose.onNodeWithContentDescription("Add").performClick()
        compose.waitForIdle()
    }
    /** Opens one of the form's choices and picks from it. */
    private fun pick(what: String, name: String) { tap(what); tap(name) }
    private fun day(of: String) = compose.onNodeWithContentDescription(of, substring = true).also { runCatching { it.performScrollTo() } }
    private fun type(field: String, text: String, nth: Int = 0) {
        compose.onAllNodes(hasContentDescription(field) and hasSetTextAction())[nth].performScrollTo().performTextReplacement(text)
        compose.waitForIdle()
    }
    private fun picture(name: String) {
        if (System.getenv("V1_SCREENS") == null) return
        compose.waitForIdle()
        val file = File("build/screens/$name.png").apply { parentFile!!.mkdirs() }
        compose.runOnUiThread {
            val view = compose.activity.window.decorView
            val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }
    private fun stored() = runBlocking { Store(db).read() }

    private fun setUp() {
        type("Amount for SBI", "8000")
        type("Amount for Slice", "1500")
        type("Amount for Groww", "40000")
        type("Amount for EPF", "30000")
        picture("01-setup-have")
        see("\u20B979,500")
        tap("Next")
        type("Amount for Slice card", "5000")
        type("Who", "Lender A")
        type("Total", "120000")
        type("Already paid", "20000")
        picture("02-setup-owe")
        see("\u2212\u20B925,500")
        tap("Finish")
        see("Your starting point")
        picture("03-first-day")
    }

    @Test fun `a month in the life`() {
        setUp()
        day = LocalDate.of(2027, 1, 17)

        add(); tap("Came in"); type("Amount", "40000"); type("Note", "Salary")
        see("SBI \u20B948,000 after this.")
        tap("Save"); see("Saved.")

        add(); type("Amount", "170"); type("Note", "Dinner"); pick("From", "Slice card")
        see("Slice card \u20B95,170 owed after this.")
        picture("04-add")
        tap("Save"); see("+\u20B939,830 since 2 Jan")

        add(); tap("Moved"); type("Amount", "5170")
        pick("To", "Slice card"); picture("05-moved")
        see("SBI \u20B942,830, Slice card \u20B90 owed after this. Net worth stays the same.")
        tap("Save"); see("Saved.")

        tap("Loans"); tap("Repay"); type("Amount", "7000")
        see("\u20B993,000 left to Lender A.")
        picture("06-repay"); tap("Save"); see("14 more payments of \u20B97,000"); picture("28-hit"); tap("Done"); see("\u20B927,000 of \u20B91,20,000")

        tap("Balances"); picture("07-balances"); tap("Groww")
        type("Worth now", "39750"); see("Changed by \u2212\u20B9250"); picture("08-fix"); tap("Save")
        tap("Home"); see("Market \u2212\u20B9250"); picture("09-home")

        tap("All entries"); picture("10-entries"); tap("Dinner"); type("Amount", "200"); picture("11-change"); tap("Save")
        tap("\u2039 Home"); see("+\u20B939,800 since 2 Jan")

        tap("Loans"); picture("12-loans"); tap("Edit"); see("To delete it, delete its repayments first."); picture("13-loan")
        tap("Cancel")

        val ledger = stored()!!
        // -25,500 at the start, 40,000 earned, 200 spent, 250 lost in value.
        assertEquals(14_050_00, ledger.netWorth)
        assertEquals(5, ledger.entries.size)
    }

    @Test fun `deleting takes two taps and puts the balance back`() {
        setUp()
        add(); type("Amount", "100"); tap("Save"); see("Saved.")
        tap("Went out"); tap("Delete"); see("Tap again to delete")
        assertEquals(1, stored()!!.entries.size)
        tap("Tap again to delete"); see("Deleted.")
        assertEquals(-25_500_00, stored()!!.netWorth)
    }

    @Test fun `tapping save twice stores one entry`() {
        setUp()
        add(); type("Amount", "100")
        compose.runOnUiThread { model.saveEntry(); model.saveEntry() }
        see("Saved.")
        assertEquals(1, stored()!!.entries.size)
    }

    @Test fun `renaming an account changes no money, even below zero`() {
        setUp()
        add(); type("Amount", "9000"); pick("From", "SBI"); tap("Save"); see("Saved.")
        tap("Balances"); see("\u2212\u20B91,000"); tap("SBI"); type("Name", "Main bank"); tap("Save"); see("Main bank")
        assertEquals(1, stored()!!.entries.size)
        assertEquals("Main bank", stored()!!.accounts.first().name)
    }

    @Test fun `a balance that is off becomes a correction`() {
        setUp()
        tap("Balances"); tap("Slice card"); type("Owed on it now", "5200")
        see("Spent, or moved?"); tap("I don\u2019t know"); see("\u20B95,200 owed")
        assertEquals("Correction", stored()!!.entries.single().note)
        assertEquals(-200_00, stored()!!.gain)
    }

    @Test fun `a gap that was a move is never booked as spending`() {
        setUp()
        tap("Balances"); tap("SBI"); type("What the bank shows now", "5500"); see("\u20B92,500 more went out"); picture("24-spent-or-moved")
        tap("Moved"); pick("To", "Groww"); see("Net worth stays the same."); tap("Save"); see("Saved.")
        assertEquals(0, stored()!!.gain)

        // The next month the same amount is recognised, and so is the card's whole bill.
        tap("SBI"); type("What the bank shows now", "3000"); tap("Moved to Groww, like before"); see("SBI \u20B93,000, Groww \u20B945,000"); tap("Save"); see("Saved.")
        add(); tap("Came in"); type("Amount", "9000"); tap("Save"); see("Saved.")
        tap("SBI"); type("What the bank shows now", "7000"); tap("Paid the Slice card bill"); see("Slice card \u20B90 owed"); tap("Save"); see("Saved.")
        tap("SBI"); type("What the bank shows now", "6000"); tap("Loan repaid"); see("\u20B999,000 left to Lender A."); tap("Save"); see("Saved.")
        assertEquals(9_000_00, stored()!!.gain)
        assertEquals(listOf(EntryType.MOVE, EntryType.MOVE, EntryType.IN, EntryType.MOVE, EntryType.LOAN), stored()!!.entries.map { it.type })
    }

    @Test fun `a chit paid out early is owed, not earned`() {
        setUp()
        tap("Balances"); tap("+ Account"); tap("Savings"); type("Name", "Chit fund"); tap("Save"); see("Added.")
        add(); tap("Moved"); type("Amount", "2000"); pick("To", "Chit fund"); tap("Save"); see("Saved.")
        add(); tap("Moved"); type("Amount", "24000"); pick("From", "Chit fund"); pick("To", "SBI"); tap("Save"); see("\u20B922,000 owed"); picture("25-chit")
        assertEquals(-25_500_00, stored()!!.netWorth)
        assertEquals(0, stored()!!.gain)
    }

    @Test fun `a wiped app gets everything back, and goes on backing up`() {
        setUp()
        see("No backup yet"); tap("No backup yet"); picture("26-backup")
        val drive = "content://com.google.android.apps.docs.storage/document/1"
        compose.runOnUiThread { model.backup.use(drive) }; see("Google Drive"); see("Given to Drive"); picture("27-backup-on")
        tap("Back"); gone("No backup yet")
        tap("Set a daily budget"); type("Budget on most days", "160")
        compose.onNodeWithContentDescription("Sunday").performClick(); type("Sunday", "200"); tap("Save"); see("Days within budget")
        add(); type("Amount", "230.50"); type("Note", "Tea"); tap("Save"); see("Saved.")
        add(); tap("Loan repaid"); type("Amount", "500"); tap("Save"); see("Loan from Lender A"); tap("Done")
        tap("Home"); tap("Close today"); tap("It matches"); see("day closed"); tap("Done")
        tap("Loans"); tap("+ Loan"); type("Who", "Lender B"); type("Total", "3000"); tap("Into Slice"); tap("Save"); see("Loan saved.")
        runBlocking { Store(db).write { put(QuietDay(day)) } }
        compose.runOnUiThread { model.backup.save() }
        val before = stored()!!
        compose.waitUntil(5_000) { ShadowLooper.idleMainLooper(); "\"quiet\":[\"2027-01-02\"]" in disk.getValue(drive) }

        // The phone is lost: no entries, no settings, nothing half typed.
        db.clearAllTables()
        for (name in listOf("backup", "sheet")) app.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear().commit()
        val fresh = MoneyViewModel(Store(db), SavedStateHandle(), sheet(), backup(), { day })
        fun until(done: () -> Boolean) = compose.waitUntil(5_000) { ShadowLooper.idleMainLooper(); done() }
        until { fresh.ready }; assertEquals(Screen.SETUP_HAVE, fresh.ui.screen)

        // A wrong or cut-off file changes nothing.
        disk["photo"] = "\u0000\u0001"; disk["cut"] = disk.getValue(drive).dropLast(40)
        for (bad in listOf("photo", "cut", "missing")) { fresh.restore(bad); until { fresh.ui.error != null }; assertNull(stored()); fresh.go(Screen.SETUP_HAVE) }

        fresh.restore(drive); until { fresh.ui.screen == Screen.HOME }
        assertEquals(before, stored()); assertEquals(before, fresh.ledger)
        until { fresh.backup.state.value.savedAt != null }

        full = true; fresh.backup.save(evenIfSame = true); until { fresh.backup.state.value.error != null }
    }

    @Test fun `closing the days, to the end of the month`() {
        setUp()
        see("Level 1"); see("30 squares left"); see("\u20B95,500 more to reach level 2"); see("3 more to 3"); picture("29-home-boss")
        tap("Close today"); see("Close Saturday 2 January"); see("Open your bank apps."); picture("30-close")
        tap("SBI"); type("What the bank shows now", "7900"); tap("Spent"); tap("Save")
        see("Close Saturday"); see("\u20B97,900"); tap("All match"); see("29 squares left"); see("2 more to 3"); picture("31-day-closed")
        tap("Done"); see("Today is closed")

        // The next night has one account to check, and nothing entered stays that way until it is said.
        day = LocalDate.of(2027, 1, 5); open()
        see("2 nights are open. One check covers them all."); tap("Close today"); tap("All match"); see("day closed"); see("26 squares left")
        see("Nothing entered today."); assertEquals(0, stored()!!.quiet.size); tap("I spent nothing"); gone("Nothing entered"); assertEquals(setOf(day), stored()!!.quiet)
        tap("Done")
        day = LocalDate.of(2027, 1, 6); open(); tap("Close today"); see("Does your bank app show this?"); compose.onAllNodesWithText("Slice").assertCountEquals(0)
        tap("It matches"); see("2"); tap("Done")

        day = LocalDate.of(2027, 1, 31); open()
        add(); tap("Came in"); type("Amount", "20000"); type("Note", "Salary"); tap("Save"); see("Stay above \u2212\u20B910,000 to reach level 3")
        tap("Close today"); tap("All match"); see("1 square left"); picture("32-last-night"); tap("See January")
        see("January is closed"); see("Level 3"); see("Boss beaten, up 2 levels."); picture("33-beaten"); tap("Next boss"); see("28 squares left"); see("Level 3")

        // February falls short, and is only checked in March.
        day = LocalDate.of(2027, 3, 1); open(); see("February isn\u2019t finished."); tap("Close today"); tap("All match"); tap("See February")
        see("\u20B95,600 short of level 4. The boss comes back in March."); picture("34-survives"); tap("Done"); see("30 squares left")
        assertEquals(3, stored()!!.game!!.level)
    }

    @Test fun `an app from before the game joins it today`() {
        setUp()
        add(); type("Amount", "100"); tap("Save"); see("Saved.")
        db.openHelper.writableDatabase.execSQL("DELETE FROM game")
        day = LocalDate.of(2027, 1, 9)
        val later = MoneyViewModel(Store(db), SavedStateHandle(), sheet(), backup(), { day })
        compose.waitUntil(5_000) { ShadowLooper.idleMainLooper(); later.ready }
        assertEquals(com.moneytracker.v1.domain.Game(from = day, first = -25_500_00), later.ledger.game)
        assertEquals(1, later.ledger.entries.size)
    }

    @Test fun `borrowing into a bank shows in the list and can be undone`() {
        setUp()
        tap("Loans"); tap("+ Loan"); type("Who", "Lender B"); type("Total", "3000")
        tap("Into Slice"); see("Slice goes up by \u20B93,000. Not counted as income."); tap("Save"); see("Loan saved.")
        assertEquals(-25_500_00, stored()!!.netWorth)
        tap("Home"); tap("Borrowed from Lender B"); tap("Delete"); tap("Tap again to delete"); see("Loan deleted.")
        assertEquals(1, stored()!!.loans.size)
    }

    @Test fun `setup refuses what does not add up, and survives being closed`() {
        type("Amount for SBI", "10")
        // Android closing the app and opening it again: same saved state, new everything else.
        val again = MoneyViewModel(Store(db), kept, sheet(), backup(), { day })
        compose.waitUntil(5_000) { ShadowLooper.idleMainLooper(); again.ready }
        assertEquals("10", again.ui.setup.accounts.first().amount)

        tap("Next"); type("Who", "Lender A"); tap("Finish")
        see("Each loan needs a name and a total.")
        type("Total", "100"); type("Already paid", "200"); tap("Finish")
        see("Already paid is more than the total.")
        assertNull(stored())
    }

    @Test fun `a day before the start can not be saved`() {
        setUp()
        add(); type("Amount", "5")
        compose.runOnUiThread { model.setEntry(model.ui.entry.copy(day = LocalDate.of(2026, 12, 31).toEpochDay())) }
        tap("Save"); see("Pick 2 January or later.")
        assertEquals(0, stored()!!.entries.size)
    }

    @Test fun `each field is named once, so a tap or a screen reader finds the box`() {
        setUp()
        add()
        for (name in listOf("Amount", "Note")) {
            compose.onAllNodes(hasText(name)).assertCountEquals(0)
            compose.onAllNodes(hasContentDescription(name)).assertCountEquals(1)
        }
    }

    private val link = "https://script.google.com/macros/s/" + "a".repeat(40) + "/exec"
    private fun connect() {
        tap("Balances"); tap("Google Sheet")
        type("Link from the sheet\u2019s script", link); picture("14-sheet-connect"); tap("Connect")
    }

    /** The app comes to the front, and whatever that sends has been sent. */
    private fun open() {
        var job: Job? = null
        compose.runOnUiThread { job = model.opened() }
        compose.waitUntil(5_000) { ShadowLooper.idleMainLooper(); job!!.isCompleted }
    }

    @Test fun `once connected, each save reaches the sheet, and nothing is sent twice`() {
        setUp()
        assertEquals(0, posted.size)
        connect(); see("Last updated"); see(", match"); picture("15-sheet")
        assertEquals(1, posted.size)
        tap("Back"); see("All match"); tap("Home")

        add(); type("Amount", "250"); tap("Fun"); picture("16-add-kind"); tap("Save"); see("Saved.")
        compose.waitUntil(5_000) { ShadowLooper.idleMainLooper(); posted.size == 2 }
        assertEquals(SpendGroup.FUN, stored()!!.entries.single().group)
        assertTrue(posted.last(), posted.last().contains("\"group\":\"FUN\",\"amount\":25000"))
        picture("17-home-sheet")

        open(); assertEquals(2, posted.size)
        // A new day is news to the sheet even with nothing typed: yesterday is now over.
        day = day.plusDays(1)
        open(); assertEquals(3, posted.size)
    }

    @Test fun `without a connection the entry is kept, and goes the next time the app is opened`() {
        setUp(); connect(); see("Last updated"); tap("Back"); tap("Home")
        val good = answer
        answer = { throw IOException() }
        add(); type("Amount", "250"); tap("Save"); see("Sheet: not up to date")
        assertEquals(1, stored()!!.entries.size)
        answer = good
        open(); gone("Sheet: not up to date")
        assertTrue(posted.last().contains("25000"))
    }

    @Test fun `a difference, a refusal and a wrong link are all said plainly`() {
        setUp()
        tap("Balances"); tap("Google Sheet"); type("Link from the sheet\u2019s script", "https://docs.google.com/x"); tap("Connect")
        see("That isn\u2019t the link."); assertEquals(0, posted.size)
        answer = { """{"ok":true,"checks":[{"name":"Slice","app":150000,"sheet":140000}],"skipped":["2027-01-02: Tea - 10, Cash"]}""" }
        type("Link from the sheet\u2019s script", link); tap("Connect"); see("App \u20B91,500, sheet \u20B91,400"); see("Tea - 10"); picture("18-sheet-off")
        answer = { """{"ok":false,"error":"Nothing was changed."}""" }
        tap("Send now"); see("Nothing was changed.")
        answer = { "<html>Sign in</html>" }
        tap("Send now"); see("access for Anyone")
        tap("Disconnect"); tap("Tap again to disconnect"); see("Connect")
    }

    @Test fun `the nudge asks for what it needs, then a tap on it opens Add`() {
        setUp()
        // Tests start with every permission; take both away, as on a new phone.
        val notes = app.getSystemService(NotificationManager::class.java)
        shadowOf(notes).setNotificationsEnabled(false)
        val ops = app.getSystemService(AppOpsManager::class.java)
        fun usage(mode: Int) = shadowOf(ops).setMode(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), app.packageName, mode)
        usage(AppOpsManager.MODE_IGNORED)

        tap("Balances"); tap("Payment nudge"); see("Off"); tap("Turn on"); see("Allow notifications"); picture("19-nudge")
        assertNull(shadowOf(app).nextStartedService)
        shadowOf(notes).setNotificationsEnabled(true)
        compose.runOnUiThread { nudge.refresh() }; see("Allow usage access")
        tap("Back"); see("Needs a permission"); tap("Home"); see("Payment nudge needs a permission")
        usage(AppOpsManager.MODE_ALLOWED)
        compose.runOnUiThread { nudge.refresh() }
        assertEquals(WatchService::class.java.name, shadowOf(app).nextStartedService.component!!.className)

        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        nudge.ask("com.phonepe.app")
        val note = shadowOf(notes).allNotifications.single()
        assertEquals("You opened PhonePe. Tap to enter it in the app.", note.extras.getString("android.text"))
        assertEquals(MainActivity.ADD, shadowOf(note.contentIntent).savedIntent.action)

        compose.runOnUiThread { model.addFromNudge() }
        type("Amount", "42")
        // A second nudge tapped half way through an entry doesn't wipe it.
        compose.runOnUiThread { model.addFromNudge() }
        assertEquals("42", model.ui.entry.amount)
    }

    private fun spend(amount: String, kind: String = "Daily") { add(); type("Amount", amount); tap(kind); tap("Save"); see("Saved.") }

    @Test fun `before the first entry the days say so`() {
        setUp()
        tap("Set a daily budget"); type("Budget on most days", "160"); tap("Save"); see("None yet")
        tap("Days within budget"); see("No days yet"); tap("Year"); see("No days yet. Tap a month.")
    }

    @Test fun `the daily budget colours the days`() {
        setUp()
        spend("230")
        tap("Set a daily budget"); tap("Save"); see("Type how much on most days.")
        type("Budget on most days", "160")
        compose.onNodeWithContentDescription("Sunday").performClick(); tap("Save"); see("Type an amount for Sunday")
        type("Sunday", "200"); type("Fun, per month", "2000"); picture("20-budget"); tap("Save")
        // 2 January is a Saturday: 230 of 160 is 44% over.
        see("0 of 1"); tap("Days within budget"); see("Sat 2"); see("\u20B9230 of \u20B9160")
        day("2 January, \u20B9230, over").assertExists()
        tap("\u2039 Home")

        day = LocalDate.of(2027, 1, 5)
        compose.runOnUiThread { model.opened() }
        add(); type("Amount", "190"); see("Today \u20B9190 of \u20B9160."); picture("21-add-heat")
        tap("Fun"); see("Fun \u20B9190 of \u20B92,000 this month."); tap("Save"); see("Saved.")
        tap("Days within budget"); see("0 of 1 within budget, 2 empty"); see("plus \u20B9190 Fun"); see("\u20B9190 of \u20B92,000")
        day("3 January, \u20B90, nothing entered").performClick(); see("Nothing entered"); tap("I spent nothing"); see("1 of 2 within budget, 1 empty")
        picture("22-days")

        // Spending added from a day lands on that day and comes back to it.
        day("4 January, \u20B90, nothing").performClick(); tap("+ Spending"); type("Amount", "300"); tap("Save"); see("Saved."); see("\u20B9300 of \u20B9160")
        day("4 January, \u20B9300, far over").assertExists()
        tap("Year"); see("1 of 3 days within budget"); picture("23-year")

        // A new budget leaves the days before it as they were.
        tap("Budget"); type("Budget on most days", "1000"); tap("Save"); tap("Month"); see("1 of 3 within budget")
        assertEquals(2, stored()!!.budgets.size)
    }
}
