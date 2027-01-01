package com.paisacid.app.core.design

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import com.paisacid.app.domain.money
import java.math.BigDecimal
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

fun YearMonth.caption() = format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH))

@Composable
fun Wordmark(modifier: Modifier = Modifier) {
    val type = MaterialTheme.typography
    val colors = MaterialTheme.colorScheme
    Row(modifier.clearAndSetSemantics { contentDescription = "Paisa CID" },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Text("PAISA", color = colors.onBackground, style = type.headlineSmall, fontWeight = FontWeight.Black,
            letterSpacing = (-.7).sp)
        Text("CID", color = colors.primary, style = type.headlineSmall, fontWeight = FontWeight.Black,
            letterSpacing = (-.7).sp)
    }
}

@Composable
fun MoneyLine(
    paise: Long, modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.titleLarge,
    color: Color = LocalContentColor.current, count: Boolean = false
) {
    val motion = LocalMotion.current && count
    val progress = remember { Animatable(if (motion) 0f else 1f) }
    var start by remember { mutableLongStateOf(if (motion) 0 else paise) }
    LaunchedEffect(paise, motion) {
        if (motion) {
            progress.snapTo(0f)
            progress.animateTo(1f, tween(480))
        }
        start = paise
    }
    val amount = if (!motion || progress.value >= 1f) paise else {
        // Animate a dimensionless fraction. Never send scaled amounts back to the ledger.
        (BigDecimal.valueOf(paise) - BigDecimal.valueOf(start))
            .multiply(BigDecimal.valueOf(progress.value.toDouble())).toLong() + start
    }
    BasicText(
        money(amount), modifier.clearAndSetSemantics { contentDescription = money(paise) },
        style = style.copy(color = color, fontFeatureSettings = "tnum"),
        autoSize = TextAutoSize.StepBased(12.sp, style.fontSize, 1.sp), maxLines = 1
    )
}

@Composable
fun Meter(spent: Long, limit: Long, modifier: Modifier = Modifier) {
    val progress = (spent.toDouble() / limit).coerceIn(0.0, 1.0).toFloat()
    val colors = MaterialTheme.colorScheme
    val color = when {
        spent >= limit -> colors.secondary
        spent >= limit - limit / 5 -> if (colors.background == Cover) Periwinkle else Cobalt
        else -> if (colors.background == Cover) Mint else Cobalt
    }
    Box(modifier.fillMaxWidth().height(8.dp).semantics {
        progressBarRangeInfo = ProgressBarRangeInfo(progress, 0f..1f)
        contentDescription = "${money(spent)} spent of ${money(limit)}"
    }.clip(CircleShape).background(colors.outlineVariant)) {
        Box(Modifier.fillMaxWidth(progress).fillMaxHeight().background(color))
        Box(Modifier.fillMaxWidth(.8f).fillMaxHeight()) {
            Box(Modifier.align(Alignment.CenterEnd).width(2.dp).fillMaxHeight().background(colors.onSurface))
        }
    }
}

@Composable
fun CaseTitle(section: String, title: String) {
    Column {
        Kicker(section, color = MaterialTheme.colorScheme.secondary)
        Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineLarge)
    }
}
