package com.paisacid.app.feature.auth

import android.util.Patterns
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.dp
import com.paisacid.app.core.design.*

enum class AuthMode(val title: String, val action: String) {
    LOGIN("Welcome back", "Sign in"),
    SIGNUP("Join the agency", "Create account"),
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
    onGuest: () -> Unit,
    onCancelRecovery: () -> Unit
) {
    if (!configured) {
        CasebookCover(busy, onGuest)
        return
    }
    var email by rememberSaveable { mutableStateOf("") }
    // Never put a credential or its visibility setting in saved instance state.
    var password by remember(mode) { mutableStateOf("") }
    var visible by remember(mode) { mutableStateOf(false) }
    var validation by remember(mode) { mutableStateOf<String?>(null) }
    val needsEmail = mode != AuthMode.RECOVER
    val needsPassword = mode != AuthMode.FORGOT && mode != AuthMode.VERIFY
    val newPassword = mode == AuthMode.SIGNUP || mode == AuthMode.RECOVER
    val focus = LocalFocusManager.current
    val colors = MaterialTheme.colorScheme
    val back = {
        if (!busy) {
            if (mode == AuthMode.RECOVER) onCancelRecovery() else onMode(AuthMode.LOGIN)
        }
    }
    BackHandler(enabled = busy || mode != AuthMode.LOGIN, onBack = back)

    fun submit() {
        if (busy) return
        focus.clearFocus()
        validation = when {
            needsEmail && !Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches() ->
                "Enter a valid email address."
            needsPassword && password.isEmpty() -> "Enter your password."
            newPassword && password.length < 8 -> "Use at least 8 characters."
            newPassword && password.toByteArray().size > 72 -> "Use a shorter password (72 bytes maximum)."
            else -> null
        }
        if (validation == null) {
            visible = false
            onSubmit(if (needsEmail) email.trim() else "", if (needsPassword) password else "")
        }
    }

    Column(
        Modifier.fillMaxSize().crosshatch().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            Modifier.widthIn(max = 460.dp).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(112.dp), contentAlignment = Alignment.Center) {
                    AgencySeal(Modifier.matchParentSize())
                    Detective(Modifier.fillMaxHeight(.9f))
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                        if (maxWidth.value / LocalDensity.current.fontScale >= 156f) Wordmark()
                        else Text("Paisa CID", style = MaterialTheme.typography.headlineMedium)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Paisa gaya kahan? Hum pata lagayenge.",
                        style = MaterialTheme.typography.bodyMedium,
                        fontStyle = FontStyle.Italic
                    )
                }
            }
            Spacer(Modifier.height(20.dp))
            Paper(Modifier.fillMaxWidth(), receipt = true) {
                Column(
                    Modifier.padding(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Kicker("Agency access", Modifier.weight(1f))
                        FileStamp("Private")
                    }
                    Text(
                        mode.title,
                        Modifier.semantics { heading() },
                        style = MaterialTheme.typography.headlineSmall
                    )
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
                        OutlinedTextField(
                            value = password,
                            onValueChange = { password = it; validation = null },
                            modifier = Modifier.fillMaxWidth().testTag("auth_password").semantics {
                                contentType = if (newPassword) ContentType.NewPassword else ContentType.Password
                            },
                            enabled = !busy,
                            label = { Text(if (newPassword) "New password" else "Password") },
                            leadingIcon = { Icon(Icons.Outlined.Lock, null) },
                            visualTransformation = if (visible) VisualTransformation.None
                                else PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Password,
                                imeAction = ImeAction.Done
                            ),
                            keyboardActions = KeyboardActions(onDone = { submit() }),
                            singleLine = true,
                            trailingIcon = {
                                IconButton(enabled = !busy, onClick = { visible = !visible }) {
                                    Icon(
                                        if (visible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                        if (visible) "Hide password" else "Show password"
                                    )
                                }
                            }
                        )
                        if (newPassword) {
                            Text("At least 8 characters", style = MaterialTheme.typography.bodySmall)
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
                        colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Ink),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("auth_submit"),
                        shape = RoundedCornerShape(6.dp),
                        enabled = !busy
                    ) {
                        if (busy) {
                            CircularProgressIndicator(Modifier.size(22.dp), color = LocalContentColor.current, strokeWidth = 2.dp)
                            Spacer(Modifier.width(10.dp))
                        }
                        Text(mode.action, style = MaterialTheme.typography.titleMedium)
                    }
                    if (mode == AuthMode.LOGIN) {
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
                    } else {
                        if (mode == AuthMode.SIGNUP) {
                            TextButton(enabled = !busy, onClick = { onMode(AuthMode.VERIFY) }) {
                                Text("Need a new verification link?")
                            }
                        }
                        TextButton(enabled = !busy, onClick = back) {
                            Text(if (mode == AuthMode.RECOVER) "Cancel password reset" else "Back to sign in")
                        }
                    }
                }
            }
            if (mode == AuthMode.LOGIN) {
                Spacer(Modifier.height(10.dp))
                TextButton(enabled = !busy, onClick = onGuest) {
                    Icon(Icons.Outlined.FolderOpen, null)
                    Spacer(Modifier.width(10.dp))
                    Text("Open local casebook")
                }
                Text(
                    "Local entries stay on this device, separate from any account. Uninstalling the app deletes them.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant
                )
            }
        }
    }
}
