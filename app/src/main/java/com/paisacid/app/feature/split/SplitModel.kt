package com.paisacid.app.feature.split

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.paisacid.app.core.network.CloudError
import com.paisacid.app.core.network.PaymentCloud
import com.paisacid.app.data.SplitRepository
import com.paisacid.app.domain.PartStatus
import com.paisacid.app.domain.PaymentRequest
import com.paisacid.app.domain.Recipient
import com.paisacid.app.domain.SplitPart
import com.paisacid.app.domain.SplitPlan
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

internal sealed interface SplitState {
    data object Loading : SplitState
    data object ReadFailed : SplitState
    data class Ready(val plan: SplitPlan?, val recipients: List<Recipient>) : SplitState
}

internal class SplitModel(
    private val repo: SplitRepository, private val owner: String, private val cloud: PaymentCloud? = null
) : ViewModel() {
    val onlineAccounts = cloud != null
    private val outstanding = MutableStateFlow<Map<String, PaymentRequest>>(emptyMap())
    val activeRequests = outstanding.asStateFlow()
    // Only a current server assignment can be paid. Keep unresolved handoffs visible across restarts.
    val requests = combine(repo.inbox(owner), outstanding) { saved, live ->
        saved.filter { it.status != PartStatus.OPEN || live[it.id] == it }
    }.catch { inboxError = "Couldn’t load saved requests." }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    var viewingInbox by mutableStateOf(false)
        private set
    var loadingInbox by mutableStateOf(false)
        private set
    var inboxError by mutableStateOf<String?>(null)
        private set
    var delivery by mutableStateOf<String?>(null)
        private set
    private val refresh = MutableStateFlow(0)
    @OptIn(ExperimentalCoroutinesApi::class)
    val state = refresh.flatMapLatest {
        combine<SplitPlan?, List<Recipient>, SplitState>(repo.observe(owner), repo.recipients(owner)) {
            plan, people -> SplitState.Ready(plan, people)
        }.catch { emit(SplitState.ReadFailed) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000, 0), SplitState.Loading)
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    fun retry() = refresh.update { it + 1 }
    fun create(total: Long, count: Int, collectTo: String) = write {
        require(collectTo.isEmpty() || onlineAccounts)
        delivery = null
        repo.create(owner, total, count, collectTo)
    }
    fun clear(plan: SplitPlan) = write {
        if (plan.collectTo.isNotEmpty() && plan.parts.any { it.recipient != null }) {
            checkNotNull(cloud).cancel(owner, plan.id)
        }
        repo.clear(owner, plan.id)
        delivery = null
    }
    fun saveRecipient(person: Recipient) = write {
        try {
            repo.saveRecipient(owner, person)
        } catch (invalid: IllegalArgumentException) {
            error = invalid.message ?: "Check the recipient details."
        }
    }
    fun deleteRecipient(person: Recipient) = write { repo.deleteRecipient(owner, person.id) }
    fun assign(plan: SplitPlan, indices: List<Int>, ids: List<String>) = write {
        if (plan.collectTo.isNotEmpty()) {
            val account = checkNotNull(cloud).email
            if (repo.recipients(owner).first().any { it.id in ids && it.email.equals(account, true) }) {
                error = "Choose a payer other than your own account."
                return@write
            }
        }
        repo.assign(owner, plan.id, indices, ids)
        if (plan.collectTo.isNotEmpty()) sendPlan(plan.id)
    }
    fun publish(plan: SplitPlan) = write { sendPlan(plan.id) }

    private suspend fun sendPlan(id: String) {
        val current = checkNotNull(repo.observe(owner).first()?.takeIf { it.id == id })
        delivery = "Saved on this phone. Retry if delivery isn’t confirmed."
        checkNotNull(cloud).publish(owner, current)
        delivery = "Requests saved. Each payer sees their share when they log in."
    }

    fun received(plan: SplitPlan, index: Int) = write {
        checkNotNull(cloud).received(owner, plan, index)
        repo.markReceived(owner, plan.id, index)
    }

    fun openInbox() { viewingInbox = true; dismissError(); refreshInbox() }
    fun closeInbox() { viewingInbox = false; dismissError() }

    private suspend fun fetch(): List<PaymentRequest> {
        val remote = checkNotNull(cloud).incoming(owner)
        val local = repo.inbox(owner).first().associateBy { it.id }
        remote.forEach { request ->
            if (request.id !in local) repo.accept(owner, request)
        }
        outstanding.value = remote.associateBy { it.id }
        return remote
    }

    fun refreshInbox() {
        if (cloud == null || loadingInbox || busy) return
        loadingInbox = true
        inboxError = null
        viewModelScope.launch {
            try {
                fetch()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                inboxError = "Couldn’t refresh your requests. Check your connection and retry."
            } finally {
                loadingInbox = false
            }
        }
    }

    fun payRequest(request: PaymentRequest, launch: (SplitPart) -> Handoff) = write {
        if (request.status != PartStatus.OPEN || request !in fetch()) {
            error = "This request is no longer available."
            return@write
        }
        val part = repo.prepareRequest(owner, request.id)
        if (part.paise != request.paise || part.receiver != request.receiver ||
            launch(part) != Handoff.OPENED) {
            repo.resolveRequest(owner, request.id, paid = false)
            error = "Couldn’t open a compatible UPI app. Review the request and choose Pay by QR."
        }
    }

    fun resolveRequest(request: PaymentRequest, paid: Boolean) = write {
        if (paid) {
            // Keep REVIEW locked if the server can't record the report. It is safe to repeat.
            checkNotNull(cloud).reported(owner, request.id)
            outstanding.update { it - request.id }
        }
        repo.resolveRequest(owner, request.id, paid)
    }
    fun dismissError() { error = null }
    fun messageUnavailable() { error = "Couldn’t open a messaging app. No message was sent." }
    fun resolve(plan: SplitPlan, index: Int, paid: Boolean) = write {
        repo.resolve(owner, plan.id, index, paid)
    }

    fun pay(plan: SplitPlan, index: Int, receiver: String, launch: (SplitPart) -> Handoff) = write {
        // Use the locked row's amount, never a value supplied by a text field or external callback.
        val part = repo.prepare(owner, plan.id, index, receiver)
        val handoff = launch(part)
        if (handoff != Handoff.OPENED) {
            repo.resolve(owner, plan.id, index, paid = false)
            error = if (handoff == Handoff.UNAVAILABLE)
                "Couldn’t open a compatible UPI app. Select the part again and choose Pay by QR."
            else "Payment app didn’t open. Select the part again when ready."
        }
    }

    private fun write(action: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = null
        viewModelScope.launch {
            try {
                action()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (e: CloudError) {
                error = if (e.code == "P0001") "Daily request limit reached. Try again later."
                    else "Couldn’t confirm this update online. Check your connection and account, then retry."
            } catch (e: IllegalArgumentException) {
                error = e.message?.takeUnless { it.contains("requirement failed", true) }
                    ?: "Check the selected people, account emails and UPI IDs."
            } catch (_: Exception) {
                error = "Couldn’t update this split. Check its status before trying again."
                retry()
            } finally {
                busy = false
            }
        }
    }
}

@Composable
internal fun SplitRoute(
    model: SplitModel,
    active: Boolean,
    notify: (Context, SplitPart) -> Boolean = ::openMessage,
    launch: (Context, SplitPart) -> Handoff = ::openUpi
) {
    val context = LocalContext.current
    val state by model.state.collectAsStateWithLifecycle()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scope = rememberCoroutineScope()
    val visible by rememberUpdatedState(active)
    val incoming by model.requests.collectAsStateWithLifecycle()
    fun handoff(part: SplitPart): Handoff =
        if (visible && scope.isActive && lifecycle.currentState == Lifecycle.State.RESUMED)
            launch(context, part)
        else Handoff.INTERRUPTED
    if (model.viewingInbox && model.onlineAccounts) {
        val activeRequests by model.activeRequests.collectAsStateWithLifecycle()
        Inbox(incoming, model.busy || model.loadingInbox, model.error ?: model.inboxError,
            activeRequests = activeRequests,
            onRefresh = { model.dismissError(); model.refreshInbox() },
            onPay = { model.payRequest(it, ::handoff) },
            onResolve = model::resolveRequest, onClose = model::closeInbox,
            onQr = { request -> model.payRequest(request) { Handoff.OPENED } })
        return
    }
    when (val current = state) {
        SplitState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        SplitState.ReadFailed -> Column {
            Text("Couldn’t load your saved split.")
            TextButton(onClick = model::retry) { Text("Retry") }
        }
        is SplitState.Ready -> SplitScreen(
            current.plan, model.busy, model.error, model::create,
            onPay = { plan, index, receiver ->
                model.pay(plan, index, receiver, ::handoff)
            },
            onResolve = model::resolve,
            onQr = { plan, index, receiver ->
                model.pay(plan, index, receiver) { Handoff.OPENED }
            },
            onClear = model::clear,
            recipients = current.recipients,
            onSaveRecipient = model::saveRecipient,
            onDeleteRecipient = model::deleteRecipient,
            onAssign = model::assign,
            onDismissError = model::dismissError,
            cloud = model.onlineAccounts,
            inboxCount = incoming.count { it.status != PartStatus.PAID },
            onInbox = model::openInbox, onPublish = model::publish,
            onReceived = model::received, delivery = model.delivery,
            onNotify = { part ->
                model.dismissError()
                if (visible && lifecycle.currentState == Lifecycle.State.RESUMED && !notify(context, part)) {
                    model.messageUnavailable()
                }
            }
        )
    }
}
