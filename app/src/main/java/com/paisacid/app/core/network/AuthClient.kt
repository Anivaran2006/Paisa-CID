package com.paisacid.app.core.network

import android.content.Context
import android.net.Uri
import com.paisacid.app.core.network.SessionStore.Record
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.URI
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.UUID

data class Account(val id: String, val email: String, val recovering: Boolean = false)

/**
 * One instance per application, shared by foreground actions and WorkManager.
 * A cached identity lets Room remain available offline. Only Supabase can issue a new identity.
 */
class AuthClient internal constructor(private val vault: SessionStore, private val api: CloudTransport) {
    constructor(context: Context) : this(SessionVault(context.applicationContext), SupabaseHttp)

    private val lock = Mutex()
    val configured = api.configured
    private var tokens = if (configured) {
        runCatching { vault.read(Record.SESSION)?.let { Tokens(it) } }.getOrNull()
    } else null
    private val account = MutableStateFlow(tokens?.account)
    val session: StateFlow<Account?> = account.asStateFlow()

    suspend fun signIn(email: String, password: String) = serialized {
        val response = api.request(
            "/auth/v1/token?grant_type=password",
            JSONObject().put("email", email.trim()).put("password", password),
        )
        accept(Tokens.fromResponse(JSONObject(response)))
    }

    /** Returns false when email confirmation is required. */
    suspend fun signUp(email: String, password: String): Boolean = serialized {
        checkPassword(password)
        startEmail("signup", email, JSONObject().put("password", password))
    }

    suspend fun resendVerification(email: String): Unit = serialized {
        startEmail("resend", email, JSONObject().put("type", "signup"))
        Unit
    }

    suspend fun forgotPassword(email: String): Unit = serialized {
        startEmail("recover", email, JSONObject())
        Unit
    }

    private fun startEmail(action: String, email: String, payload: JSONObject): Boolean {
        val verifier = encode(ByteArray(48).also { SecureRandom().nextBytes(it) })
        val challenge = encode(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray()))
        val result = api.request(
            "/auth/v1/$action?redirect_to=${URLEncoder.encode(CALLBACK, "UTF-8")}",
            payload.put("email", email.trim())
                .put("code_challenge", challenge)
                .put("code_challenge_method", "s256"),
        )
        if (action == "signup" && result.isNotBlank()) {
            val response = JSONObject(result)
            if (!response.isNull("access_token")) {
                // Signup can return tokens when confirmation is disabled. Require a separate login.
                Tokens.fromResponse(response)
                vault.clear(Record.VERIFIER)
                return true
            }
        }
        vault.write(
            Record.VERIFIER,
            JSONObject().put("verifier", verifier).put("email", email.trim())
                .put("recovering", action == "recover"),
        )
        return false
    }

    /** A callback can carry an authorization code only. Never trust a token or account from an Intent. */
    suspend fun handleLink(uri: Uri) = receiveCallback(uri.toString())

    internal suspend fun receiveCallback(link: String) = serialized {
        val uri = runCatching { URI(link) }.getOrNull() ?: throw CloudError(LINK_ERROR)
        if (uri.scheme != "paisacid" || uri.rawAuthority != "auth" ||
            uri.rawPath != "/callback" || !uri.rawFragment.isNullOrEmpty()
        ) throw CloudError(LINK_ERROR)
        val code = uri.rawQuery?.split('&')?.singleOrNull { it.startsWith("code=") }
            ?.substringAfter('=')?.takeIf { it.matches(Regex("[A-Za-z0-9._~-]{1,256}")) }
            ?: throw CloudError(LINK_ERROR)
        val request = vault.read(Record.VERIFIER) ?: throw CloudError(LINK_ERROR)
        val exchange = api.request(
            "/auth/v1/token?grant_type=pkce",
            JSONObject().put("auth_code", code).put("code_verifier", request.getString("verifier")),
        )
        val verified = Tokens.fromResponse(JSONObject(exchange), request.getBoolean("recovering"))
        if (!verified.account.email.equals(request.getString("email"), ignoreCase = true) ||
            tokens?.account?.id?.let { it != verified.account.id } == true
        ) throw CloudError(LINK_ERROR)
        if (verified.account.recovering) accept(verified)
        else vault.clear(Record.VERIFIER)
    }

    suspend fun updatePassword(password: String) = serialized {
        checkPassword(password)
        val current = tokens ?: throw CloudError(SIGN_IN)
        val fresh = validTokens(current.account.id)
        api.request(
            "/auth/v1/user", JSONObject().put("password", password), fresh.access, "PUT",
        )
        accept(Tokens(JSONObject(fresh.json.toString()).put("recovering", false)))
    }

    /** Local logout must work without connectivity, including when the access token expired. */
    suspend fun signOut() = io {
        val old = lock.withLock {
            val previous = tokens
            clearSession()
            previous
        }
        if (old != null) {
            try {
                api.request("/auth/v1/logout?scope=local", JSONObject(), old.access)
            } catch (_: CloudError) {
                // Credential removal never depends on availability of the remote revocation endpoint.
            }
        }
    }

    internal suspend fun ledgerRequest(owner: String, path: String, body: JSONObject? = null): String = io {
        val active = lock.withLock { validTokens(owner, allowRecovery = false) }
        try {
            api.request("/rest/v1/$path", body, active.access)
        } catch (e: CloudError) {
            if (e.status != 401) throw e
            // The server may expire a token earlier than the device clock suggests.
            val retry = lock.withLock { validTokens(owner, active.access, allowRecovery = false) }
            api.request("/rest/v1/$path", body, retry.access)
        }
    }

    private fun validTokens(owner: String, rejected: String? = null, allowRecovery: Boolean = true): Tokens {
        val previous = tokens?.takeIf {
            it.account.id == owner && (allowRecovery || !it.account.recovering)
        } ?: throw CloudError(SIGN_IN)
        if (previous.access != rejected && previous.expiry > now() + 60) return previous
        val response = try {
            api.request(
                "/auth/v1/token?grant_type=refresh_token",
                JSONObject().put("refresh_token", previous.refresh),
            )
        } catch (e: CloudError) {
            // An outage must never lock someone out of their unsynced Room entries.
            if (e.code in TERMINAL_ERRORS) {
                clearSession()
                throw CloudError(SIGN_IN)
            }
            throw e
        }
        val next = Tokens.fromResponse(JSONObject(response), previous.account.recovering)
        if (next.account.id != owner) throw CloudError(SIGN_IN)
        persist(next)
        return next
    }

    private fun clearSession() {
        vault.clear(Record.VERIFIER)
        vault.clear(Record.SESSION)
        tokens = null
        account.value = null
    }

    private fun accept(next: Tokens) {
        vault.clear(Record.VERIFIER)
        persist(next)
    }

    private fun persist(next: Tokens) {
        vault.write(Record.SESSION, next.json)
        tokens = next
        account.value = next.account
    }

    private suspend fun <T> serialized(action: () -> T): T = io { lock.withLock { action() } }

    private suspend fun <T> io(action: suspend () -> T): T = withContext(Dispatchers.IO) {
        try {
            action()
        } catch (e: CancellationException) {
            throw e
        } catch (e: CloudError) {
            throw e
        } catch (_: Exception) {
            // JSON exceptions may contain the entire response, including credentials.
            throw CloudError("Couldn’t verify the cloud response. Please try again.")
        }
    }

    private fun checkPassword(password: String) {
        if (password.length < 8 || password.toByteArray().size > 72) {
            throw CloudError("Use at least 8 characters and at most 72 bytes.")
        }
    }

    private class Tokens(val json: JSONObject) {
        val account = Account(
            UUID.fromString(json.getString("id")).toString(),
            json.getString("email"),
            json.getBoolean("recovering"),
        )
        val access = json.getString("access").also { require(it.isNotBlank()) }
        val refresh = json.getString("refresh").also { require(it.isNotBlank()) }
        val expiry = json.getLong("expiry")

        companion object {
            fun fromResponse(data: JSONObject, recovering: Boolean = false): Tokens {
                val user = data.getJSONObject("user")
                return Tokens(
                    JSONObject()
                        .put("id", user.getString("id"))
                        .put("email", user.getString("email"))
                        .put("recovering", recovering)
                        .put("access", data.getString("access_token"))
                        .put("refresh", data.getString("refresh_token"))
                        .put("expiry", now() + data.getLong("expires_in")),
                )
            }
        }
    }

    private companion object {
        const val CALLBACK = "paisacid://auth/callback"
        const val LINK_ERROR = "Open the latest email on this device or request a new link."
        const val SIGN_IN = "Please sign in again. Your local entries are still on this device."
        val TERMINAL_ERRORS = setOf(
            "refresh_token_already_used", "refresh_token_not_found", "session_expired",
            "session_not_found", "user_banned", "user_not_found",
        )

        fun now() = System.currentTimeMillis() / 1000

        fun encode(bytes: ByteArray): String = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }
}
