package com.paisacid.app.feature.dashboard

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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
import kotlin.math.abs
import kotlin.random.Random

@Composable
fun Dashboard(
    data: Summary, entries: List<Entry>, today: LocalDate, onAdd: (Kind) -> Unit,
    onHistory: () -> Unit, onReport: () -> Unit, onBudget: () -> Unit, onEdit: (Entry) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val dark = colors.background == Cover
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())
        .padding(16.dp, 8.dp, 16.dp, 26.dp), verticalArrangement = Arrangement.spacedBy(15.dp)) {
        Balance(data, today)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(11.dp)) {
            Action(Kind.EXPENSE, onAdd, Modifier.weight(1.12f))
            Action(Kind.INCOME, onAdd, Modifier.weight(1f))
        }
        BudgetCard(data, onBudget)
        Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
            Metric(Modifier.weight(1f), "Spent today", Icons.Outlined.CalendarToday, colors.secondary,
                amount = data.todayExpenses)
            Spacer(Modifier.width(10.dp))
            Metric(Modifier.weight(1.08f), "Top category",
                data.topCategory?.let { categoryIcon(it) } ?: Icons.Outlined.Fingerprint, colors.primary,
                label = data.topCategory?.label ?: "No entries")
        }
        HorizontalDivider(color = colors.outlineVariant)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Spending trail", Modifier.weight(1f), style = type.titleLarge)
            TextButton(onClick = onReport, contentPadding = PaddingValues(5.dp)) {
                Text("Reports", style = type.titleSmall)
                Spacer(Modifier.width(5.dp))
                Icon(Icons.AutoMirrored.Outlined.ArrowForward, null, Modifier.size(17.dp))
            }
        }
        if (data.expenses > 0L) {
            SpendChart(data, daily = true)
        } else {
            Row(Modifier.fillMaxWidth().background(colors.surface, RoundedCornerShape(13.dp))
                .padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.TravelExplore, null, Modifier.size(33.dp), tint = colors.primary)
                Spacer(Modifier.width(14.dp))
                Text("No spending in ${data.month.caption()}. Your first expense starts the trail.",
                    style = type.bodyMedium, color = colors.onSurfaceVariant)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Latest entries", Modifier.weight(1f), style = type.titleLarge)
            TextButton(onClick = onHistory) { Text("History →", style = type.titleSmall) }
        }
        if (entries.isEmpty()) {
            Text("Add your first expense or income to start the investigation.", color = colors.onSurfaceVariant)
        }
        entries.take(3).forEach { entry ->
            Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { onEdit(entry) }
                .heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                val income = entry.kind == Kind.INCOME
                val tint = if (income) (if (dark) Mint else Color(0xFF006856)) else colors.secondary
                Box(Modifier.size(40.dp).background(tint.copy(.12f), CircleShape),
                    contentAlignment = Alignment.Center) {
                    Icon(categoryIcon(entry.category), null, Modifier.size(22.dp), tint = tint)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(entry.note.ifBlank { entry.category?.label ?: entry.source }, style = type.titleMedium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(entry.date.format(DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)),
                        style = type.bodySmall, color = colors.onSurfaceVariant)
                }
                Text((if (income) "+ " else "− ") + money(entry.amountPaise),
                    Modifier.padding(start = 8.dp), style = type.titleMedium, color = tint)
            }
        }
    }
}

@Composable
private fun Metric(
    modifier: Modifier, title: String, icon: ImageVector, tint: Color, amount: Long? = null, label: String? = null
) {
    val colors = MaterialTheme.colorScheme
    Row(modifier.heightIn(min = 50.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(36.dp).background(tint.copy(.12f), CircleShape),
            contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(19.dp), tint = tint)
        }
        Spacer(Modifier.width(9.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            if (amount != null) MoneyLine(amount, Modifier.fillMaxWidth(), style = MaterialTheme.typography.titleMedium)
            else Text(label.orEmpty(), style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
private fun Action(kind: Kind, onAdd: (Kind) -> Unit, modifier: Modifier) {
    val expense = kind == Kind.EXPENSE
    val colors = MaterialTheme.colorScheme
    val bg = if (expense) colors.primary else colors.surfaceVariant
    val fg = if (expense) colors.onPrimary else colors.onSurface
    Button(onClick = { onAdd(kind) }, modifier = modifier.heightIn(min = 52.dp),
        shape = RoundedCornerShape(14.dp), contentPadding = PaddingValues(8.dp),
        colors = ButtonDefaults.buttonColors(containerColor = bg, contentColor = fg)) {
        Icon(if (expense) Icons.Outlined.Add else Icons.Outlined.AccountBalanceWallet,
            null, Modifier.size(20.dp))
        Spacer(Modifier.width(7.dp))
        Text(if (expense) "Add expense" else "Add money", style = MaterialTheme.typography.titleSmall)
    }
}

@Composable
private fun BudgetCard(data: Summary, onBudget: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val limit = data.budget
    val remaining = data.remaining
    val warning = data.budgetStatus in listOf(BudgetStatus.NEAR, BudgetStatus.REACHED)
    val shape = RoundedCornerShape(17.dp)
    Column(Modifier.fillMaxWidth().clip(shape).background(colors.surface).border(1.dp, colors.outlineVariant, shape)
        .clickable(role = Role.Button, onClick = onBudget).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(11.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Savings, null, Modifier.size(20.dp), tint = colors.primary)
            Spacer(Modifier.width(8.dp))
            Text("Monthly budget", Modifier.weight(1f), style = type.titleMedium)
            Icon(Icons.Outlined.ChevronRight, "Open budget", Modifier.size(20.dp), tint = colors.onSurfaceVariant)
        }
        if (limit == null || remaining == null) {
            Text("Set a spending limit for alerts at 80% and 100%.", style = type.bodyMedium,
                color = colors.onSurfaceVariant)
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    MoneyLine(abs(remaining), Modifier.fillMaxWidth(), type.headlineMedium,
                        if (remaining <= 0) colors.secondary else colors.onSurface)
                    Text(if (remaining >= 0) "remaining" else "over budget", style = type.bodySmall, color = colors.onSurfaceVariant)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("Limit", style = type.bodySmall, color = colors.onSurfaceVariant)
                    Text(money(limit), style = type.titleMedium)
                }
            }
            Meter(data.expenses, limit)
            if (warning) Text("Bhai, khazana khatam ho raha hai 😭", color = colors.secondary, style = type.titleSmall)
        }
    }
}

@Composable
private fun Balance(s: Summary, today: LocalDate) {
    val type = MaterialTheme.typography
    val shape = RoundedCornerShape(21.dp)
    Column(Modifier.fillMaxWidth().clip(shape).background(Midnight).border(1.dp, Color(0xFF2D385A), shape)) {
        Box(Modifier.fillMaxWidth()) {
            Skyline(Modifier.matchParentSize())
            Column(Modifier.fillMaxWidth(.65f).padding(start = 18.dp, top = 19.dp, bottom = 20.dp)) {
                Text("All-time balance", color = Color(0xFFC0CBE8), style = type.bodyMedium)
                Spacer(Modifier.height(3.dp))
                MoneyLine(s.balance, Modifier.fillMaxWidth(), type.displayMedium, Frost, count = true)
                Spacer(Modifier.height(11.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Fingerprint, null, Modifier.size(18.dp), tint = Periwinkle)
                    Spacer(Modifier.width(5.dp))
                    Text(today.format(DateTimeFormatter.ofPattern("EEE, d MMM yyyy", Locale.ENGLISH)),
                        color = Periwinkle, style = type.labelMedium)
                }
            }
            Detective(Modifier.align(Alignment.BottomEnd).fillMaxWidth(.36f)
                .padding(end = 8.dp, top = 6.dp, bottom = 6.dp))
        }
        Column(Modifier.fillMaxWidth().background(Color(0xFF0D1220)).padding(17.dp, 12.dp, 17.dp, 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Kicker(s.month.caption(), color = Steel)
                Spacer(Modifier.width(10.dp))
                HorizontalDivider(color = Steel.copy(.2f))
            }
            Row(Modifier.padding(top = 8.dp)) {
                listOf("Income" to s.income, "Expenses" to s.expenses).forEachIndexed { i, (name, value) ->
                    if (i == 1) VerticalDivider(Modifier.height(43.dp).padding(horizontal = 13.dp), color = Steel.copy(.24f))
                    Column(Modifier.weight(1f)) {
                        val accent = if (i == 0) Mint else Coral
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(if (i == 0) Icons.Outlined.SouthWest else Icons.Outlined.NorthEast,
                                null, Modifier.size(16.dp), accent)
                            Text(" $name", color = Color(0xFFBBC5DD), style = type.bodySmall)
                        }
                        MoneyLine(value, Modifier.fillMaxWidth(), color = accent)
                    }
                }
            }
        }
    }
}

/** A two-plane night skyline. Keep the left margin quiet for the balance. */
@Composable
private fun Skyline(modifier: Modifier) {
    Box(modifier.drawWithCache {
        val w = size.width
        val h = size.height
        val buildings = Path()
        val windows = Path()
        val stars = Path()
        val random = Random(61)
        repeat(28) {
            val x = (.46f + random.nextFloat() * .54f) * w
            val y = random.nextFloat() * h * .6f
            val radius = if (it % 7 == 0) 2.dp.toPx() else .75.dp.toPx()
            stars.moveTo(x - radius, y)
            stars.lineTo(x + radius, y)
            stars.moveTo(x, y - radius)
            stars.lineTo(x, y + radius)
        }
        var x = w * .38f
        while (x < w) {
            val width = (8 + random.nextInt(14)).dp.toPx()
            val height = (h * (.08f + random.nextFloat() * .58f)) * ((x / w) - .25f) * 1.5f
            buildings.addRect(Rect(x, h - height, x + width, h))
            if (height > h * .22f) {
                val antenna = x + width * .72f
                buildings.addRect(Rect(antenna, h - height - 8.dp.toPx(), antenna + 1.dp.toPx(), h))
            }
            var y = h - height + 3.dp.toPx()
            while (y < h) {
                val win = 1.6.dp.toPx()
                if (random.nextBoolean()) windows.addRect(Rect(x + win, y, x + win * 2, y + win))
                if (random.nextBoolean()) windows.addRect(Rect(x + win * 3, y, x + win * 4, y + win))
                y += win * 3
            }
            x += width + 1.dp.toPx()
        }
        val sky = Brush.radialGradient(listOf(Color(0xFF304780), Color(0xFF141F3B), Color(0xFF0E1424)),
            center = Offset(w * .8f, h * .69f), radius = w * .6f)
        onDrawBehind {
            drawRect(sky)
            drawPath(stars, Frost.copy(.55f), style = androidx.compose.ui.graphics.drawscope.Stroke(.8.dp.toPx()))
            drawPath(buildings, Color(0xFF0D1220))
            drawPath(windows, Periwinkle.copy(.4f))
        }
    })
}
