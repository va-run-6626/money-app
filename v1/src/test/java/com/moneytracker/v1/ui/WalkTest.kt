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
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.SavedStateHandle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.moneytracker.v1.MainActivity
import com.moneytracker.v1.data.MoneyDb
import com.moneytracker.v1.data.SheetSync
import com.moneytracker.v1.data.Store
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
        model = MoneyViewModel(Store(db), kept, sheet(), { day })
        compose.setContent { MoneyApp(model, nudge) }
        see("What do you have right now?")
    }

    private val posted = mutableListOf<String>()
    private var answer: () -> String = { """{"ok":true,"changed":1,"checks":[{"name":"SBI","app":800000,"sheet":800000}],"skipped":[]}""" }
    private fun sheet() = SheetSync(
        Store(db), ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("sheet", Context.MODE_PRIVATE),
        CoroutineScope(Dispatchers.Main.immediate), { day },
    ) { _, body -> posted += body; answer() }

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
        tap("Next: what you owe")
        type("Amount for Slice card", "5000")
        type("Who do you owe?", "Lender A")
        type("How much in total?", "120000")
        type("Already paid back?", "20000")
        picture("02-setup-owe")
        see("\u2212\u20B925,500")
        tap("Finish")
        see("This is your starting point.")
        picture("03-first-day")
    }

    @Test fun `a month in the life`() {
        setUp()
        day = LocalDate.of(2027, 1, 17)

        tap("+ Add"); tap("Came in"); type("How much?", "40000"); type("Note, if you want", "Salary")
        see("SBI will be \u20B948,000. Net worth goes up by \u20B940,000.")
        tap("Save"); see("Saved.")

        tap("+ Add"); type("How much?", "170"); type("Note, if you want", "Dinner"); tap("Slice card")
        see("Slice card will be \u20B95,170 owed.")
        picture("04-add")
        tap("Save"); see("Up \u20B939,830 since 2 January")

        tap("+ Add"); tap("Moved"); type("How much?", "5170")
        tap("Slice card"); picture("05-moved")
        see("Slice card will be \u20B90 owed. Net worth stays the same.")
        tap("Save"); see("Saved.")

        tap("Loans"); tap("I repaid some"); type("How much?", "7000")
        see("You will still owe Lender A \u20B993,000.")
        picture("06-repay"); tap("Save"); see("\u20B927,000 of \u20B91,20,000 cleared")

        tap("Balances"); picture("07-balances"); tap("Groww")
        type("What is it worth now?", "39750"); see("Value changed by \u2212\u20B9250"); picture("08-fix"); tap("Save")
        tap("Home"); see("Investments moved \u2212\u20B9250"); picture("09-home")

        tap("See all"); picture("10-entries"); tap("Dinner"); type("How much?", "200"); picture("11-change"); tap("Save")
        tap("Back to Home"); see("Up \u20B939,800 since 2 January")

        tap("Loans"); picture("12-loans"); tap("Edit"); see("To delete this loan, first delete its repayments"); picture("13-loan")
        tap("Cancel")

        val ledger = stored()!!
        // -25,500 at the start, 40,000 earned, 200 spent, 250 lost in value.
        assertEquals(14_050_00, ledger.netWorth)
        assertEquals(5, ledger.entries.size)
    }

    @Test fun `deleting takes two taps and puts the balance back`() {
        setUp()
        tap("+ Add"); type("How much?", "100"); tap("Save"); see("Saved.")
        tap("Went out"); tap("Delete"); see("Tap again to delete")
        assertEquals(1, stored()!!.entries.size)
        tap("Tap again to delete"); see("Deleted.")
        assertEquals(-25_500_00, stored()!!.netWorth)
    }

    @Test fun `tapping save twice stores one entry`() {
        setUp()
        tap("+ Add"); type("How much?", "100")
        compose.runOnUiThread { model.saveEntry(); model.saveEntry() }
        see("Saved.")
        assertEquals(1, stored()!!.entries.size)
    }

    @Test fun `renaming an account changes no money, even below zero`() {
        setUp()
        tap("+ Add"); type("How much?", "9000"); tap("SBI"); tap("Save"); see("Saved.")
        tap("Balances"); see("\u2212\u20B91,000"); tap("SBI"); type("Name", "Main bank"); tap("Save"); see("Main bank")
        assertEquals(1, stored()!!.entries.size)
        assertEquals("Main bank", stored()!!.accounts.first().name)
    }

    @Test fun `a balance that is off becomes a correction`() {
        setUp()
        tap("Balances"); tap("Slice card"); type("How much do you owe on it now?", "5200")
        see("The \u20B9200 difference will be added as money that went out."); tap("Save"); see("\u20B95,200 owed")
        assertEquals("Correction", stored()!!.entries.single().note)
        assertEquals(-200_00, stored()!!.gain)
    }

    @Test fun `borrowing into a bank shows in the list and can be undone`() {
        setUp()
        tap("Loans"); tap("+ Add a loan"); type("Who do you owe?", "Lender B"); type("How much in total?", "3000")
        tap("Yes, into Slice"); see("Slice goes up by \u20B93,000. It is not counted as money you earned."); tap("Save loan"); see("Loan saved.")
        assertEquals(-25_500_00, stored()!!.netWorth)
        tap("Home"); tap("Borrowed from Lender B"); tap("Delete"); tap("Tap again to delete"); see("Loan deleted.")
        assertEquals(1, stored()!!.loans.size)
    }

    @Test fun `setup refuses what does not add up, and survives being closed`() {
        type("Amount for SBI", "10")
        // Android closing the app and opening it again: same saved state, new everything else.
        val again = MoneyViewModel(Store(db), kept, sheet(), { day })
        compose.waitUntil(5_000) { ShadowLooper.idleMainLooper(); again.ready }
        assertEquals("10", again.ui.setup.accounts.first().amount)

        tap("Next: what you owe"); type("Who do you owe?", "Lender A"); tap("Finish")
        see("Each loan needs a name and a total.")
        type("How much in total?", "100"); type("Already paid back?", "200"); tap("Finish")
        see("Already paid is more than the total.")
        assertNull(stored())
    }

    @Test fun `a day before the start can not be saved`() {
        setUp()
        tap("+ Add"); type("How much?", "5")
        compose.runOnUiThread { model.setEntry(model.ui.entry.copy(day = LocalDate.of(2026, 12, 31).toEpochDay())) }
        tap("Save"); see("Pick 2 January or later.")
        assertEquals(0, stored()!!.entries.size)
    }

    @Test fun `each field is named once, so a tap or a screen reader finds the box`() {
        setUp()
        tap("+ Add")
        for (name in listOf("How much?", "Note, if you want")) {
            compose.onAllNodes(hasText(name)).assertCountEquals(0)
            compose.onAllNodes(hasContentDescription(name)).assertCountEquals(1)
        }
    }

    private val link = "https://script.google.com/macros/s/" + "a".repeat(40) + "/exec"
    private fun connect() {
        tap("Balances"); tap("Google Sheet")
        type("Paste the link from the sheet\u2019s script", link); picture("14-sheet-connect"); tap("Connect")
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
        connect(); see("Last updated"); see("Match"); picture("15-sheet")
        assertEquals(1, posted.size)
        tap("Back"); tap("Home"); see("all match")

        tap("+ Add"); type("How much?", "250"); tap("Fun"); picture("16-add-kind"); tap("Save"); see("Saved.")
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
        tap("+ Add"); type("How much?", "250"); tap("Save"); see("Sheet: not up to date")
        assertEquals(1, stored()!!.entries.size)
        answer = good
        open(); see("all match")
        assertTrue(posted.last().contains("25000"))
    }

    @Test fun `a difference, a refusal and a wrong link are all said plainly`() {
        setUp()
        tap("Balances"); tap("Google Sheet"); type("Paste the link from the sheet\u2019s script", "https://docs.google.com/x"); tap("Connect")
        see("That isn\u2019t the link."); assertEquals(0, posted.size)
        answer = { """{"ok":true,"checks":[{"name":"Slice","app":150000,"sheet":140000}],"skipped":["2027-01-02: Tea - 10, Cash"]}""" }
        type("Paste the link from the sheet\u2019s script", link); tap("Connect"); see("Off by \u20B9100"); see("Tea - 10"); picture("18-sheet-off")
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
        tap("Back"); tap("Home"); see("Payment nudge: needs a permission")
        usage(AppOpsManager.MODE_ALLOWED)
        compose.runOnUiThread { nudge.refresh() }
        assertEquals(WatchService::class.java.name, shadowOf(app).nextStartedService.component!!.className)

        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        nudge.ask("com.phonepe.app")
        val note = shadowOf(notes).allNotifications.single()
        assertEquals("You opened PhonePe. Tap to enter it in the app.", note.extras.getString("android.text"))
        assertEquals(MainActivity.ADD, shadowOf(note.contentIntent).savedIntent.action)

        compose.runOnUiThread { model.addFromNudge() }
        type("How much?", "42")
        // A second nudge tapped half way through an entry doesn't wipe it.
        compose.runOnUiThread { model.addFromNudge() }
        assertEquals("42", model.ui.entry.amount)
    }
}
