package com.paisacid.app.core.network

import com.paisacid.app.BuildConfig
import org.json.JSONObject
import java.io.IOException
import java.net.URI
import java.net.URL
import javax.net.ssl.HttpsURLConnection

/** Only these local messages are safe to display. Never propagate raw Auth or PostgREST errors. */
internal class CloudError(message: String, val status: Int = 0, val code: String = "") :
    IOException(message)

internal interface CloudTransport {
    val configured: Boolean
    fun request(
        path: String,
        body: JSONObject? = null,
        bearer: String? = null,
        method: String = if (body == null) "GET" else "POST",
    ): String
}

internal object SupabaseHttp : CloudTransport {
    val origin = BuildConfig.SUPABASE_URL.trimEnd('/')
    private val key = BuildConfig.SUPABASE_PUBLISHABLE_KEY
    override val configured = key.startsWith("sb_publishable_") && runCatching {
        val uri = URI(origin)
        uri.scheme == "https" && !uri.host.isNullOrBlank() && uri.rawUserInfo == null &&
            uri.rawPath.isNullOrEmpty() && uri.rawQuery == null && uri.rawFragment == null
    }.getOrDefault(false)

    // Blocking. AuthClient owns the IO dispatch and serializes session changes.
    override fun request(
        path: String,
        body: JSONObject?,
        bearer: String?,
        method: String,
    ): String {
        if (!configured) throw CloudError("Cloud access needs a Supabase project and publishable key.")
        try {
            val connection = URL(origin + path).openConnection() as HttpsURLConnection
            try {
                with(connection) {
                    instanceFollowRedirects = false
                    useCaches = false
                    connectTimeout = 10_000
                    readTimeout = 15_000
                    requestMethod = method
                    setRequestProperty("apikey", key)
                    if (path.startsWith("/auth/")) setRequestProperty("X-Supabase-Api-Version", "2024-01-01")
                    setRequestProperty("Accept", "application/json")
                    setRequestProperty("Cache-Control", "no-store")
                    if (bearer != null) setRequestProperty("Authorization", "Bearer $bearer")
                    if (body != null) {
                        doOutput = true
                        setRequestProperty("Content-Type", "application/json; charset=utf-8")
                        val data = body.toString().toByteArray()
                        setFixedLengthStreamingMode(data.size)
                        outputStream.use { it.write(data) }
                    }
                    val status = responseCode
                    if (status !in 200..299) {
                        val code = runCatching {
                            val payload = JSONObject(errorStream?.bufferedReader()?.use { it.readText() } ?: "{}")
                            payload.optString("error_code", payload.optString("code"))
                        }.getOrDefault("")
                        throw CloudError(message(status, code), status, code)
                    }
                    return if (status == 204) "" else inputStream.bufferedReader().use { it.readText() }
                }
            } finally {
                connection.disconnect()
            }
        } catch (e: CloudError) {
            throw e
        } catch (_: IOException) {
            throw CloudError("Couldn’t reach the cloud. Check your connection and retry.")
        }
    }

    private fun message(status: Int, code: String): String = when (code) {
        "invalid_credentials" -> "Check your email and password."
        "email_not_confirmed" -> "Verify your email before signing in."
        "email_address_invalid", "validation_failed" -> "Check your email address and details."
        "weak_password" -> "Try a longer, stronger password."
        "same_password" -> "Choose a password different from your last one."
        "user_already_exists", "email_exists" -> "Try signing in or resetting your password."
        "flow_state_expired", "flow_state_not_found", "bad_code_verifier", "otp_expired" ->
            "This link expired or belongs to a different device. Request a new email."
        "reauthentication_needed", "reauthentication_not_valid" -> "Sign in again to change your password."
        else -> when (status) {
            401, 403 -> "Access denied. Check your sign-in or cloud configuration."
            429 -> "Too many requests. Please wait a moment before trying again."
            in 500..599 -> "The cloud service is unavailable. Please try again later."
            else -> "The request couldn’t be completed. Please check your details and try again."
        }
    }
}
