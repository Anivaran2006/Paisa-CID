package com.paisacid.app.core.network

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import com.paisacid.app.core.network.SessionStore.Record
import org.json.JSONObject
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal interface SessionStore {
    enum class Record { SESSION, VERIFIER }
    fun read(record: Record): JSONObject?
    fun write(record: Record, value: JSONObject)
    fun clear(record: Record)
}

/** Separate authenticated records for a session and the latest verification flow. */
internal class SessionVault(context: Context) : SessionStore {

    private val directory = context.noBackupFilesDir
    private val alias = "paisa.cid.auth.v1"

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        val spec = KeyGenParameterSpec.Builder(
            alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
            .apply { init(spec) }.generateKey()
    }

    private fun file(record: Record) = AtomicFile(File(directory, "paisa-${record.name}.bin"))

    private fun aad(record: Record) = "$alias/${record.name}/${SupabaseHttp.origin}".toByteArray()

    override fun read(record: Record): JSONObject? = runCatching {
        val bytes = file(record).readFully()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, IV_LENGTH))
        cipher.updateAAD(aad(record))
        JSONObject(String(cipher.doFinal(bytes, IV_LENGTH, bytes.size - IV_LENGTH), Charsets.UTF_8))
    }.getOrNull() // Missing, damaged or invalidated credentials require a new sign-in.

    override fun write(record: Record, value: JSONObject) {
        try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key()) // Fresh, provider-generated IV for every write.
            cipher.updateAAD(aad(record))
            check(cipher.iv.size == IV_LENGTH)
            val bytes = cipher.iv + cipher.doFinal(value.toString().toByteArray())
            val storage = file(record)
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
            throw CloudError("Couldn’t save a secure session. Check device storage and retry.")
        }
    }

    override fun clear(record: Record) {
        val storage = file(record)
        storage.delete()
        if (storage.baseFile.exists()) throw CloudError("Couldn’t clear this session. Please retry.")
    }

    private companion object {
        const val IV_LENGTH = 12
    }
}
