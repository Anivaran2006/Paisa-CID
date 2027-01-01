package com.paisacid.app.feature

import android.os.Build
import android.util.AtomicFile
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.paisacid.app.CasebookApp
import com.paisacid.app.MainActivity
import com.paisacid.app.core.model.Ledger
import com.paisacid.app.data.LedgerRepository
import com.paisacid.app.domain.amountText
import com.paisacid.app.domain.money
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.util.UUID
import kotlin.random.Random

/** Launch the real Activity only on a disposable, empty emulator and use its device account. */
class DeviceCasebookTest {
    @get:Rule val rule = createEmptyComposeRule()

    private fun await(matcher: SemanticsMatcher): SemanticsNodeInteraction {
        rule.waitUntil(timeoutMillis = 120_000) {
            rule.onAllNodes(matcher).fetchSemanticsNodes().size == 1
        }
        return rule.onNode(matcher)
    }

    private fun openTab(name: String) {
        val tab = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)
        await(hasText(name, ignoreCase = true) and tab).performClick()
    }

    private fun checkReports(paise: Long) {
        openTab("Reports")
        await(hasText("Category breakdown")).performScrollTo().assertIsDisplayed()
        await(hasText("Travel")).performScrollTo().assertIsDisplayed()
        await(hasText("Travel pe is mahine ${money(paise)} kharch hue.")).performScrollTo().assertIsDisplayed()
        rule.onNodeWithTag("daily_chart").assertExists()
        rule.onNodeWithTag("monthly_chart").assertExists()
    }

    @Test fun createAccountThenLogInToSaveEditAndDeleteAndLogOut() {
        assumeTrue("Requires Android Emulator", Build.HARDWARE in setOf("ranchu", "goldfish"))
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as CasebookApp
        val services = runBlocking { app.graph.await() }
        assumeTrue("Requires no active cloud user", services.auth.session.value == null)
        val owner = LedgerRepository.LOCAL
        val original = runBlocking { services.repo.observe(owner).first() }
        assumeTrue("Requires an empty local casebook", original == Ledger())
        assumeTrue("Requires no device account", app.noBackupFilesDir.listFiles().orEmpty()
            .none { it.name.startsWith("paisa-device-account") })
        assumeTrue("Requires an empty split directory", runBlocking {
            services.splits.observe(owner).first() == null && services.splits.recipients(owner).first().isEmpty()
        })
        val address = "sample-${UUID.randomUUID()}@example.com"
        val password = UUID.randomUUID().toString()
        val existingGuest = services.prefs.getBoolean("guest", false)
        val hadGuestFlag = services.prefs.contains("guest")
        val note = "Metro " + UUID.randomUUID()
        val originalPaise = Random.nextLong(1200, 99999)
        val editedPaise = originalPaise + 123
        try {
            // A v1 installation may have been left open. That flag must never bypass the account.
            services.prefs.edit().putBoolean("guest", true).apply()
            ActivityScenario.launch(MainActivity::class.java).use {
                if (services.auth.configured) {
                    await(hasTestTag("switch_storage")).performScrollTo().performClick()
                }
                await(hasTestTag("auth_confirm"))
                rule.onNodeWithText("Open local casebook").assertDoesNotExist()
                await(hasTestTag("auth_email")).performTextReplacement(address)
                await(hasTestTag("auth_password")).performTextReplacement(password)
                await(hasTestTag("auth_confirm")).performTextReplacement("incorrect")
                await(hasTestTag("auth_submit") and isEnabled()).performSemanticsAction(SemanticsActions.OnClick)
                await(hasText("Passwords don’t match."))
                await(hasTestTag("auth_confirm")).performScrollTo().performTextReplacement(password)
                await(hasTestTag("auth_submit") and isEnabled()).performSemanticsAction(SemanticsActions.OnClick)
                await(hasText("Welcome back"))
                rule.onNodeWithTag("auth_confirm").assertDoesNotExist()
                rule.onNodeWithTag("auth_password").assertTextContains("")
                rule.onNodeWithText("Home").assertDoesNotExist()
                await(hasTestTag("auth_password")).performTextReplacement(password)
                await(hasTestTag("auth_submit") and isEnabled()).performSemanticsAction(SemanticsActions.OnClick)
                await(hasText("Add expense", substring = true) and hasClickAction()).performScrollTo().performClick()
                await(hasTestTag("entry_amount")).performScrollTo().performTextInput(amountText(originalPaise))
                rule.onNodeWithText("Travel").performScrollTo().performClick()
                rule.onNodeWithTag("entry_note").performScrollTo().performTextInput(note)
                await(hasTestTag("entry_save") and isEnabled()).performSemanticsAction(SemanticsActions.OnClick)
                checkReports(originalPaise)

                openTab("History")
                await(hasTestTag("history_list")).performScrollToNode(hasText(note))
                rule.onNodeWithText(note).performClick()
                await(hasTestTag("entry_amount")).performScrollTo().performTextReplacement(amountText(editedPaise))
                await(hasTestTag("entry_save") and isEnabled()).performSemanticsAction(SemanticsActions.OnClick)
                checkReports(editedPaise)
                rule.onNodeWithText(money(originalPaise)).assertDoesNotExist()

                openTab("History")
                await(hasTestTag("history_list")).performScrollToNode(hasText(note))
                await(hasContentDescription("Delete Travel −${money(editedPaise)}")).performClick()
                await(hasText("Delete")).performClick()
                await(hasText("No entries yet")).assertExists()
                openTab("Reports")
                await(hasText("No expenses recorded for", substring = true)).performScrollTo().assertIsDisplayed()
                await(hasContentDescription("Settings")).performClick()
                await(hasText("Log out")).performScrollTo().assertIsEnabled()
                    .performSemanticsAction(SemanticsActions.OnClick)
                await(hasTestTag("confirm_logout")).performClick()
                await(hasText("Welcome back"))
                rule.onNodeWithText("Home").assertDoesNotExist()
            }
        } finally {
            // On failure remove only the tagged entry generated by this test. Never clear an app database.
            runBlocking {
                services.repo.observe(owner).first().entries.singleOrNull { it.note == note }?.let {
                    services.repo.delete(owner, it.id, it)
                }
            }
            if (services.device.email == address) {
                AtomicFile(File(app.noBackupFilesDir, "paisa-device-account.v1")).delete()
            }
            if (!existingGuest) {
                val editor = services.prefs.edit()
                if (hadGuestFlag) editor.putBoolean("guest", false) else editor.remove("guest")
                editor.apply()
            }
        }
    }
}
