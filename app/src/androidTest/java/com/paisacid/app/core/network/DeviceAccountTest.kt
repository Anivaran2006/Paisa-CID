package com.paisacid.app.core.network

import android.util.AtomicFile
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.UUID

class DeviceAccountTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val fileName = "test-device-${UUID.randomUUID()}"
    private val file = File(context.noBackupFilesDir, fileName)
    private val email = "detective@example.com"
    private val password = UUID.randomUUID().toString()
    private fun account() = DeviceAccount(context, fileName)

    @After fun cleanup() = AtomicFile(file).delete()

    private suspend fun rejected(action: suspend () -> Unit) {
        assertTrue(runCatching { action() }.exceptionOrNull() is IllegalArgumentException)
    }

    @Test fun registrationRequiresSeparateLoginAndSurvivesRestart() = runBlocking {
        val first = account()
        val other = account()
        assertNull(first.email)
        assertFalse(first.signedIn)
        rejected { first.login(email, password) }
        rejected { first.register(email, password.take(4)) }
        rejected { first.register("not-an-address", password) }
        first.register(" Detective@Example.com ", password)
        assertEquals(email, first.email)
        assertFalse(file.readText().contains(password))
        rejected { other.register("different@example.com", password) }
        val restored = account()
        assertEquals(email, restored.email)
        assertFalse(restored.signedIn)
        rejected { restored.login(email, "wrong-$password") }
        rejected { restored.login("different@example.com", password) }
        assertFalse(account().signedIn)
        restored.login(" Detective@example.com ", password)
        assertTrue(restored.signedIn)
        val reopened = account()
        assertTrue(reopened.signedIn)
        assertEquals(email, reopened.email)
        assertFalse(file.readText().contains(password))
        reopened.logout()
        assertFalse(reopened.signedIn)
        val loggedOut = account()
        assertFalse(loggedOut.signedIn)
        assertEquals(email, loggedOut.email)
        loggedOut.login(email, password)
        assertTrue(account().signedIn)
    }

    @Test fun repeatedFailuresAreLimitedAcrossInstances() = runBlocking {
        val first = account()
        first.register(email, password)
        repeat(5) { rejected { first.login(email, "short") } }
        rejected { account().login(email, password) }
    }

    @Test fun damagedAccountCannotBeOverwritten() = runBlocking {
        file.writeText("incomplete")
        val first = account()
        assertFalse(first.signedIn)
        rejected { first.register(email, password) }
        rejected { first.login(email, password) }
        assertEquals("incomplete", file.readText())
    }
}
