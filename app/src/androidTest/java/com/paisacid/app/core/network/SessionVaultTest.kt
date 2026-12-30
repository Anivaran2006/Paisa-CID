package com.paisacid.app.core.network

import android.content.ContextWrapper
import androidx.test.platform.app.InstrumentationRegistry
import com.paisacid.app.core.network.SessionStore.Record
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.UUID

class SessionVaultTest {
    @Test fun encryptedSessionReopensAndLogoutClearsIt() {
        // Only synthetic material under a unique cache subdirectory, never the active session.
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val temp = File(app.cacheDir, UUID.randomUUID().toString()).apply { check(mkdir()) }
        val isolated = object : ContextWrapper(app) {
            override fun getNoBackupFilesDir(): File = temp
        }
        val vault = SessionVault(isolated)
        val sample = UUID.randomUUID().toString()
        try {
            assertNull(vault.read(Record.SESSION))
            vault.write(Record.SESSION, JSONObject().put("sample", sample))
            val record = temp.listFiles()!!.single()
            assertFalse(record.readBytes().toString(Charsets.ISO_8859_1).contains(sample))
            val restored = SessionVault(isolated)
            assertEquals(sample, restored.read(Record.SESSION)?.getString("sample"))
            restored.clear(Record.SESSION)
            assertNull(SessionVault(isolated).read(Record.SESSION))
            assertFalse(record.exists())
        } finally {
            vault.clear(Record.SESSION)
            temp.delete()
        }
    }
}
