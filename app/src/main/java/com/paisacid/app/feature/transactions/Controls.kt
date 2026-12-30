package com.paisacid.app.feature.transactions

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.text.font.FontWeight
import com.paisacid.app.core.design.Ink
import com.paisacid.app.core.design.Gold
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.paisacid.app.core.model.Category
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

fun categoryIcon(category: Category?): ImageVector = when (category) {
    Category.FOOD -> Icons.Outlined.Restaurant
    Category.TRAVEL -> Icons.Outlined.Train
    Category.SHOPPING -> Icons.Outlined.ShoppingBag
    Category.EDUCATION -> Icons.Outlined.School
    Category.ENTERTAINMENT -> Icons.Outlined.Movie
    Category.BILLS -> Icons.AutoMirrored.Outlined.ReceiptLong
    Category.HEALTH -> Icons.Outlined.LocalHospital
    Category.OTHER -> Icons.Outlined.MoreHoriz
    null -> Icons.Outlined.Savings
}

internal fun categoryWash(category: Category?): Color = when (category) {
    Category.FOOD -> Color(0xFFF8B36A)
    Category.TRAVEL -> Color(0xFF8ECBD2)
    Category.SHOPPING -> Color(0xFFED9B98)
    Category.EDUCATION -> Color(0xFFC6B5E5)
    Category.ENTERTAINMENT -> Color(0xFFF0ABCA)
    Category.BILLS -> Color(0xFFF3CD74)
    Category.HEALTH -> Color(0xFF95DAB7)
    Category.OTHER -> Color(0xFFCCC4AB)
    null -> Color(0xFFBBD991)
}

@Composable
internal fun CategoryTile(category: Category?, modifier: Modifier = Modifier) {
    Box(modifier.rotate(-4f).background(categoryWash(category))
        .border(1.dp, Ink).padding(3.dp), contentAlignment = Alignment.Center) {
        Icon(categoryIcon(category), null, Modifier.fillMaxSize(), tint = Ink)
    }
}

internal val calendarFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)

@Composable
internal fun Choice(
    text: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    category: Category? = null,
    paymentIcon: ImageVector? = null,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val tint = if (selected) Ink else colors.onSurface
    val fill = if (selected) Gold else colors.surfaceVariant.copy(.72f)
    val edge = if (selected) Gold else colors.outlineVariant
    val base = modifier.heightIn(min = 48.dp)
        .background(fill, RoundedCornerShape(4.dp))
        .border(1.dp, edge, RoundedCornerShape(4.dp))
        .selectable(selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
    if (category == null) {
        Column(base.padding(vertical = 6.dp, horizontal = 2.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally) {
            if (paymentIcon != null) {
                Icon(if (selected) Icons.Outlined.CheckCircle else paymentIcon, null, Modifier.size(21.dp), tint)
            }
            Text(text, color = tint, style = MaterialTheme.typography.titleSmall)
        }
    } else {
        Row(base.padding(horizontal = 7.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            if (selected) {
                Icon(Icons.Outlined.CheckCircle, null, Modifier.size(26.dp), tint = Ink)
            } else {
                CategoryTile(category, Modifier.size(26.dp))
            }
            Spacer(Modifier.width(6.dp))
            Text(text, color = tint, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** Material's picker counts UTC days. A civil date must never cross a time-zone boundary. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PickDate(
    initial: LocalDate,
    min: LocalDate = LocalDate.of(1900, 1, 1),
    max: LocalDate = LocalDate.now(),
    onDismiss: () -> Unit,
    onPick: (LocalDate) -> Unit
) {
    val allowed = remember(min, max) {
        object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) =
                Instant.ofEpochMilli(utcTimeMillis).atOffset(ZoneOffset.UTC).toLocalDate() in min..max

            override fun isSelectableYear(year: Int) = year in min.year..max.year
        }
    }
    val state = rememberDatePickerState(
        initialSelectedDateMillis = initial.coerceIn(min, max).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        yearRange = min.year..max.year,
        selectableDates = allowed
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                enabled = state.selectedDateMillis != null,
                onClick = {
                    state.selectedDateMillis?.let {
                        onPick(Instant.ofEpochMilli(it).atOffset(ZoneOffset.UTC).toLocalDate())
                    }
                }
            ) { Text("Set date") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    ) {
        DatePicker(state)
    }
}
