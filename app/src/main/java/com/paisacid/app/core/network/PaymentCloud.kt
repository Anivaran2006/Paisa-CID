package com.paisacid.app.core.network

import com.paisacid.app.domain.*
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** Only the active, verified account can claim a payer's inbox. No caller-supplied user filter. */
internal interface PaymentCloud {
    val email: String?
    suspend fun publish(owner: String, plan: SplitPlan)
    suspend fun incoming(owner: String): List<PaymentRequest>
    suspend fun reported(owner: String, id: String)
    suspend fun received(owner: String, plan: SplitPlan, index: Int)
    suspend fun cancel(owner: String, planId: String)
}

internal class SupabasePayments(private val auth: AuthClient) : PaymentCloud {
    override val email get() = auth.session.value?.email

    // A retry reuses the exact same primary key, including after a process restart.
    private fun partId(plan: SplitPlan, index: Int) =
        UUID.nameUUIDFromBytes("${plan.id}:$index".toByteArray()).toString()

    override suspend fun publish(owner: String, plan: SplitPlan) {
        require(validUpiId(plan.collectTo))
        val parts = JSONArray()
        for (part in plan.parts) {
            val recipient = part.recipient ?: continue
            if (part.status != PartStatus.OPEN) continue
            require(validRecipientEmail(recipient.email) && !recipient.email.equals(email, true))
            parts.put(JSONObject().put("id", partId(plan, part.index))
                .put("index", part.index).put("paise", part.paise).put("email", recipient.email))
        }
        require(parts.length() > 0)
        auth.ledgerRequest(owner, "rpc/paisa_request_split", JSONObject()
            .put("p_plan", plan.id).put("p_receiver", plan.collectTo).put("p_parts", parts))
    }

    override suspend fun incoming(owner: String): List<PaymentRequest> {
        val result = auth.ledgerRequest(owner, "rpc/paisa_my_requests", JSONObject())
        return try {
            val rows = JSONArray(result)
            val ids = mutableSetOf<String>()
            List(rows.length()) { i ->
                val row = rows.getJSONObject(i)
                val request = PaymentRequest(
                    row.getString("id"), row.get("index").toString().toInt(),
                    row.get("paise").toString().toLong(), row.getString("receiver")
                )
                require(isUuid(request.id) && ids.add(request.id))
                require(request.index in 1..MAX_PARTS && request.paise in 1..MAX_PAISE)
                require(validUpiId(request.receiver))
                request
            }
        } catch (_: Exception) {
            throw CloudError("Couldn’t verify incoming requests. Refresh before paying.")
        }
    }

    override suspend fun reported(owner: String, id: String) {
        auth.ledgerRequest(owner, "rpc/paisa_report_paid", JSONObject().put("p_id", id))
    }

    override suspend fun received(owner: String, plan: SplitPlan, index: Int) {
        auth.ledgerRequest(owner, "rpc/paisa_finish_request", JSONObject().put("p_id", partId(plan, index)))
    }

    override suspend fun cancel(owner: String, planId: String) {
        auth.ledgerRequest(owner, "rpc/paisa_cancel_split", JSONObject().put("p_plan", planId))
    }
}
