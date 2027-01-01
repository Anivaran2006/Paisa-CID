package com.paisacid.app.feature.transactions

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.font.FontWeight
import com.paisacid.app.core.design.Ink
import com.paisacid.app.core.design.Periwinkle
import com.paisacid.app.core.design.Mint
import com.paisacid.app.core.design.Cover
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
    Category.FOOD -> Color(0xFF7DDCEE)
    Category.TRAVEL -> Color(0xFF97ABFF)
    Category.SHOPPING -> Color(0xFFEA9BD7)
    Category.EDUCATION -> Color(0xFFBFA5FF)
    Category.ENTERTAINMENT -> Color(0xFF88C1FF)
    Category.BILLS -> Color(0xFFB7D2E2)
    Category.HEALTH -> Color(0xFF81D5CD)
    Category.OTHER -> Color(0xFFB1BBD4)
    null -> Mint
}

@Composable
internal fun CategoryTile(category: Category?, modifier: Modifier = Modifier) {
    val tint = categoryWash(category)
    val dark = MaterialTheme.colorScheme.background == Cover
    Box(modifier.background(tint.copy(if (dark) .13f else .48f), RoundedCornerShape(11.dp))
        .padding(7.dp), contentAlignment = Alignment.Center) {
        Icon(categoryIcon(category), null, Modifier.fillMaxSize(), tint = if (dark) tint else Ink)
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
    val fill = if (selected) Periwinkle else colors.surface
    val edge = if (selected) Periwinkle else colors.outlineVariant.copy(.55f)
    val base = modifier.heightIn(min = 48.dp)
        .background(fill, RoundedCornerShape(12.dp))
        .border(1.dp, edge, RoundedCornerShape(12.dp))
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
                Icon(Icons.Outlined.CheckCircle, null, Modifier.size(23.dp), tint = Ink)
            } else {
                Icon(categoryIcon(category), null, Modifier.size(23.dp),
                    tint = if (colors.background == Cover) categoryWash(category) else colors.primary)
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
