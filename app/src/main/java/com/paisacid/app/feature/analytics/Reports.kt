package com.paisacid.app.feature.analytics

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.rotate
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
        Paper(Modifier.fillMaxWidth(), receipt = true) {
            Row(Modifier.fillMaxWidth().background(colors.surfaceVariant),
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
            Row(Modifier.fillMaxWidth().background(Olive).crosshatch().padding(15.dp, 18.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Kicker(if (month == currentMonth) "Expenses so far" else "Total expenses", color = Cream)
                    MoneyLine(summary.expenses, Modifier.fillMaxWidth(), type.displaySmall, Gold, count = true)
                    Spacer(Modifier.height(3.dp))
                    Text("${month.minusMonths(1).caption()} total", color = Cream.copy(.85f), style = type.bodySmall)
                    MoneyLine(summary.previousExpenses, Modifier.fillMaxWidth(), type.titleMedium, Cream)
                }
                if (totals.isEmpty()) Detective(Modifier.fillMaxWidth(.36f))
                else CategoryRing(summary, Modifier.fillMaxWidth(.36f))
            }
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Category breakdown", style = type.headlineSmall, modifier = Modifier.semantics { heading() })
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
            Perforation()
        }
        Text("Six-month trail", style = type.headlineSmall, modifier = Modifier.semantics { heading() })
        SpendChart(summary, daily = false)
        if (summary.insights.isNotEmpty()) {
            Box(Modifier.padding(top = 5.dp)) {
                Paper(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Kicker("Inspector’s notes", color = colors.secondary)
                        summary.insights.forEachIndexed { index, text ->
                            if (index > 0) Perforation()
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Kicker("0${index + 1}", Modifier.padding(top = 4.dp))
                                Text(text, style = type.bodyLarge)
                            }
                        }
                    }
                }
                PaperClip(Modifier.align(Alignment.TopEnd).offset((-20).dp, (-8).dp).rotate(10f).width(16.dp))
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
            val weight = d * .16f
            val inset = d * .12f
            val diameter = d - inset * 2f
            drawCircle(Cream.copy(alpha = .6f), d * .485f, style = Stroke(
                width = 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(1.dp.toPx(), 3.dp.toPx()))
            ))
            drawCircle(Ink.copy(.45f), d * .35f)
            var angle = -90f
            totals.forEach { (category, total) ->
                val section = (total.toDouble() / summary.expenses * 360).toFloat() * portion
                val gap = if (totals.size == 1) 0f else minOf(3f, section / 8)
                drawArc(category.swatch, angle + gap / 2, section - gap, false,
                    topLeft = Offset(inset, inset), size = Size(diameter, diameter), style = Stroke(weight))
                angle += section
            }
        }
        if (totals.values.count { it == totals.values.first() } == 1) {
            Icon(categoryIcon(summary.topCategory), null, Modifier.fillMaxSize(.32f), tint = Cream)
        } else {
            Icon(Icons.Outlined.PieChart, null, Modifier.fillMaxSize(.32f), tint = Cream)
        }
    }
}

@Composable
private fun CategoryLine(category: Category, paise: Long, total: Long, top: Boolean) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    Row(Modifier.fillMaxWidth().heightIn(min = 50.dp), horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(36.dp).background(category.swatch).border(1.dp, Ink), contentAlignment = Alignment.Center) {
            Icon(categoryIcon(category), null, Modifier.size(21.dp), tint = Ink)
        }
        Column(Modifier.weight(1f)) {
            Text(category.label, style = type.titleMedium)
            if (top) Kicker("Highest", color = colors.secondary)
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
        Row(Modifier.fillMaxWidth().background(colors.surfaceVariant).padding(14.dp),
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
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth().background(colors.surfaceVariant), verticalAlignment = Alignment.CenterVertically) {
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
            val width = delta * .64f
            val top = 9.dp.toPx()
            for (line in 0..3) {
                val y = top + (size.height - top) * line / 3
                drawLine(colors.outlineVariant, Offset(0f, y), Offset(size.width, y), 1.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx())))
            }
            values.forEachIndexed { i, value ->
                val h = (value.toDouble() / peak * (size.height - top)).toFloat()
                val left = i * delta + (delta - width) / 2
                val column = if (i == selected) colors.secondary else colors.primary
                if (i == selected) {
                    drawRect(Gold.copy(.16f), Offset(i * delta, top), Size(delta, size.height - top))
                    val x = (i + .5f) * delta
                    drawCircle(column, 3.dp.toPx(), Offset(x, top / 2))
                }
                if (value > 0L) {
                    drawRect(column, Offset(left, size.height - h), Size(width, h))
                    if (!daily) {
                        drawRect(colors.onSurface.copy(.45f), Offset(left, size.height - h),
                            Size(width, minOf(h, 2.dp.toPx())))
                    }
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
