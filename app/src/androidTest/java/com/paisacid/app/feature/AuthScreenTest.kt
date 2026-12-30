package com.paisacid.app.feature

import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.paisacid.app.core.design.CasebookTheme
import com.paisacid.app.feature.auth.AuthMode
import com.paisacid.app.feature.auth.AuthScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.util.UUID

/** Exercise the UI contract without sending credentials to a live Supabase project. */
class AuthScreenTest {
    @get:Rule val rule = createComposeRule()
    private val testEmail = "detective@example.com"
    private val generated = UUID.randomUUID().toString()
    private val submissions = mutableListOf<Triple<AuthMode, String, String>>()

    private fun show(initial: AuthMode = AuthMode.LOGIN) {
        rule.setContent {
            var screen by remember { mutableStateOf(initial) }
            CasebookTheme {
                AuthScreen(
                    mode = screen,
                    busy = false,
                    error = null,
                    message = null,
                    configured = true,
                    onMode = { screen = it },
                    onSubmit = { email, password ->
                        submissions += Triple(screen, email, password)
                        if (screen == AuthMode.SIGNUP) screen = AuthMode.VERIFY
                    },
                    onGuest = {},
                    onCancelRecovery = { screen = AuthMode.LOGIN }
                )
            }
        }
    }

    private fun submit() = rule.onNodeWithTag("auth_submit").performScrollTo().performClick()

    @Test fun loginValidatesAndTogglesPassword() {
        show()
        submit()
        rule.onNodeWithText("Enter a valid email address.").assertExists()
        rule.runOnIdle { assertTrue(submissions.isEmpty()) }
        rule.onNodeWithTag("auth_email").performScrollTo().performTextInput(testEmail)
        rule.onNodeWithTag("auth_password").performScrollTo().performTextInput(generated)
        rule.onNodeWithContentDescription("Show password").performScrollTo().performClick()
        rule.onNodeWithContentDescription("Hide password").performScrollTo().performClick()
        submit()
        rule.runOnIdle { assertEquals(Triple(AuthMode.LOGIN, testEmail, generated), submissions.single()) }
    }

    @Test fun signupRejectsShortPasswordAndOffersVerificationResend() {
        show()
        rule.onNodeWithText("Sign up").performScrollTo().performClick()
        rule.onNodeWithTag("auth_email").performScrollTo().performTextInput(testEmail)
        rule.onNodeWithTag("auth_password").performScrollTo().performTextInput(generated.take(4))
        submit()
        rule.onNodeWithText("Use at least 8 characters.").assertExists()
        rule.onNodeWithTag("auth_password").performScrollTo().performTextReplacement(generated)
        submit()
        rule.onNodeWithText("Check your inbox").assertExists()
        rule.onNodeWithTag("auth_password").assertDoesNotExist()
        submit()
        rule.runOnIdle {
            assertEquals(
                listOf(Triple(AuthMode.SIGNUP, testEmail, generated), Triple(AuthMode.VERIFY, testEmail, "")),
                submissions
            )
        }
    }

    @Test fun forgotPasswordSendsOnlyEmail() {
        show()
        rule.onNodeWithText("Forgot password?").performScrollTo().performClick()
        rule.onNodeWithTag("auth_email").performScrollTo().performTextInput(testEmail)
        rule.onNodeWithTag("auth_password").assertDoesNotExist()
        submit()
        rule.runOnIdle { assertEquals(Triple(AuthMode.FORGOT, testEmail, ""), submissions.single()) }
    }

    @Test fun verifiedRecoveryNeedsOnlyANewPassword() {
        show(AuthMode.RECOVER)
        rule.onNodeWithTag("auth_email").assertDoesNotExist()
        rule.onNodeWithTag("auth_password").performScrollTo().performTextInput(generated)
        submit()
        rule.runOnIdle { assertEquals(Triple(AuthMode.RECOVER, "", generated), submissions.single()) }
    }
}
