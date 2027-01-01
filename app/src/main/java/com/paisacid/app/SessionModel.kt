package com.paisacid.app

import android.net.Uri
import androidx.compose.runtime.*
import androidx.core.content.edit
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.paisacid.app.core.network.Account
import com.paisacid.app.core.network.CloudError
import com.paisacid.app.data.LedgerRepository
import com.paisacid.app.feature.auth.AuthMode
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collectLatest

class SessionModel(private val services: Services) : ViewModel() {
    private val prefs = services.prefs
    private val auth = services.auth
    val cloudAvailable = auth.configured
    var account by mutableStateOf(auth.session.value)
        private set
    private val device = services.device
    // A cloud session always wins. Only a prior device login can reopen the legacy local ledger.
    private var unlocked by mutableStateOf(account == null && device.signedIn)
    var configured by mutableStateOf(cloudAvailable && !unlocked)
        private set
    val registeredEmail get() = if (configured) null else device.email
    val owner: String?
        get() = when {
            account?.recovering == true -> null
            account != null -> account?.id
            !configured && unlocked -> LedgerRepository.LOCAL
            else -> null
        }
    var dark by mutableStateOf(prefs.getBoolean("dark", true))
        private set
    var motion by mutableStateOf(prefs.getBoolean("motion", true))
        private set
    var sound by mutableStateOf(prefs.getBoolean("sound", false))
        private set
    var mode by mutableStateOf(when {
        account?.recovering == true -> AuthMode.RECOVER
        registeredEmail != null || (configured && prefs.getBoolean("cloudProfile", false)) -> AuthMode.LOGIN
        else -> AuthMode.SIGNUP
    })
        private set
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var message by mutableStateOf<String?>(null)
        private set

    init {
        viewModelScope.launch {
            auth.session.collectLatest { next ->
                val previous = account
                account = next
                if (next != null) {
                    configured = true
                    unlocked = false
                    prefs.edit { putBoolean("cloudProfile", true) }
                    switch(if (next.recovering) AuthMode.RECOVER else AuthMode.LOGIN)
                    if (!next.recovering) services.schedule(next.id)
                } else if (previous != null) {
                    services.cancel(previous.id)
                    switch(AuthMode.LOGIN)
                    message = "Sign in again to reopen this account’s local entries."
                }
            }
        }
    }

    fun setDarkMode(value: Boolean) { dark = value; prefs.edit { putBoolean("dark", value) } }
    fun setAnimations(value: Boolean) { motion = value; prefs.edit { putBoolean("motion", value) } }
    fun setEffects(value: Boolean) { sound = value; prefs.edit { putBoolean("sound", value) } }

    fun switch(newMode: AuthMode) {
        mode = newMode
        error = null
        message = null
    }

    fun switchStorage() {
        if (busy || !cloudAvailable || account != null || unlocked) return
        configured = !configured
        val returning = if (configured) prefs.getBoolean("cloudProfile", false) else device.email != null
        switch(if (returning) AuthMode.LOGIN else AuthMode.SIGNUP)
    }

    private fun runAction(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = null
        message = null
        viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: CloudError) {
                if (e.code == "email_not_confirmed") switch(AuthMode.VERIFY)
                error = e.message
            } catch (_: Exception) {
                error = "Couldn’t complete this request. Please try again."
            } finally {
                busy = false
            }
        }
    }

    fun submit(email: String, password: String) = runAction {
        if (!configured) {
            try {
                when (mode) {
                    AuthMode.SIGNUP -> {
                        device.register(email, password)
                        switch(AuthMode.LOGIN)
                        message = "Account created. Enter your password to log in."
                    }
                    AuthMode.LOGIN -> {
                        device.login(email, password)
                        unlocked = true
                    }
                    else -> switch(AuthMode.LOGIN)
                }
            } catch (e: IllegalArgumentException) {
                error = e.message
            }
            return@runAction
        }
        when (mode) {
            AuthMode.LOGIN -> auth.signIn(email, password)
            AuthMode.SIGNUP -> {
                val confirmed = auth.signUp(email, password)
                prefs.edit { putBoolean("cloudProfile", true) }
                switch(if (confirmed) AuthMode.LOGIN else AuthMode.VERIFY)
                if (confirmed) message = "Account created. Log in to continue."
            }
            AuthMode.VERIFY -> {
                auth.resendVerification(email)
                message = "Check your email for a fresh verification link."
            }
            AuthMode.FORGOT -> {
                auth.forgotPassword(email)
                switch(AuthMode.LOGIN)
                message = "If this account exists, a reset link is on its way. Open it on this device."
            }
            AuthMode.RECOVER -> auth.updatePassword(password)
        }
    }

    fun link(uri: Uri) {
        if (cloudAvailable && !unlocked && uri.scheme == "paisacid" && uri.host == "auth" && uri.path == "/callback") {
            runAction {
                auth.handleLink(uri)
                if (auth.session.value == null) {
                    configured = true
                    switch(AuthMode.LOGIN)
                    message = "Email verified. Log in to continue."
                }
            }
        }
    }

    fun reset() = runAction {
        auth.forgotPassword(requireNotNull(account).email)
        message = "Open the password reset email on this device."
    }

    fun signOut() = runAction {
        if (configured) {
            auth.signOut()
        } else {
            device.logout()
            unlocked = false
            switch(AuthMode.LOGIN)
        }
    }
}
