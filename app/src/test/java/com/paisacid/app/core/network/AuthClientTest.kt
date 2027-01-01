package com.paisacid.app.core.network

import com.paisacid.app.core.network.SessionStore.Record
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger

class AuthClientTest {
    private val owner = UUID.randomUUID().toString()
    private val email = "detective@example.invalid"
    private val password = UUID.randomUUID().toString()
    private val records = mutableMapOf<Record, String>()
    private val store = object : SessionStore {
        override fun read(record: Record) = records[record]?.let { JSONObject(it) }
        override fun write(record: Record, value: JSONObject) { records[record] = value.toString() }
        override fun clear(record: Record) { records.remove(record) }
    }

    private class FakeApi : CloudTransport {
        override val configured = true
        var respond: (String, JSONObject?, String?, String) -> String =
            { _, _, _, _ -> throw AssertionError("No request expected") }
        override fun request(path: String, body: JSONObject?, bearer: String?, method: String) =
            respond(path, body, bearer, method)
    }

    private val api = FakeApi()
    private val auth = AuthClient(store, api)

    private fun tokens(expiry: Long = 3600, access: String = "first") = JSONObject()
        .put("user", JSONObject().put("id", owner).put("email", email))
        .put("access_token", access).put("refresh_token", UUID.randomUUID().toString())
        .put("expires_in", expiry).toString()

    private suspend fun signIn(expiry: Long = 3600) {
        api.respond = { path, body, bearer, method ->
            assertEquals("/auth/v1/token?grant_type=password", path)
            assertEquals("POST", method)
            assertNull(bearer)
            assertEquals(password, body?.getString("password"))
            tokens(expiry)
        }
        auth.signIn(email, password)
        assertEquals(Account(owner, email), auth.session.value)
        assertFalse(records.values.any { password in it })
    }

    private suspend fun expectRejection(action: suspend () -> Unit) {
        try {
            action()
            throw AssertionError("Action unexpectedly succeeded")
        } catch (_: CloudError) {
            // Expected a sanitized failure.
        }
    }

    @Test fun confirmationRequiresLocallyInitiatedFlowAndSingleCode() = runBlocking {
        val link = "paisacid://auth/callback?code=valid"
        expectRejection { auth.receiveCallback(link) }
        api.respond = { path, body, _, _ ->
            assertTrue(path.startsWith("/auth/v1/signup?redirect_to=paisacid%3A%2F%2Fauth%2Fcallback"))
            assertEquals("s256", body?.getString("code_challenge_method"))
            assertFalse(body!!.has("code_verifier"))
            "{}"
        }
        assertFalse(auth.signUp(email, password))
        assertNull(auth.session.value)
        val restarted = AuthClient(store, api)
        expectRejection { restarted.receiveCallback("$link&code=second") }
        expectRejection { restarted.receiveCallback("$link#access_token=untrusted") }
        expectRejection { restarted.receiveCallback("paisacid://attacker/callback?code=valid") }
        api.respond = { path, body, _, _ ->
            assertEquals("/auth/v1/token?grant_type=pkce", path)
            assertEquals("valid", body?.getString("auth_code"))
            assertEquals(store.read(Record.VERIFIER)?.getString("verifier"), body?.getString("code_verifier"))
            tokens()
        }
        restarted.receiveCallback(link)
        assertNull(restarted.session.value)
        assertNull(store.read(Record.SESSION))
        assertNull(store.read(Record.VERIFIER))
        expectRejection { restarted.receiveCallback(link) }
    }

    @Test fun immediatelyConfirmedSignupStillRequiresLogin() = runBlocking {
        api.respond = { _, _, _, _ -> tokens() }
        assertTrue(auth.signUp(email, password))
        assertNull(auth.session.value)
        assertNull(store.read(Record.SESSION))
        signIn()
    }

    @Test fun recoveryBlocksLedgerUntilPasswordIsChanged() = runBlocking {
        api.respond = { path, _, _, _ ->
            when {
                path.startsWith("/auth/v1/recover?") -> "{}"
                path.endsWith("grant_type=pkce") -> tokens()
                else -> throw AssertionError("Unexpected request")
            }
        }
        auth.forgotPassword(email)
        auth.receiveCallback("paisacid://auth/callback?code=valid")
        val restarted = AuthClient(store, api)
        assertEquals(Account(owner, email, recovering = true), restarted.session.value)
        expectRejection { restarted.ledgerRequest(owner, "paisa_ledger") }
        api.respond = { path, _, bearer, method ->
            assertEquals("/auth/v1/user", path)
            assertEquals("PUT", method)
            assertEquals("first", bearer)
            "{}"
        }
        restarted.updatePassword(password)
        assertEquals(Account(owner, email), AuthClient(store, api).session.value)
    }

    @Test fun parallelRequestsShareOneRefreshAndNeverSendForWrongOwner() = runBlocking {
        signIn(expiry = 1)
        val count = AtomicInteger()
        api.respond = { path, _, bearer, _ ->
            if (path.endsWith("grant_type=refresh_token")) {
                count.incrementAndGet()
                tokens(access = "new")
            } else {
                assertEquals("new", bearer)
                "[]"
            }
        }
        expectRejection { auth.ledgerRequest(UUID.randomUUID().toString(), "paisa_ledger") }
        List(6) { async { auth.ledgerRequest(owner, "paisa_ledger") } }.awaitAll()
        assertEquals(1, count.get())
        assertEquals("new", store.read(Record.SESSION)?.getString("access"))
    }

    @Test fun transientRefreshFailurePreservesLocalAccessUntilRevocation() = runBlocking {
        signIn(expiry = 1)
        api.respond = { _, _, _, _ -> throw CloudError("Offline") }
        expectRejection { auth.ledgerRequest(owner, "paisa_ledger") }
        assertEquals(Account(owner, email), AuthClient(store, api).session.value)
        api.respond = { _, _, _, _ -> throw CloudError("Expired", 400, "refresh_token_not_found") }
        expectRejection { auth.ledgerRequest(owner, "paisa_ledger") }
        assertNull(auth.session.value)
        assertNull(AuthClient(store, api).session.value)
    }

    @Test fun localLogoutRemovesCredentialsEvenWhenOffline() = runBlocking {
        signIn()
        api.respond = { _, _, _, _ -> throw CloudError("Offline") }
        auth.signOut()
        assertNull(auth.session.value)
        assertTrue(records.isEmpty())
    }
}
