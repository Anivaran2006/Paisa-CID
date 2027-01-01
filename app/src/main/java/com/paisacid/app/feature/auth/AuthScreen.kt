package com.paisacid.app.feature.auth

import android.util.Patterns
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.dp
import com.paisacid.app.core.design.*

enum class AuthMode(val title: String, val action: String) {
    LOGIN("Welcome back", "Log in"),
    SIGNUP("Create account", "Create account"),
    FORGOT("Forgot password?", "Send reset link"),
    VERIFY("Check your inbox", "Resend verification"),
    RECOVER("Choose a new password", "Update password")
}

@Composable
fun AuthScreen(
    mode: AuthMode,
    busy: Boolean,
    error: String?,
    message: String?,
    configured: Boolean,
    onMode: (AuthMode) -> Unit,
    onSubmit: (email: String, password: String) -> Unit,
    onCancelRecovery: () -> Unit,
    registeredEmail: String? = null,
    onSwitchStorage: (() -> Unit)? = null
) {
    val deviceEmail = registeredEmail.takeUnless { configured }
    var email by rememberSaveable(deviceEmail) { mutableStateOf(deviceEmail.orEmpty()) }
    // Passwords are cleared on mode changes and never enter saved instance state.
    var password by remember(mode) { mutableStateOf("") }
    var confirmation by remember(mode) { mutableStateOf("") }
    var validation by remember(mode) { mutableStateOf<String?>(null) }
    val needsEmail = mode != AuthMode.RECOVER
    val needsPassword = mode != AuthMode.FORGOT && mode != AuthMode.VERIFY
    val newPassword = mode == AuthMode.SIGNUP || mode == AuthMode.RECOVER
    val needsConfirmation = !configured && mode == AuthMode.SIGNUP
    val focus = LocalFocusManager.current
    val colors = MaterialTheme.colorScheme
    val back = {
        if (!busy) {
            if (mode == AuthMode.RECOVER) onCancelRecovery() else onMode(AuthMode.LOGIN)
        }
    }
    BackHandler(enabled = busy || mode !in listOf(AuthMode.LOGIN, AuthMode.SIGNUP), onBack = back)

    fun submit() {
        if (busy) return
        focus.clearFocus()
        validation = when {
            needsEmail && !Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches() ->
                "Enter a valid email address."
            needsPassword && password.isEmpty() -> "Enter your password."
            newPassword && password.length < 8 -> "Use at least 8 characters."
            newPassword && password.toByteArray().size > 72 -> "Use a shorter password (72 bytes maximum)."
            needsConfirmation && password != confirmation -> "Passwords don’t match."
            else -> null
        }
        if (validation == null) {
            onSubmit(if (needsEmail) email.trim() else "", if (needsPassword) password else "")
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            Modifier.widthIn(max = 460.dp).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Wordmark()
            Spacer(Modifier.height(12.dp))
            NightWatch(Modifier.fillMaxWidth().height(if (needsConfirmation) 144.dp else 175.dp)
                .clip(RoundedCornerShape(22.dp)))
            Spacer(Modifier.height(12.dp))
            Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp)) {
                Column(
                    Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        mode.title,
                        Modifier.semantics { heading() },
                        style = MaterialTheme.typography.headlineMedium
                    )
                    if (configured && (mode == AuthMode.LOGIN || mode == AuthMode.SIGNUP)) {
                        Text(
                            "Use your cloud account to send and receive split requests. You’ll stay signed in on this phone.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant
                        )
                    } else if (!configured) {
                        Text(
                            if (needsConfirmation)
                                "One account on this phone. Your email is only for login. Save your password because email recovery is unavailable."
                            else if (deviceEmail == null)
                                "Create an account on this phone before logging in."
                            else "Your casebook stays on this phone. You’ll stay signed in until you log out.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant
                        )
                    }
                    if (mode == AuthMode.FORGOT || mode == AuthMode.VERIFY) {
                        Text(
                            if (mode == AuthMode.FORGOT)
                                "Enter your account email. Open the latest reset link on this phone."
                            else "Open the latest verification link on this phone to finish signing up.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                    if (needsEmail) {
                        OutlinedTextField(
                            value = email,
                            onValueChange = { email = it; validation = null },
                            modifier = Modifier.fillMaxWidth().testTag("auth_email")
                                .semantics { contentType = ContentType.EmailAddress + ContentType.Username },
                            enabled = !busy,
                            readOnly = deviceEmail != null,
                            shape = RoundedCornerShape(13.dp),
                            label = { Text("Email") },
                            leadingIcon = { Icon(Icons.Outlined.AlternateEmail, null) },
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Email,
                                imeAction = if (needsPassword) ImeAction.Next else ImeAction.Done
                            ),
                            keyboardActions = KeyboardActions(onDone = { submit() }),
                            singleLine = true
                        )
                    }
                    if (needsPassword) {
                        PasswordField(
                            value = password,
                            onValueChange = { password = it; validation = null },
                            newPassword = newPassword, busy = busy,
                            next = needsConfirmation, onDone = ::submit
                        )
                        if (needsConfirmation) {
                            PasswordField(
                                value = confirmation,
                                onValueChange = { confirmation = it; validation = null },
                                newPassword = true, busy = busy, confirm = true, onDone = ::submit
                            )
                        }
                    }
                    val issue = validation ?: error
                    (issue ?: message)?.let {
                        Text(
                            it, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                            color = if (issue != null) colors.error else colors.primary,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                    Button(
                        onClick = ::submit,
                        colors = ButtonDefaults.buttonColors(containerColor = Periwinkle, contentColor = Ink),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("auth_submit"),
                        shape = RoundedCornerShape(13.dp),
                        enabled = !busy
                    ) {
                        if (busy) {
                            CircularProgressIndicator(Modifier.size(22.dp), color = LocalContentColor.current, strokeWidth = 2.dp)
                            Spacer(Modifier.width(10.dp))
                        }
                        Text(mode.action, style = MaterialTheme.typography.titleMedium)
                    }
                    if (mode == AuthMode.LOGIN && configured) {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            TextButton(
                                enabled = !busy,
                                onClick = { onMode(AuthMode.FORGOT) },
                                modifier = Modifier.weight(2f, fill = false)
                            ) {
                                Text("Forgot password?")
                            }
                            TextButton(
                                enabled = !busy,
                                onClick = { onMode(AuthMode.SIGNUP) },
                                modifier = Modifier.weight(1f, fill = false)
                            ) {
                                Text("Sign up", color = colors.secondary)
                            }
                        }
                    } else if (mode == AuthMode.SIGNUP) {
                        Row(Modifier.align(Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
                            Text("Already have an account?", style = MaterialTheme.typography.bodyMedium,
                                color = colors.onSurfaceVariant, modifier = Modifier.weight(1f, fill = false))
                            TextButton(enabled = !busy, onClick = back) { Text("Log in") }
                        }
                        if (configured) {
                            TextButton(enabled = !busy, onClick = { onMode(AuthMode.VERIFY) }) {
                                Text("Need a new verification link?")
                            }
                        }
                    } else if (mode == AuthMode.LOGIN) {
                        if (deviceEmail == null) {
                            TextButton(enabled = !busy, onClick = { onMode(AuthMode.SIGNUP) },
                                modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("Create account") }
                        }
                    } else {
                        TextButton(enabled = !busy, onClick = back) {
                            Text(if (mode == AuthMode.RECOVER) "Cancel password reset" else "Back to login")
                        }
                    }
                    if (onSwitchStorage != null && (mode == AuthMode.LOGIN || mode == AuthMode.SIGNUP)) {
                        HorizontalDivider(color = colors.outlineVariant)
                        TextButton(
                            onClick = onSwitchStorage, enabled = !busy,
                            modifier = Modifier.fillMaxWidth().testTag("switch_storage")
                        ) {
                            Icon(if (configured) Icons.Outlined.PhoneAndroid else Icons.Outlined.CloudQueue,
                                null, Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(if (configured) "Use device account" else "Use cloud account")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PasswordField(
    value: String, onValueChange: (String) -> Unit, newPassword: Boolean, busy: Boolean,
    next: Boolean = false, confirm: Boolean = false, onDone: () -> Unit
) {
    var visible by remember(newPassword, busy) { mutableStateOf(false) }
    OutlinedTextField(
        value = value, onValueChange = onValueChange,
        modifier = Modifier.fillMaxWidth().testTag(if (confirm) "auth_confirm" else "auth_password").semantics {
            contentType = if (newPassword) ContentType.NewPassword else ContentType.Password
        },
        shape = RoundedCornerShape(13.dp), enabled = !busy, singleLine = true,
        label = { Text(when {
            confirm -> "Confirm password"
            newPassword -> "New password"
            else -> "Password"
        }) },
        placeholder = if (newPassword && !confirm) ({ Text("At least 8 characters") }) else null,
        leadingIcon = { Icon(Icons.Outlined.Lock, null) },
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Password,
            imeAction = if (next) ImeAction.Next else ImeAction.Done
        ),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        trailingIcon = {
            IconButton(enabled = !busy, onClick = { visible = !visible }) {
                val field = if (confirm) "confirmation" else "password"
                Icon(
                    if (visible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                    if (visible) "Hide $field" else "Show $field"
                )
            }
        }
    )
}
