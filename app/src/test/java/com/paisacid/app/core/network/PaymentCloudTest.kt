package com.paisacid.app.core.network

import com.paisacid.app.core.network.SessionStore.Record
import com.paisacid.app.domain.*
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.util.UUID

/** Exercises the real authenticated RPC client with separate, in-memory account sessions. */
class PaymentCloudTest {
    private fun id() = UUID.randomUUID().toString()
    private val owner = id()
    private val ownerEmail = "organizer@example.invalid"
    private val receiver = "receiver@bank"
    private val first = Recipient(id(), "Private Contact", "+919000000001", "personal@bank", "one@example.invalid")
    private val second = Recipient(id(), "Other Contact", "+919000000002", "", "two@example.invalid")
    private val plan = SplitPlan(id(), 10_000L, listOf(
        SplitPart(1, 3334, receiver, recipient = first),
        SplitPart(2, 3333, receiver, recipient = second),
        SplitPart(3, 3333, receiver)
    ), receiver)

    private class Session(uid: String, email: String) : SessionStore, CloudTransport {
        override val configured = true
        private val token = UUID.randomUUID().toString()
        private val records = mutableMapOf(Record.SESSION to JSONObject()
            .put("id", uid).put("email", email).put("recovering", false)
            .put("expiry", System.currentTimeMillis() / 1000 + 3600)
            .put("access", token).put("refresh", UUID.randomUUID().toString()).toString())
        override fun read(record: Record) = records[record]?.let { JSONObject(it) }
        override fun write(record: Record, value: JSONObject) { records[record] = value.toString() }
        override fun clear(record: Record) { records.remove(record) }

        fun client() = SupabasePayments(AuthClient(this, this))
        val calls = mutableListOf<Pair<String, JSONObject>>()
        var response = ""
        var loseResponse = false
        override fun request(path: String, body: JSONObject?, bearer: String?, method: String): String {
            assertEquals("POST", method)
            assertEquals(token, bearer)
            calls.add(path to requireNotNull(body))
            if (loseResponse) throw CloudError("Offline")
            return response
        }
    }

    private val organizer = Session(owner, ownerEmail)

    @Test fun lostAcknowledgementAndRestartReuseOneIdPerAssignedShare() = runBlocking {
        organizer.loseResponse = true
        assertTrue(runCatching { organizer.client().publish(owner, plan) }.exceptionOrNull() is CloudError)
        organizer.loseResponse = false
        organizer.client().publish(owner, plan)
        assertEquals(2, organizer.calls.size)
        val (path, body) = organizer.calls.first()
        assertEquals("/rest/v1/rpc/paisa_request_split", path)
        assertEquals(path, organizer.calls.last().first)
        assertEquals(body.toString(), organizer.calls.last().second.toString())
        assertEquals(setOf("p_receiver", "p_plan", "p_parts"), body.keys().asSequence().toSet())
        assertEquals(receiver, body.getString("p_receiver"))
        assertEquals(plan.id, body.getString("p_plan"))
        val parts = body.getJSONArray("p_parts")
        assertEquals(2, parts.length())
        val ids = mutableSetOf<String>()
        listOf(first, second).forEachIndexed { i, person ->
            val part = parts.getJSONObject(i)
            assertEquals(setOf("id", "index", "paise", "email"), part.keys().asSequence().toSet())
            assertTrue(ids.add(UUID.fromString(part.getString("id")).toString()))
            assertEquals(i + 1, part.getInt("index"))
            assertEquals(plan.parts[i].paise, part.getLong("paise"))
            assertEquals(person.email, part.getString("email"))
            for (privateField in listOf(person.name, person.mobile, person.id, person.upiId).filter(String::isNotBlank)) {
                assertFalse(body.toString().contains(privateField))
            }
        }
        val paid = plan.parts.first().copy(status = PartStatus.PAID)
        organizer.client().publish(owner, plan.copy(parts = listOf(paid) + plan.parts.drop(1)))
        val remaining = organizer.calls.last().second.getJSONArray("p_parts")
        assertEquals(1, remaining.length())
        assertEquals(parts.getJSONObject(1).toString(), remaining.getJSONObject(0).toString())
    }

    @Test fun payerReceivesOnlyTheirShareAndReportsSeparatelyFromOrganizerReceipt() = runBlocking {
        val sender = organizer.client()
        sender.publish(owner, plan)
        val row = organizer.calls.single().second.getJSONArray("p_parts").getJSONObject(1)
        val requestId = row.getString("id")
        val payerId = id()
        val payer = Session(payerId, second.email)
        payer.response = JSONArray().put(JSONObject()
            .put("id", requestId).put("index", row.getInt("index"))
            .put("paise", row.getLong("paise")).put("receiver", receiver)).toString()
        val client = payer.client()
        assertEquals(second.email, client.email)
        assertEquals(listOf(PaymentRequest(requestId, 2, 3333L, receiver)), client.incoming(payerId))
        assertEquals("/rest/v1/rpc/paisa_my_requests", payer.calls.single().first)
        assertEquals(0, payer.calls.single().second.length())

        payer.response = ""
        client.reported(payerId, requestId)
        assertRpc(payer.calls.last(), "paisa_report_paid", "p_id", requestId)
        payer.response = "[]"
        assertTrue(payer.client().incoming(payerId).isEmpty())
        sender.received(owner, plan, 2)
        assertRpc(organizer.calls.last(), "paisa_finish_request", "p_id", requestId)
        sender.cancel(owner, plan.id)
        assertRpc(organizer.calls.last(), "paisa_cancel_split", "p_plan", plan.id)
    }

    private fun assertRpc(call: Pair<String, JSONObject>, rpc: String, key: String, value: String) {
        assertEquals("/rest/v1/rpc/$rpc", call.first)
        assertEquals(setOf(key), call.second.keys().asSequence().toSet())
        assertEquals(value, call.second.getString(key))
    }

    @Test fun aStaleAccountCannotUseTheActiveLoginForAnyRequest() = runBlocking {
        val client = organizer.client()
        val other = id()
        val actions = listOf<suspend () -> Unit>(
            { client.publish(other, plan) },
            { client.incoming(other) },
            { client.reported(other, id()) },
            { client.received(other, plan, 1) },
            { client.cancel(other, plan.id) }
        )
        actions.forEach { assertTrue(runCatching { it() }.exceptionOrNull() is CloudError) }
        assertTrue(organizer.calls.isEmpty())
    }

    @Test fun selfRequestsAndInvalidDestinationsFailBeforeTransmission() = runBlocking {
        val client = organizer.client()
        val self = first.copy(email = ownerEmail.uppercase())
        val invalid = listOf(
            plan.copy(collectTo = "receiver@bank&am=1"),
            plan.copy(parts = listOf(plan.parts.first().copy(recipient = self))),
            plan.copy(parts = listOf(plan.parts.first().copy(recipient = first.copy(email = "")))),
            plan.copy(parts = listOf(plan.parts.last()))
        )
        invalid.forEach { assertTrue(runCatching { client.publish(owner, it) }.exceptionOrNull() is IllegalArgumentException) }
        assertTrue(organizer.calls.isEmpty())
    }

    @Test fun malformedOrDuplicateRowsRejectTheEntireInboxWithoutExposingItsContents() = runBlocking {
        val client = organizer.client()
        val request = id()
        fun row(key: String = id()) = JSONObject().put("id", key).put("index", 1)
            .put("paise", 3334L).put("receiver", receiver)
        val bad = listOf(
            row(request), row("invalid"), row().put("index", 0), row().put("index", MAX_PARTS + 1),
            row().put("paise", 0), row().put("paise", MAX_PAISE + 1), row().put("paise", 9.5),
            row().put("receiver", "$receiver&cu=USD"), row().put("receiver", JSONObject.NULL)
        )
        for (item in bad) {
            organizer.response = JSONArray().put(row(request)).put(item).toString()
            val error = runCatching { client.incoming(owner) }.exceptionOrNull()
            assertTrue(error is CloudError)
            assertFalse(error?.message.orEmpty().contains(receiver))
            assertFalse(error?.message.orEmpty().contains(request))
        }
    }
}
