package com.paisacid.app.feature.budget

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.paisacid.app.core.design.*
import com.paisacid.app.domain.*
import kotlin.math.*

@Composable
fun BudgetScreen(data: Summary, busy: Boolean, onLimit: (Long?) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val limit = data.budget
    var input by rememberSaveable(data.month.toString(), limit) { mutableStateOf(limit?.let(::amountText).orEmpty()) }
    val parsed = parsePaise(input)
    val focus = LocalFocusManager.current
    var confirm by rememberSaveable(data.month.toString(), limit) { mutableStateOf(false) }
    val canSave = !busy && parsed != null && parsed != limit
    val preview = parsed != null && parsed != limit
    val shownLimit = parsed ?: limit
    val left = shownLimit?.minus(data.expenses)
    val status = budgetStatus(data.expenses, shownLimit)
    val attention = status == BudgetStatus.NEAR || status == BudgetStatus.REACHED
    fun save() {
        if (canSave) {
            focus.clearFocus()
            onLimit(parsed)
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp, 10.dp, 18.dp, 32.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)) {
        CaseTitle(data.month.caption(), "Monthly budget")
        Paper(Modifier.fillMaxWidth(), receipt = true) {
            Column(Modifier.fillMaxWidth().background(Olive).crosshatch().padding(16.dp, 17.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        FileStamp(when {
                            preview -> "Preview"
                            status == BudgetStatus.UNSET -> "Open file"
                            status == BudgetStatus.SAFE -> "On track"
                            status == BudgetStatus.NEAR -> "Caution"
                            else -> "Limit hit"
                        }, color = Gold)
                        Spacer(Modifier.height(3.dp))
                        Kicker(when {
                            left == null -> "Spent so far"
                            left < 0 -> "Over budget"
                            else -> "Remaining"
                        }, color = Cream)
                        MoneyLine(left?.let { abs(it) } ?: data.expenses, Modifier.fillMaxWidth(),
                            type.headlineLarge, if (attention) Color(0xFFFFB79E) else Cream, count = !preview)
                    }
                    BudgetDial(data.expenses, shownLimit, status, Modifier.fillMaxWidth(.43f))
                }
                if (shownLimit != null) {
                    HorizontalDivider(color = Cream.copy(.4f))
                    Text("${money(data.expenses)} of ${money(shownLimit)} spent", style = type.titleMedium, color = Cream)
                }
            }
            val alert = when {
                preview -> if (left != null && left < 0) "You’ve already spent more than this proposed limit."
                    else "Save to apply this limit to ${data.month.caption()}."
                status == BudgetStatus.UNSET -> "Enter a monthly limit to see how much you can still spend."
                status == BudgetStatus.NEAR -> "80% spent. Bhai, khazana khatam ho raha hai 😭"
                status == BudgetStatus.REACHED -> "Limit reached. Bhai, khazana khatam ho raha hai 😭"
                else -> "Khazana safe hai! You’re within budget."
            }
            Text(alert, Modifier.padding(16.dp),
                color = if (attention) colors.secondary else colors.onSurface, style = type.titleMedium)
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(
                value = input, onValueChange = { if (it.length <= 24) input = it },
                label = { Text("Monthly spending limit") }, prefix = { Text("₹ ") },
                textStyle = type.headlineSmall, enabled = !busy,
                isError = parsed == null && input.isNotEmpty(), singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { save() }),
                modifier = Modifier.fillMaxWidth(),
                supportingText = {
                    Text(if (parsed == null && input.isNotEmpty()) "Enter a positive amount up to ${money(MAX_PAISE)}."
                        else "Applies to ${data.month.caption()} only. Alerts appear at 80% and 100%.")
                }
            )
            Button(onClick = { save() }, enabled = canSave, shape = RoundedCornerShape(5.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Ink),
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                Text(if (limit == null) "Set budget" else "Update budget")
            }
            if (limit != null) TextButton(onClick = { confirm = true }, enabled = !busy,
                modifier = Modifier.align(Alignment.CenterHorizontally)) {
                Text("Remove limit", color = colors.secondary)
            }
        }
    }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false }, title = { Text("Remove limit?") },
        text = { Text("Your transactions will stay in your casebook.") },
        confirmButton = { TextButton(onClick = { confirm = false; onLimit(null) }) { Text("Remove") } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } }
    )
}

/** Tick marks are in 5% steps. The long gold mark is the 80% warning line. */
@Composable
private fun BudgetDial(spent: Long, limit: Long?, status: BudgetStatus, modifier: Modifier) {
    val proportion = limit?.let { (spent.toDouble() / it).coerceIn(0.0, 1.0).toFloat() } ?: 0f
    val animated by animateFloatAsState(proportion, tween(if (LocalMotion.current) 300 else 0), label = "Budget")
    val mood = when (status) {
        BudgetStatus.UNSET -> Mood.CURIOUS
        BudgetStatus.SAFE -> Mood.HAPPY
        else -> Mood.SAD
    }
    val ink = when (status) {
        BudgetStatus.REACHED -> Color(0xFFFFA284)
        BudgetStatus.NEAR -> Gold
        else -> Color(0xFFC5DE98)
    }
    Box(modifier.aspectRatio(1f).clearAndSetSemantics {
        if (limit != null) {
            progressBarRangeInfo = ProgressBarRangeInfo(proportion, 0f..1f)
            contentDescription = "${money(spent)} spent of ${money(limit)}"
        } else contentDescription = "No spending limit"
    }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val d = size.minDimension
            val start = 120f
            val sweep = 300f
            val centerInset = d * .112f
            val diameter = d - centerInset * 2
            val radius = diameter / 2
            fun point(angle: Float, distance: Float): Offset {
                val r = Math.toRadians(angle.toDouble())
                return center + Offset(cos(r).toFloat(), sin(r).toFloat()) * distance
            }
            drawCircle(Ink.copy(.36f), d * .395f)
            val style = Stroke(d * .055f, cap = StrokeCap.Round)
            val topLeft = Offset(centerInset, centerInset)
            val dial = Size(diameter, diameter)
            drawArc(Cream.copy(.28f), start, sweep, false, topLeft, dial, style = style)
            if (animated > 0f) {
                drawArc(ink, start, sweep * animated, false, topLeft, dial, style = style)
                drawCircle(Cream, d * .026f, point(start + sweep * animated, radius))
            }
            for (step in 0..20) {
                val angle = start + sweep * step / 20
                val major = step % 4 == 0
                drawLine(if (step == 16) Gold else Cream.copy(if (major) .8f else .36f),
                    point(angle, d * .436f), point(angle, d * if (major) .493f else .463f),
                    if (major) 1.8.dp.toPx() else 1.dp.toPx())
            }
        }
        Detective(Modifier.fillMaxWidth(.68f), mood)
    }
}
