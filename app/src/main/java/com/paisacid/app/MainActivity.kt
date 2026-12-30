package com.paisacid.app

import android.animation.ValueAnimator
import android.content.Intent
import android.net.*
import android.os.Bundle
import android.view.SoundEffectConstants
import androidx.activity.ComponentActivity
import androidx.activity.compose.*
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.*
import androidx.lifecycle.viewmodel.compose.viewModel
import com.paisacid.app.core.design.*
import com.paisacid.app.core.model.*
import com.paisacid.app.data.LedgerRepository
import com.paisacid.app.feature.analytics.Reports
import com.paisacid.app.feature.auth.AuthScreen
import com.paisacid.app.feature.budget.BudgetScreen
import com.paisacid.app.feature.dashboard.Dashboard
import com.paisacid.app.feature.settings.SettingsScreen
import com.paisacid.app.feature.transactions.*
import kotlinx.coroutines.*

class MainActivity : ComponentActivity() {
    private var link by mutableStateOf<Uri?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        receive(intent)
        val app = application as CasebookApp
        setContent {
            val graph by produceState<Services?>(null) { value = app.graph.await() }
            val services = graph ?: return@setContent
            val session = viewModel { SessionModel(services) }
            var splash by rememberSaveable { mutableStateOf(true) }
            var systemMotion by remember { mutableStateOf(ValueAnimator.areAnimatorsEnabled()) }
            LifecycleResumeEffect(Unit) {
                systemMotion = ValueAnimator.areAnimatorsEnabled()
                onPauseOrDispose {}
            }
            LaunchedEffect(link) {
                link?.let { session.link(it) }
                link = null
            }
            SideEffect {
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = !session.dark
                    isAppearanceLightNavigationBars = !session.dark
                }
            }
            CasebookTheme(session.dark) {
                val colors = MaterialTheme.colorScheme
                CompositionLocalProvider(
                    LocalMotion provides (session.motion && systemMotion),
                    LocalContentColor provides colors.onBackground
                ) {
                    Box(Modifier.fillMaxSize().background(colors.background).bookTexture(session.dark).grain()
                        .windowInsetsPadding(WindowInsets.safeDrawing).imePadding(),
                        contentAlignment = Alignment.TopCenter) {
                        val owner = session.owner
                        when {
                            splash -> Splash { splash = false }
                            owner == null -> AuthScreen(
                                session.mode, session.busy, session.error, session.message, session.configured,
                                session::switch, session::submit, session::local, session::signOut
                            )
                            else -> key(owner) {
                                val ledger = viewModel(key = "book-$owner") { LedgerModel(services, owner) }
                                Casebook(session, ledger)
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        receive(intent)
    }

    private fun receive(intent: Intent) {
        if (intent.action == Intent.ACTION_VIEW) link = intent.data
        intent.data = null
    }
}

@Composable
private fun Casebook(session: SessionModel, model: LedgerModel) {
    val book by model.book.collectAsStateWithLifecycle()
    val state by model.sync.collectAsStateWithLifecycle(SyncState.WAITING)
    val context = LocalContext.current
    val local = model.owner == LedgerRepository.LOCAL
    val online = if (local) true else isOnline()
    val host = remember { SnackbarHostState() }
    var reaction by remember { mutableStateOf<Feedback?>(null) }
    val haptic = LocalHapticFeedback.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val motion = LocalMotion.current
    val holder = rememberSaveableStateHolder()
    val editor = model.editor
    val page = model.page

    DisposableEffect(model) { onDispose { if (!(context as? ComponentActivity).isChanging()) model.close() } }
    LifecycleResumeEffect(model) {
        model.updateDate()
        val tick = scope.launch {
            while (isActive) { delay(30_000); model.updateDate() }
        }
        onPauseOrDispose { tick.cancel() }
    }
    LaunchedEffect(model) {
        model.feedback.collect { event ->
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            if (session.sound) view.playSoundEffect(SoundEffectConstants.CLICK)
            if (event !is Feedback.Note) {
                reaction = event
                delay(890)
                reaction = null
            }
            val note = event as? Feedback.Note
            val notice = note?.text ?: (event as? Feedback.Receipt)?.warning
            if (notice != null) {
                host.currentSnackbarData?.dismiss()
                launch {
                    val result = host.showSnackbar(notice, if (note?.undo != null) "Undo" else null,
                        duration = SnackbarDuration.Short)
                    if (result == SnackbarResult.ActionPerformed) note?.undo?.let(model::undo)
                }
            }
        }
    }
    BackHandler(editor == null && page != Page.HOME) { model.navigate(Page.HOME) }
    val snapshot = book
    when {
        model.loadFailed -> Column(Modifier.padding(24.dp)) {
            Text("Couldn’t read the casebook. Your records haven’t been cleared.")
            TextButton(onClick = model::reload) { Text("Retry") }
            TextButton(onClick = session::signOut) { Text("Close casebook") }
        }
        snapshot == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        else -> {
            val status = syncText(snapshot.ledger, state, local, online)
            Box(Modifier.widthIn(max = 670.dp).fillMaxSize()) {
                if (editor != null) {
                    EntryScreen(editor == Kind.INCOME, model.editing, model.busy, model.error,
                        model::dismissEditor, model::save)
                } else {
                    Column(Modifier.fillMaxSize()) {
                        Header(status, page, local, snapshot.ledger.conflicts > 0) {
                            model.navigate(if (page == Page.SETTINGS) Page.HOME else Page.SETTINGS)
                        }
                        AnimatedContent(
                            targetState = page, modifier = Modifier.weight(1f),
                            transitionSpec = {
                                if (motion) (fadeIn(tween(175)) + slideInVertically(tween(185)) { it / 25 }) togetherWith
                                    fadeOut(tween(95))
                                else EnterTransition.None togetherWith ExitTransition.None
                            }, label = "Casebook page"
                        ) { current ->
                            holder.SaveableStateProvider(current.name) {
                                val ledger = snapshot.ledger
                                when (current) {
                                    Page.HOME -> Dashboard(snapshot.current, ledger.entries, snapshot.today,
                                        { model.edit(it) }, { model.navigate(Page.HISTORY) },
                                        { model.navigate(Page.REPORTS) }, { model.navigate(Page.BUDGET) },
                                        { model.edit(it.kind, it) })
                                    Page.HISTORY -> HistoryScreen(ledger.entries,
                                        { model.edit(it.kind, it) }, model::delete, { model.edit(Kind.EXPENSE) })
                                    Page.REPORTS -> Reports(snapshot.report, snapshot.current.month, model::select)
                                    Page.BUDGET -> BudgetScreen(snapshot.current, model.busy) {
                                        model.budget(snapshot.current.month, it)
                                    }
                                    Page.SETTINGS -> SettingsScreen(session, ledger, status, model::syncNow, model::resolve) {
                                        model.export(context.contentResolver, it)
                                    }
                                }
                            }
                        }
                        Tabs(page, model::navigate)
                    }
                }
                SnackbarHost(host, Modifier.align(Alignment.BottomCenter).padding(bottom = 65.dp))
                reaction?.let { Reaction(it) }
            }
        }
    }
}

private fun ComponentActivity?.isChanging() = this?.isChangingConfigurations == true

@Composable
private fun Header(status: String, page: Page, local: Boolean, conflict: Boolean, onSettings: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val dark = colors.background == Cover
    val accent = if (dark) Gold else Wax
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (LocalConfiguration.current.screenWidthDp / LocalDensity.current.fontScale > 350) {
            CoinSeal(Modifier.size(34.dp).rotate(-12f))
            Spacer(Modifier.width(7.dp))
        }
        Wordmark()
        Spacer(Modifier.width(7.dp))
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.End) {
            val tint = if (conflict) colors.secondary else colors.onSurfaceVariant
            Icon(when {
                conflict -> Icons.Outlined.Warning
                local -> Icons.Outlined.PhoneAndroid
                else -> Icons.Outlined.CloudQueue
            }, null, Modifier.size(15.dp), tint)
            Spacer(Modifier.width(4.dp))
            Text(status, style = MaterialTheme.typography.bodySmall, color = tint,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        IconButton(onClick = onSettings) {
            Icon(if (page == Page.SETTINGS) Icons.Outlined.Close else Icons.Outlined.Settings,
                if (page == Page.SETTINGS) "Close settings" else "Settings", tint = accent)
        }
    }
}

@Composable
private fun Tabs(page: Page, onChange: (Page) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val items = listOf(
        Triple(Page.HOME, "Home", Icons.Outlined.Home),
        Triple(Page.HISTORY, "History", Icons.AutoMirrored.Outlined.ReceiptLong),
        Triple(Page.REPORTS, "Reports", Icons.Outlined.QueryStats),
        Triple(Page.BUDGET, "Budget", Icons.Outlined.Savings)
    )
    val dark = colors.background == Cover
    HorizontalDivider(color = if (dark) Brass.copy(.65f) else colors.outline)
    Row(Modifier.fillMaxWidth().background(if (dark) Color(0xFF142620) else colors.surface)
        .padding(horizontal = 6.dp)) {
        items.forEach { (destination, title, image) ->
            val selected = page == destination
            val ink = if (selected) (if (dark) Gold else Wax) else colors.onSurfaceVariant
            Column(Modifier.weight(1f).selectable(selected, role = Role.Tab) { onChange(destination) }
                .heightIn(min = 66.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Spacer(Modifier.height(7.dp))
                Box(Modifier.rotate(if (selected) -4f else 0f).width(46.dp).height(30.dp)
                    .background(if (selected) ink else Color.Transparent), contentAlignment = Alignment.Center) {
                    Icon(image, null, Modifier.size(22.dp), if (selected) colors.background else ink)
                }
                Text(title, Modifier.padding(top = 5.dp, bottom = 7.dp), style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal, color = ink)
            }
        }
    }
}

@Composable
private fun isOnline(): Boolean {
    val context = LocalContext.current
    val online by produceState(initialValue = false) {
        val manager = context.getSystemService(ConnectivityManager::class.java)
        val listener = object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                value = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            }
            override fun onLost(network: Network) { value = false }
        }
        manager.registerDefaultNetworkCallback(listener)
        awaitDispose { manager.unregisterNetworkCallback(listener) }
    }
    return online
}

internal fun syncText(ledger: Ledger, state: SyncState, local: Boolean, online: Boolean): String {
    val pending = if (ledger.pending > 0) " · ${ledger.pending} pending" else ""
    return when {
        local -> "Local only"
        ledger.conflicts > 0 -> "${ledger.conflicts} to review"
        !online -> "Offline$pending"
        state == SyncState.ACTIVE -> "Syncing…"
        state == SyncState.RETRYING -> "Retrying$pending"
        state == SyncState.FAILED -> "Sync failed$pending"
        ledger.pending > 0 -> "${ledger.pending} pending"
        state == SyncState.SYNCED -> "Synced"
        else -> "Sync queued"
    }
}
