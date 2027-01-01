package com.paisacid.app.core.network

import android.content.Context
import android.util.AtomicFile
import android.util.Patterns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileNotFoundException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.Locale
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/** One credential guards the existing local casebook. Construct on the service graph's IO thread. */
class DeviceAccount(context: Context, fileName: String = "paisa-device-account.v1") {
    private val storage = AtomicFile(File(context.noBackupFilesDir, fileName))

    @Volatile
    var email: String? = null
        private set
    @Volatile
    var signedIn: Boolean = false
        private set

    init {
        synchronized(lock) {
            // A missing, damaged or pre-session record always requires a password.
            val record = runCatching { read() }.getOrNull()
            email = record?.getString("email")
            signedIn = record?.opt("signedIn") == true
        }
    }

    suspend fun register(email: String, password: String): Unit = withContext(Dispatchers.IO) {
        val address = email.trim().lowercase(Locale.ROOT)
        require(address.length <= 254 && Patterns.EMAIL_ADDRESS.matcher(address).matches()) {
            "Enter a valid email address."
        }
        require(password.length >= 8 && password.toByteArray().size <= 72) {
            "Use at least 8 characters and at most 72 bytes."
        }
        synchronized(lock) {
            require(read() == null) { "This phone already has an account. Log in to continue." }
            val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
            val record = JSONObject()
                .put("email", address)
                .put("salt", Base64.getEncoder().encodeToString(salt))
                .put("verifier", Base64.getEncoder().encodeToString(derive(password, salt)))
            write(record)
            this@DeviceAccount.email = address
            signedIn = false
        }
    }

    suspend fun login(email: String, password: String): Unit = withContext(Dispatchers.IO) {
        synchronized(lock) {
            val record = requireNotNull(read()) { "Create an account on this phone first." }
            val remaining = record.optLong("retryAfter") - System.currentTimeMillis()
            require(remaining <= 0) { "Try again in ${(remaining + 999) / 1000} seconds." }
            val salt = Base64.getDecoder().decode(record.getString("salt"))
            val verifier = Base64.getDecoder().decode(record.getString("verifier"))
            val valid = password.length in 8..72 && password.toByteArray().size <= 72 &&
                MessageDigest.isEqual(derive(password, salt), verifier)
            if (!valid || email.trim().lowercase(Locale.ROOT) != record.getString("email")) {
                val failures = record.optInt("failures") + 1
                record.put("failures", failures)
                if (failures >= 5) record.put("retryAfter", System.currentTimeMillis() + 30_000)
                write(record)
                throw IllegalArgumentException(if (failures >= 5) "Try again in 30 seconds."
                    else "Incorrect email or password.")
            }
            record.remove("failures")
            record.remove("retryAfter")
            write(record.put("signedIn", true))
            this@DeviceAccount.email = record.getString("email")
            signedIn = true
        }
    }

    /** Keep the account and verifier so logging out never removes the casebook. */
    suspend fun logout(): Unit = withContext(Dispatchers.IO) {
        synchronized(lock) {
            val record = read()
            if (record != null && record.has("signedIn")) {
                record.remove("signedIn")
                write(record)
            }
            signedIn = false
        }
    }

    private fun derive(password: String, salt: ByteArray): ByteArray {
        val chars = password.toCharArray()
        val spec = PBEKeySpec(chars, salt, 600_000, 256)
        chars.fill('\u0000')
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    private fun read(): JSONObject? {
        val bytes = try {
            storage.readFully()
        } catch (_: FileNotFoundException) {
            // AtomicFile on older Android releases may still have a previous copy to restore.
            require(!storage.baseFile.exists() && !File(storage.baseFile.path + ".bak").exists()) { READ_ERROR }
            return null
        } catch (_: Exception) {
            throw IllegalArgumentException(READ_ERROR)
        }
        return try {
            JSONObject(String(bytes, Charsets.UTF_8)).also {
                require(it.getString("email").isNotBlank())
                require(Base64.getDecoder().decode(it.getString("salt")).size == 16)
                require(Base64.getDecoder().decode(it.getString("verifier")).size == 32)
            }
        } catch (_: Exception) {
            throw IllegalArgumentException(READ_ERROR)
        }
    }

    private fun write(record: JSONObject) {
        try {
            val bytes = record.toString().toByteArray()
            val stream = storage.startWrite()
            try {
                stream.write(bytes)
                storage.finishWrite(stream)
            } catch (e: Exception) {
                storage.failWrite(stream)
                throw e
            }
            check(storage.readFully().contentEquals(bytes))
        } catch (_: Exception) {
            throw IllegalArgumentException("Couldn’t save this account. Check device storage and try again.")
        }
    }

    private companion object {
        // Serialize all instances, including a second registration started before the first completed.
        val lock = Any()
        const val READ_ERROR = "Couldn’t read the saved account. Your records haven’t been cleared."
    }
}
