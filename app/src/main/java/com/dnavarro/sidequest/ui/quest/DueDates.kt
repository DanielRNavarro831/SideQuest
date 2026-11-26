package com.dnavarro.sidequest.ui.quest

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.dnavarro.sidequest.model.Quest
import com.dnavarro.sidequest.ui.components.withPlainDigits
import com.dnavarro.sidequest.ui.theme.Parchment
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

private val ThisYear = DateTimeFormatter.ofPattern("EEE, MMM d")
private val OtherYear = DateTimeFormatter.ofPattern("EEE, MMM d, yyyy")
private val Short = DateTimeFormatter.ofPattern("MMM d")

fun LocalDate.friendly(today: LocalDate = LocalDate.now()): String =
    format(if (year == today.year) ThisYear else OtherYear)

/** The little due-date line on a quest, or null when there's nothing to say. */
fun dueLabel(quest: Quest, today: LocalDate = LocalDate.now()): Pair<String, Color>? {
    val due = quest.due ?: return null
    return when {
        quest.isCompleted -> null
        quest.expired -> "Expired · was due ${due.format(Short)}" to Parchment.Crimson
        due == today -> "Due today" to Parchment.Crimson
        due == today.plusDays(1) -> "Due tomorrow" to Parchment.Gold
        else -> "Due ${due.friendly(today)}" to Parchment.InkFaded
    }
}

private fun LocalDate.utcMillis(): Long = atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
private fun Long.utcDate(): LocalDate = Instant.ofEpochMilli(this).atZone(ZoneOffset.UTC).toLocalDate()

/** "No due date" / the chosen day, opening a calendar that only allows today or later. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DueDateField(value: LocalDate?, onChange: (LocalDate?) -> Unit) {
    val today = remember { LocalDate.now() }
    var picking by rememberSaveable { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedButton(onClick = { picking = true }, border = BorderStroke(1.dp, Parchment.Wood)) {
            Text(
                (value?.friendly(today) ?: "No due date").withPlainDigits(),
                color = if (value == null) Parchment.InkFaded else Parchment.Ink,
            )
        }
        if (value != null) {
            Spacer(Modifier.width(8.dp))
            TextButton(onClick = { onChange(null) }) { Text("Remove", color = Parchment.Crimson) }
        }
    }
    if (picking) {
        val state = rememberDatePickerState(
            initialSelectedDateMillis = (value?.takeIf { !it.isBefore(today) } ?: today).utcMillis(),
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = !utcTimeMillis.utcDate().isBefore(today)
                override fun isSelectableYear(year: Int) = year >= today.year
            },
        )
        val colors = DatePickerDefaults.colors(
            containerColor = Parchment.Paper,
            titleContentColor = Parchment.InkFaded,
            headlineContentColor = Parchment.Ink,
            selectedDayContainerColor = Parchment.Wood,
            selectedDayContentColor = Parchment.Paper,
            todayDateBorderColor = Parchment.Wood,
            todayContentColor = Parchment.Wood,
        )
        DatePickerDialog(
            onDismissRequest = { picking = false },
            colors = colors,
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { onChange(it.utcDate()) }
                    picking = false
                }) { Text("Set", color = Parchment.Wood) }
            },
            dismissButton = {
                TextButton(onClick = { picking = false }) { Text("Cancel", color = Parchment.InkFaded) }
            },
        ) {
            // The calendar is mostly numbers, so it uses the plain serif (the app font's old-style
            // digits make 1 look like I).
            val type = MaterialTheme.typography
            val plain = type.copy(
                headlineLarge = type.headlineLarge.copy(fontFamily = FontFamily.Serif),
                titleLarge = type.titleLarge.copy(fontFamily = FontFamily.Serif),
                titleSmall = type.titleSmall.copy(fontFamily = FontFamily.Serif),
                bodyLarge = type.bodyLarge.copy(fontFamily = FontFamily.Serif),
                bodySmall = type.bodySmall.copy(fontFamily = FontFamily.Serif),
                labelLarge = type.labelLarge.copy(fontFamily = FontFamily.Serif),
            )
            MaterialTheme(typography = plain) {
                DatePicker(state = state, colors = colors, title = {
                    Text("Due date", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 24.dp, top = 16.dp))
                })
            }
        }
    }
}

