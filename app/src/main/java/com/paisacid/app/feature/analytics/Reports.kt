package com.paisacid.app.feature.analytics

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import com.paisacid.app.core.design.*
import com.paisacid.app.core.model.Category
import com.paisacid.app.domain.*
import com.paisacid.app.feature.transactions.categoryIcon
import com.paisacid.app.feature.transactions.categoryWash
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

private val abbr = DateTimeFormatter.ofPattern("MMM", Locale.ENGLISH)

// Fixed category colours make adjacent months comparable even as ranks change.
private val Category.swatch: Color get() = categoryWash(this)

private fun share(paise: Long, total: Long): String {
    val percent = BigDecimal.valueOf(paise).movePointRight(2)
        .divide(BigDecimal.valueOf(total), 1, RoundingMode.HALF_UP)
    return when {
        percent.signum() == 0 -> "<0.1%"
        paise < total && percent >= BigDecimal.valueOf(100) -> ">99.9%"
        else -> "${percent.stripTrailingZeros().toPlainString()}%"
    }
}

@Composable
fun Reports(summary: Summary, currentMonth: YearMonth, onMonth: (YearMonth) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val month = summary.month
    val totals = summary.categoryTotals
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())
        .padding(18.dp, 10.dp, 18.dp, 28.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        CaseTitle("Investigation reports", "Follow the money")
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(colors.surface)) {
            Row(Modifier.fillMaxWidth().background(colors.surfaceVariant).padding(horizontal = 3.dp),
                verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { onMonth(month.minusMonths(1)) }, enabled = month > YearMonth.of(1900, 1)) {
                    Icon(Icons.Outlined.ChevronLeft, "Previous month")
                }
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Text(month.caption(), style = type.titleMedium)
                }
                IconButton(onClick = { onMonth(month.plusMonths(1)) }, enabled = month < currentMonth) {
                    Icon(Icons.Outlined.ChevronRight, "Next month")
                }
            }
            if (month != currentMonth) {
                TextButton(onClick = { onMonth(currentMonth) }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                    Text("Back to this month")
                }
            }
            Row(Modifier.fillMaxWidth().background(Midnight).padding(18.dp, 24.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Kicker(if (month == currentMonth) "Expenses so far" else "Total expenses", color = Periwinkle)
                    MoneyLine(summary.expenses, Modifier.fillMaxWidth(), type.displaySmall, Frost, count = true)
                    Spacer(Modifier.height(8.dp))
                    Text("${month.minusMonths(1).caption()} total", color = Steel, style = type.bodySmall)
                    MoneyLine(summary.previousExpenses, Modifier.fillMaxWidth(), type.titleMedium, Frost)
                }
                if (totals.isEmpty()) Detective(Modifier.fillMaxWidth(.38f))
                else CategoryRing(summary, Modifier.fillMaxWidth(.38f))
            }
            HorizontalDivider(Modifier.padding(horizontal = 18.dp), color = colors.outlineVariant.copy(alpha = .6f))
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Text("Category breakdown", style = type.titleLarge, modifier = Modifier.semantics { heading() })
                if (totals.isEmpty()) {
                    Text("No expenses recorded for ${month.caption()}.",
                        style = type.bodyLarge, color = colors.onSurfaceVariant)
                    Text("Add an expense or check an earlier month for clues.",
                        color = colors.onSurfaceVariant, style = type.bodyMedium)
                } else {
                    val highest = totals.values.first()
                    totals.forEach { (category, paise) ->
                        CategoryLine(category, paise, summary.expenses, paise == highest)
                    }
                }
            }
        }
        if (summary.expenses > 0L) {
            Text("Daily spending", style = type.headlineSmall, modifier = Modifier.semantics { heading() })
            SpendChart(summary, daily = true)
            HorizontalDivider(color = colors.outlineVariant.copy(alpha = .6f))
        }
        Text("Last six months", style = type.headlineSmall, modifier = Modifier.semantics { heading() })
        SpendChart(summary, daily = false)
        if (summary.insights.isNotEmpty()) {
            Column(Modifier.fillMaxWidth().background(colors.primary.copy(.08f), RoundedCornerShape(18.dp))
                .padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Outlined.Search, null, Modifier.size(20.dp), colors.primary)
                    Text("Inspector’s notes", style = type.titleMedium, color = colors.primary)
                }
                summary.insights.forEachIndexed { index, text ->
                    if (index > 0) HorizontalDivider(color = colors.outlineVariant.copy(.55f))
                    Text(text, style = type.bodyLarge)
                }
            }
        }
    }
}

@Composable
private fun CategoryRing(summary: Summary, modifier: Modifier) {
    val totals = summary.categoryTotals
    val motion = LocalMotion.current
    var reveal by remember(totals) { mutableStateOf(!motion) }
    LaunchedEffect(totals) { reveal = true }
    val portion by animateFloatAsState(if (reveal) 1f else 0f, tween(if (motion) 380 else 0), label = "Ring")
    // Exact money and shares are available in the legend. Avoid duplicate TalkBack announcements.
    Box(modifier.aspectRatio(1f).clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val d = size.minDimension
            val weight = d * .118f
            val inset = d * .078f
            val diameter = d - inset * 2f
            drawCircle(Steel.copy(alpha = .09f), d * .304f)
            var angle = -90f
            totals.forEach { (category, total) ->
                val section = (total.toDouble() / summary.expenses * 360).toFloat() * portion
                val gap = if (totals.size == 1) 0f else minOf(4f, section / 8)
                drawArc(category.swatch, angle + gap / 2, section - gap, false,
                    topLeft = Offset(inset, inset), size = Size(diameter, diameter), style = Stroke(weight))
                angle += section
            }
        }
        if (totals.values.count { it == totals.values.first() } == 1) {
            Icon(categoryIcon(summary.topCategory), null, Modifier.fillMaxSize(.28f), tint = totals.keys.first().swatch)
        } else {
            Icon(Icons.Outlined.PieChart, null, Modifier.fillMaxSize(.28f), tint = Frost)
        }
    }
}

@Composable
private fun CategoryLine(category: Category, paise: Long, total: Long, top: Boolean) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    Row(Modifier.fillMaxWidth().heightIn(min = 50.dp), horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        val dark = colors.background == Cover
        Box(Modifier.size(40.dp).background(category.swatch.copy(if (dark) .13f else .5f), CircleShape),
            contentAlignment = Alignment.Center) {
            Icon(categoryIcon(category), null, Modifier.size(21.dp), tint = if (dark) category.swatch else Ink)
        }
        Column(Modifier.weight(1f)) {
            Text(category.label, style = type.titleMedium)
            if (top) Text("Highest", color = colors.primary, style = type.bodySmall)
        }
        Column(Modifier.fillMaxWidth(.42f), horizontalAlignment = Alignment.End) {
            MoneyLine(paise, style = type.titleMedium, color = colors.onSurface)
            Text(share(paise, total), style = type.labelMedium, color = colors.onSurfaceVariant)
        }
    }
}

/** Tap selection and adjacent-day controls complement TalkBack progress actions. */
@Composable
fun SpendChart(data: Summary, daily: Boolean) {
    val values = if (daily) data.daily else data.monthly.values.toList()
    val months = data.monthly.keys.toList()
    val peak = values.maxOrNull() ?: 0L
    val colors = MaterialTheme.colorScheme
    if (peak == 0L) {
        Row(Modifier.fillMaxWidth().background(colors.surface, RoundedCornerShape(16.dp)).padding(16.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Outlined.QueryStats, null, tint = colors.primary)
            Text(if (daily) "No spending in ${data.month.caption()}." else "No spending in these six months.",
                color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        }
        return
    }
    var selected by remember(data.month, values) { mutableIntStateOf(values.indexOf(peak)) }
    val label = if (daily) "${selected + 1} ${data.month.format(abbr)}" else months[selected].caption()
    val detail = "$label  ·  ${money(values[selected])}"
    val chart = if (daily) "Daily spending" else "Monthly spending"
    val unit = if (daily) "day" else "month"
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth().background(colors.primary.copy(.09f), RoundedCornerShape(13.dp)),
            verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { selected = (selected - 1).coerceAtLeast(0) }, enabled = selected > 0) {
                Icon(Icons.Outlined.ChevronLeft, "Earlier $unit")
            }
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Text(detail, style = MaterialTheme.typography.titleMedium, color = colors.onSurface)
            }
            IconButton(onClick = { selected = (selected + 1).coerceAtMost(values.lastIndex) }, enabled = selected < values.lastIndex) {
                Icon(Icons.Outlined.ChevronRight, "Later $unit")
            }
        }
        Canvas(Modifier.fillMaxWidth().height(if (daily) 112.dp else 136.dp)
            .testTag(if (daily) "daily_chart" else "monthly_chart")
            .pointerInput(values, data.month) {
                detectTapGestures { pos ->
                    selected = (values.size * pos.x / size.width).toInt().coerceIn(values.indices)
                }
            }
            .semantics {
                contentDescription = chart
                stateDescription = detail
                progressBarRangeInfo = ProgressBarRangeInfo(selected.toFloat(), 0f..values.lastIndex.toFloat(), values.size - 2)
                setProgress { next -> selected = next.roundToInt().coerceIn(values.indices); true }
            }) {
            val delta = size.width / values.size
            val width = delta * if (daily) .6f else .54f
            val top = 9.dp.toPx()
            for (line in 0..3) {
                val y = top + (size.height - top) * line / 3
                drawLine(colors.outlineVariant.copy(.6f), Offset(0f, y), Offset(size.width, y), 1.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx())))
            }
            values.forEachIndexed { i, value ->
                val h = (value.toDouble() / peak * (size.height - top)).toFloat()
                val left = i * delta + (delta - width) / 2
                val accent = if (colors.background == Cover) Mint else colors.secondary
                val column = if (i == selected) accent else colors.primary.copy(.82f)
                if (i == selected) {
                    val x = (i + .5f) * delta
                    drawLine(column.copy(.38f), Offset(x, top), Offset(x, size.height - h), 1.dp.toPx())
                    drawCircle(column, 3.dp.toPx(), Offset(x, top / 2))
                }
                if (value > 0L) {
                    val radius = minOf(6.dp.toPx(), width * .5f, h * .5f)
                    drawRoundRect(column, Offset(left, size.height - h), Size(width, h), CornerRadius(radius))
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            val compact = LocalDensity.current.fontScale > 1.5f
            val labels = if (daily) listOf("1", "8", "15", "22", values.size.toString())
                else months.map { it.format(abbr) }
            labels.forEachIndexed { index, text ->
                if (!compact || index == 0 || index == labels.lastIndex) {
                    Text(text, color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
        Text("Tap a $unit to inspect", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
    }
}
