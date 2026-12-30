package com.paisacid.app.feature.dashboard

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.draw.clipToBounds
import kotlin.math.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.*
import com.paisacid.app.core.design.*
import com.paisacid.app.core.model.Entry
import com.paisacid.app.core.model.Kind
import com.paisacid.app.domain.*
import com.paisacid.app.feature.analytics.SpendChart
import com.paisacid.app.feature.transactions.categoryIcon
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun Dashboard(
    data: Summary, entries: List<Entry>, today: LocalDate, onAdd: (Kind) -> Unit,
    onHistory: () -> Unit, onReport: () -> Unit, onBudget: () -> Unit, onEdit: (Entry) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val dark = colors.background == Cover
    val accent = if (dark) Gold else Wax
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp, 6.dp, 16.dp, 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Kicker("Field diary", color = accent)
            HorizontalDivider(Modifier.padding(horizontal = 10.dp).weight(1f), color = colors.outlineVariant)
            Kicker(today.format(DateTimeFormatter.ofPattern("EEE, d MMM yyyy", Locale.ENGLISH)), color = colors.onSurfaceVariant)
        }
        Balance(data)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Action(Kind.EXPENSE, onAdd, Modifier.weight(1.12f))
            Action(Kind.INCOME, onAdd, Modifier.weight(1f))
        }
        BudgetSlip(data, onBudget)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            SummaryClue(Modifier.weight(1f), "Spent today", Icons.Outlined.LocalAtm, amount = data.todayExpenses)
            VerticalDivider(Modifier.height(44.dp).padding(horizontal = 10.dp), color = colors.outlineVariant)
            SummaryClue(Modifier.weight(1.15f), "Top category",
                data.topCategory?.let { categoryIcon(it) } ?: Icons.Outlined.Fingerprint,
                label = data.topCategory?.label ?: "No leads yet")
        }
        Perforation()
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Spending trail", Modifier.weight(1f), style = type.headlineSmall)
            TextButton(onClick = onReport) { Text("Reports →", color = accent) }
        }
        if (data.expenses > 0L) {
            Paper(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp)) { SpendChart(data, daily = true) }
            }
        } else {
            Row(Modifier.fillMaxWidth().background(colors.surface).border(1.dp, colors.outlineVariant)
                .padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.TravelExplore, null, Modifier.size(38.dp), tint = accent)
                Spacer(Modifier.width(14.dp))
                Text("No spending in ${data.month.caption()}. Your first expense starts the trail.",
                    style = type.bodyMedium, color = colors.onSurfaceVariant)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Latest entries", Modifier.weight(1f), style = type.headlineSmall)
            TextButton(onClick = onHistory) { Text("History →", color = accent) }
        }
        if (entries.isEmpty()) {
            Text("No entries yet. Add your first expense or income to start the investigation.",
                color = colors.onSurfaceVariant)
        }
        entries.take(3).forEach { entry ->
            Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { onEdit(entry) }
                .heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                val income = entry.kind == Kind.INCOME
                val tint = if (income) colors.primary else colors.secondary
                Box(Modifier.size(40.dp).background(tint.copy(.12f)).border(.8.dp, tint.copy(.55f)),
                    contentAlignment = Alignment.Center) {
                    Icon(categoryIcon(entry.category), null, Modifier.size(22.dp), tint = tint)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(entry.note.ifBlank { entry.category?.label ?: entry.source }, style = type.titleMedium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(entry.date.format(DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)), style = type.bodySmall)
                }
                Text((if (income) "+ " else "− ") + money(entry.amountPaise),
                    Modifier.padding(start = 8.dp), style = type.titleMedium, color = tint)
            }
        }
    }
}

@Composable
private fun SummaryClue(
    modifier: Modifier, title: String, icon: androidx.compose.ui.graphics.vector.ImageVector,
    amount: Long? = null, label: String? = null
) {
    val colors = MaterialTheme.colorScheme
    val accent = if (amount != null) colors.secondary else if (colors.background == Cover) Gold else Olive
    Row(modifier.heightIn(min = 54.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(34.dp).rotate(-5f).background(accent.copy(.1f)).border(1.dp, accent.copy(.75f)),
            contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(22.dp), tint = accent)
        }
        Spacer(Modifier.width(9.dp))
        Column(Modifier.weight(1f)) {
            Kicker(title, color = colors.onSurfaceVariant)
            if (amount != null) MoneyLine(amount, Modifier.fillMaxWidth(), color = accent)
            else Text(label.orEmpty(), style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
private fun Action(kind: Kind, onAdd: (Kind) -> Unit, modifier: Modifier) {
    val expense = kind == Kind.EXPENSE
    val dark = MaterialTheme.colorScheme.background == Cover
    val bg = if (expense) Gold else if (dark) Color(0xFF29473A) else Olive
    val fg = if (expense) Ink else Cream
    val edge = if (expense || !dark) Ink else Color(0xFFA9C1A4)
    Box(modifier.padding(bottom = 3.dp)) {
        Box(Modifier.matchParentSize().offset(y = 3.dp).background(if (expense) Color(0xFFA46417) else Color.Black))
        Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).background(bg).border(1.dp, edge)
            .clickable(role = Role.Button) { onAdd(kind) }.padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            Icon(if (expense) Icons.Outlined.AddCircleOutline else Icons.Outlined.AccountBalanceWallet,
                null, Modifier.size(21.dp), tint = fg)
            Spacer(Modifier.width(7.dp))
            Text(if (expense) "Add expense" else "Add money", color = fg, style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun BudgetSlip(data: Summary, onBudget: () -> Unit) {
    val type = MaterialTheme.typography
    val limit = data.budget
    val remaining = data.remaining
    val warning = data.budgetStatus in listOf(BudgetStatus.NEAR, BudgetStatus.REACHED)
    // A single loose ivory receipt over a burgundy carbon copy.
    Box(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Box(Modifier.matchParentSize().rotate(1.6f).background(Wax).crosshatch())
        CasebookTheme(dark = false) {
            Paper(Modifier.fillMaxWidth(), receipt = true) {
                Column(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onBudget)
                    .padding(15.dp, 13.dp, 15.dp, 15.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Kicker("Monthly budget", Modifier.weight(1f), Wax)
                        Icon(Icons.AutoMirrored.Outlined.ArrowForward, "Open budget", Modifier.size(20.dp), tint = Ink)
                    }
                    if (limit == null || remaining == null) {
                        Text("Set a spending limit", style = type.headlineSmall, color = Ink)
                        Perforation()
                        Text("Get a heads-up at 80% and 100%.", style = type.bodyMedium, color = Olive)
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                MoneyLine(abs(remaining), Modifier.fillMaxWidth(), type.headlineMedium,
                                    if (remaining <= 0) Wax else Ink)
                                Text(if (remaining >= 0) "remaining" else "over budget", style = type.bodySmall, color = Olive)
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Kicker("Limit", color = Olive)
                                Text(money(limit), color = Ink, style = type.titleMedium)
                            }
                        }
                        Meter(data.expenses, limit)
                        if (warning) Text("Bhai, khazana khatam ho raha hai 😭", color = Wax, style = type.titleSmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun Balance(s: Summary) {
    val type = MaterialTheme.typography
    val dark = MaterialTheme.colorScheme.background == Cover
    Box(Modifier.fillMaxWidth().padding(top = 5.dp, bottom = 3.dp, end = 3.dp)) {
        Box(Modifier.matchParentSize().offset(3.dp, 4.dp).background(if (dark) Color(0xFF050F0D) else Ink))
        Column(Modifier.fillMaxWidth().background(Color(0xFF304C37)).tooling().grain()) {
            Box(Modifier.fillMaxWidth()) {
                Banknote(Modifier.matchParentSize())
                Column(Modifier.fillMaxWidth(.64f).padding(start = 17.dp, top = 21.dp, bottom = 24.dp)) {
                    Kicker("All-time balance", color = Cream)
                    Spacer(Modifier.height(5.dp))
                    MoneyLine(s.balance, Modifier.fillMaxWidth(), type.displayMedium, Gold, count = true)
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Fingerprint, null, Modifier.size(23.dp), tint = Brass)
                        Spacer(Modifier.width(6.dp))
                        Kicker("Casebook  •  INR", color = Cream.copy(.88f))
                    }
                }
                Box(Modifier.align(Alignment.CenterEnd).fillMaxWidth(.35f).padding(end = 15.dp, top = 7.dp, bottom = 6.dp)) {
                    Column(Modifier.rotate(6f).background(Cream).border(1.dp, Ink).padding(5.dp)) {
                        Box(Modifier.fillMaxWidth().background(Color(0xFFD8B87F)).crosshatch().border(.8.dp, Ink)) {
                            Detective(Modifier.fillMaxWidth())
                        }
                        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.Center) {
                            repeat(3) {
                                Icon(Icons.Outlined.Star, null, Modifier.size(10.dp), tint = Wax)
                            }
                        }
                    }
                    PaperClip(Modifier.align(Alignment.TopCenter).offset(y = (-12).dp).rotate(-10f).width(15.dp))
                }
            }
            Column(Modifier.fillMaxWidth().padding(6.dp, 0.dp, 6.dp, 6.dp)
                .background(Color(0xFF1E3329)).padding(12.dp, 8.dp, 12.dp, 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Kicker(s.month.caption(), color = Brass)
                    Spacer(Modifier.width(10.dp))
                    HorizontalDivider(color = Brass.copy(.4f))
                }
                Row(Modifier.padding(top = 6.dp)) {
                    listOf("Income" to s.income, "Expenses" to s.expenses).forEachIndexed { i, (name, value) ->
                        if (i == 1) VerticalDivider(Modifier.height(43.dp).padding(horizontal = 10.dp), color = Cream.copy(.28f))
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                val accent = if (i == 0) Color(0xFFB7DC8B) else Color(0xFFFFAB8E)
                                Icon(if (i == 0) Icons.Outlined.SouthWest else Icons.Outlined.NorthEast,
                                    null, Modifier.size(16.dp), accent)
                                Text(" $name", color = Cream, style = type.bodyMedium)
                            }
                            MoneyLine(value, Modifier.fillMaxWidth(), color = Cream)
                        }
                    }
                }
            }
        }
    }
}

/** Fine engraved rosettes on the ledger cover, drawn once per size. */
@Composable
private fun Banknote(modifier: Modifier) {
    Box(modifier.clipToBounds().drawWithCache {
        val width = size.width
        val height = size.height
        val rosette = Path()
        repeat(17) { ring ->
            for (i in 0..360) {
                val a = Math.toRadians(i.toDouble())
                val r = height * (.32 + ring * .024 + .055 * cos(18 * a + ring * .12))
                val x = (width * .81 + r * cos(a)).toFloat()
                val y = (height * .54 + r * sin(a)).toFloat()
                if (i == 0) rosette.moveTo(x, y) else rosette.lineTo(x, y)
            }
        }
        val etch = Path()
        repeat(12) { line ->
            val y = height * (.93f + .018f * line)
            etch.moveTo(0f, y)
            etch.cubicTo(width * .3f, y - height * .35f, width * .4f, y + height * .25f, width * .68f, y - height * .29f)
        }
        onDrawBehind {
            drawPath(rosette, Gold.copy(.25f), style = Stroke(.55.dp.toPx()))
            drawPath(etch, Cream.copy(.16f), style = Stroke(.5.dp.toPx()))
        }
    })
}
