package com.paisacid.app

import android.content.ContentResolver
import android.net.Uri
import androidx.compose.runtime.*
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.paisacid.app.core.model.Entry
import com.paisacid.app.core.model.Kind
import com.paisacid.app.core.model.Ledger
import com.paisacid.app.data.writeCsv
import com.paisacid.app.domain.*
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import java.time.LocalDate
import java.time.YearMonth

data class Book(
    val ledger: Ledger, val today: LocalDate, val current: Summary, val report: Summary
)

sealed interface Feedback {
    data class Receipt(val kind: Kind, val warning: String?) : Feedback
    data class Note(val text: String, val undo: Entry? = null) : Feedback
    data object Celebrate : Feedback
}

enum class Page { HOME, HISTORY, SPLIT, REPORTS, BUDGET, SETTINGS }

class LedgerModel(
    private val services: Services,
    val owner: String,
    private val savedState: SavedStateHandle
) : ViewModel() {
    private val repo = services.repo
    private val today = MutableStateFlow(LocalDate.now())
    private val month = MutableStateFlow<YearMonth?>(null)
    private val changes = Channel<Feedback>(Channel.BUFFERED)
    val feedback = changes.receiveAsFlow()
    val sync = services.status(owner)
    // Android may reclaim the activity's process while the user is in their UPI app.
    var page by mutableStateOf(Page.entries.firstOrNull { it.name == savedState.get<String>("page") } ?: Page.HOME)
        private set
    var editor by mutableStateOf<Kind?>(null)
        private set
    var editing by mutableStateOf<Entry?>(null)
        private set
    var busy by mutableStateOf(false)
        private set
    var loadFailed by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    private val retry = MutableStateFlow(0)

    @OptIn(ExperimentalCoroutinesApi::class)
    val book = retry.flatMapLatest {
        combine(repo.observe(owner), today, month) { ledger, date, selection ->
            val current = summarize(ledger, YearMonth.from(date), date)
            val report = selection?.takeIf { it != current.month }?.let { summarize(ledger, it, date) } ?: current
            Book(ledger, date, current, report)
        }.flowOn(Dispatchers.Default).catch { loadFailed = true }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000, 0), null)

    fun reload() { loadFailed = false; retry.update { it + 1 } }
    fun updateDate() { today.value = LocalDate.now() }
    fun select(period: YearMonth) { month.value = period.takeUnless { it == YearMonth.from(today.value) } }
    fun syncNow() = services.syncNow(owner)

    fun navigate(destination: Page) {
        page = destination
        savedState["page"] = destination.name
        dismissEditor()
    }

    fun edit(kind: Kind, original: Entry? = null) {
        error = null
        editing = original
        editor = kind
    }

    fun dismissEditor() {
        editor = null
        editing = null
        error = null
    }

    fun close() {
        navigate(Page.HOME)
        month.value = null
        while (changes.tryReceive().isSuccess) { /* discard events from the closed session */ }
    }

    private fun mutate(action: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = null
        viewModelScope.launch {
            try {
                action()
                syncNow()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val text = if (e is ConcurrentModificationException)
                    "This record changed. Reopen it and try again."
                else "Couldn’t save locally. Check available storage and try again."
                if (editor != null) error = text else changes.send(Feedback.Note(text))
            } finally {
                busy = false
            }
        }
    }

    fun save(entry: Entry) {
        val original = editing
        val before = book.value?.current
        mutate {
            repo.save(owner, entry, original)
            dismissEditor()
            val after = if (before?.budget != null && YearMonth.from(entry.date) == before.month) {
                val prior = original?.takeIf { YearMonth.from(it.date) == before.month }?.amountPaise ?: 0L
                budgetStatus(before.expenses - prior + entry.amountPaise, before.budget)
            } else null
            val warning = when {
                entry.kind == Kind.INCOME || before?.budgetStatus == after -> null
                after == BudgetStatus.REACHED -> "Budget reached! Bhai, khazana khatam ho raha hai 😭"
                after == BudgetStatus.NEAR -> "80% spent! Bhai, khazana khatam ho raha hai 😭"
                else -> null
            }
            if (original == null) changes.send(Feedback.Receipt(entry.kind, warning))
            else changes.send(Feedback.Note(warning ?: "Changes saved"))
        }
    }

    fun delete(entry: Entry) = mutate {
        repo.delete(owner, entry.id, entry)
        changes.send(Feedback.Note("Entry deleted", entry))
    }

    fun undo(entry: Entry) = mutate {
        repo.restore(owner, entry)
        changes.send(Feedback.Note("Entry restored"))
    }

    fun budget(period: YearMonth, limit: Long?) = mutate {
        repo.setBudget(owner, period, limit)
        val spent = book.value?.current?.expenses ?: 0
        if (limit != null && spent < limit) changes.send(Feedback.Celebrate)
        else changes.send(Feedback.Note(if (limit == null) "Budget removed" else "Budget saved"))
    }

    fun resolve(key: String, mine: Boolean) = mutate {
        repo.resolve(owner, key, mine)
        changes.send(Feedback.Note("Conflict resolved"))
    }

    fun export(resolver: ContentResolver, uri: Uri) {
        val entries = book.value?.ledger?.entries ?: return
        viewModelScope.launch {
            val result = try {
                withContext(Dispatchers.IO) {
                    requireNotNull(resolver.openOutputStream(uri, "wt")).use { writeCsv(it, entries) }
                }
                "CSV exported"
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                "Couldn’t write CSV. Choose another folder."
            }
            changes.send(Feedback.Note(result))
        }
    }
}
