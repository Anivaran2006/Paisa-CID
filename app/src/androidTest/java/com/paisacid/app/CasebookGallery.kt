package com.paisacid.app

import android.graphics.Bitmap
import android.os.Build
import androidx.core.view.drawToBitmap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.paisacid.app.core.model.Category
import com.paisacid.app.core.model.Entry
import com.paisacid.app.core.model.Kind
import com.paisacid.app.core.model.Ledger
import com.paisacid.app.core.model.Payment
import com.paisacid.app.data.LedgerRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.time.LocalDate
import java.time.YearMonth
import java.util.UUID

/**
 * Optional documentation captures from the real Activity. Use a clean disposable emulator.
 * adb shell am instrument -w -e class com.paisacid.app.CasebookGallery -e captureGallery true
 *     com.paisacid.app.test/androidx.test.runner.AndroidJUnitRunner
 * adb exec-out run-as com.paisacid.app cat cache/gallery/home.png > home.png
 */
@OptIn(ExperimentalTestApi::class)
class CasebookGallery {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun capture() {
        assumeTrue(
            "The gallery requires an explicit captureGallery=true instrumentation argument.",
            InstrumentationRegistry.getArguments().getString("captureGallery") == "true"
        )
        check(BuildConfig.DEBUG && Build.HARDWARE in setOf("ranchu", "goldfish"))
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as CasebookApp
        val services = runBlocking { app.graph.await() }
        check(!services.auth.configured && services.auth.session.value == null)
        check(app.noBackupFilesDir.listFiles().orEmpty().none { it.name.startsWith("paisa-") })
        val repo = services.repo
        val owner = LedgerRepository.LOCAL
        check(runBlocking { repo.observe(owner).first() } == Ledger()) { "Use an empty local casebook." }
        val folder = File(app.cacheDir, "gallery").apply { check(isDirectory || mkdirs()) }
        val prefs = services.prefs
        val prior = listOf("guest", "dark", "motion").associateWith { prefs.all[it] as? Boolean }
        val today = LocalDate.now()
        val month = YearMonth.from(today)
        val samples = sampleEntries(today)
        val limit = 18_500 * 100L

        fun ActivityScenario<MainActivity>.save(name: String) {
            compose.waitForIdle()
            lateinit var image: Bitmap
            onActivity { image = it.window.decorView.drawToBitmap() }
            File(folder, "$name.png").outputStream().buffered().use { stream ->
                check(image.compress(Bitmap.CompressFormat.PNG, 100, stream))
            }
        }

        try {
            prefs.edit().putBoolean("guest", false).putBoolean("dark", true)
                .putBoolean("motion", false).apply()
            runBlocking {
                samples.forEach { repo.save(owner, it) }
                repo.setBudget(owner, month, limit)
            }
            val add = hasText("Add expense", substring = true, ignoreCase = true) and hasClickAction()
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                val open = await(hasText("Open local casebook"))
                scenario.save("welcome")
                open.performScrollTo().performClick()
                await(add)
                scenario.save("home")
                tab("Reports")
                await(hasText("Category breakdown"))
                scenario.save("reports")
                tab("History")
                await(hasTestTag("history_list"))
                scenario.save("history")
                tab("Budget")
                scenario.save("budget")
                tab("Home")
                await(add).performScrollTo().performClick()
                await(hasTestTag("entry_amount"))
                scenario.save("entry")
            }
            prefs.edit().putBoolean("dark", false).apply()
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                await(add)
                scenario.save("ivory")
            }
        } finally {
            val editor = prefs.edit()
            prior.forEach { (key, value) ->
                if (value == null) editor.remove(key) else editor.putBoolean(key, value)
            }
            editor.apply()
            // Only remove unchanged entries created for this invocation, even after a partial run.
            runBlocking {
                val current = repo.observe(owner).first()
                current.entries.filter { it in samples }.forEach { repo.delete(owner, it.id, it) }
                if (current.budgets[month] == limit) repo.setBudget(owner, month, null)
            }
        }
    }

    private fun tab(title: String) {
        val tab = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)
        await(hasText(title, ignoreCase = true) and tab).performClick()
        compose.waitForIdle()
    }

    private fun await(matcher: SemanticsMatcher): SemanticsNodeInteraction {
        compose.waitUntil(timeoutMillis = 45_000) { compose.onAllNodes(matcher).fetchSemanticsNodes().size == 1 }
        return compose.onNode(matcher)
    }

    private fun sampleEntries(today: LocalDate): List<Entry> = buildList {
        fun id() = UUID.randomUUID().toString()
        add(Entry(id(), Kind.INCOME, 48_000 * 100L, today.withDayOfMonth(1), source = "Salary"))
        val amounts = listOf(285, 650, 130, 1_250, 720, 410, 295, 950, 880, 325, 1_120, 165,
            350, 690, 225, 560, 245, 790, 145, 380, 510, 180)
        val labels = listOf(
            Category.FOOD to "Masala dosa & filter coffee",
            Category.TRAVEL to "Metro card recharge",
            Category.FOOD to "Chai & samosas",
            Category.SHOPPING to "Sunday bazaar",
            Category.BILLS to "Mobile bill",
            Category.ENTERTAINMENT to "Cinema tickets",
            Category.FOOD to "Lunch at the canteen"
        )
        amounts.forEachIndexed { index, rupees ->
            val (category, note) = labels[index % labels.size]
            val offset = index * (today.dayOfMonth - 1) / (amounts.size - 1)
            add(Entry(id(), Kind.EXPENSE, rupees * 100L, today.minusDays(offset.toLong()),
                category, Payment.entries[(index + 1) % Payment.entries.size], note = note))
        }
        listOf(12_380, 9_660, 13_500, 10_830, 8_400).forEachIndexed { index, rupees ->
            add(Entry(id(), Kind.INCOME, rupees * 100L, today.minusMonths(index + 1L).withDayOfMonth(1),
                source = "Rent allowance"))
            add(Entry(id(), Kind.EXPENSE, rupees * 100L, today.minusMonths(index + 1L).withDayOfMonth(1),
                Category.BILLS, Payment.BANK, note = "Rent and utilities"))
        }
    }
}
