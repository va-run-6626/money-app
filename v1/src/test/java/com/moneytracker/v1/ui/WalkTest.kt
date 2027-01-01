package com.moneytracker.v1.ui

import android.graphics.Bitmap
import android.graphics.Canvas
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
import com.moneytracker.v1.data.MoneyDb
import com.moneytracker.v1.data.Store
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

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

    @Before fun open() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), MoneyDb::class.java)
            .allowMainThreadQueries().build()
        model = MoneyViewModel(Store(db), kept) { day }
        compose.setContent { MoneyApp(model) }
        see("What do you have right now?")
    }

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
        val again = MoneyViewModel(Store(db), kept) { day }
        compose.waitUntil(5_000) { org.robolectric.shadows.ShadowLooper.idleMainLooper(); again.ready }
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
}
