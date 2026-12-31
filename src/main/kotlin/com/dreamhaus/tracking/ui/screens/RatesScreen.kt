package com.dreamhaus.tracking.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dreamhaus.tracking.data.DateUtils
import com.dreamhaus.tracking.model.RateHistoryEntry
import com.dreamhaus.tracking.model.WorkerDisplay
import com.dreamhaus.tracking.ui.AppColors
import com.dreamhaus.tracking.ui.AppState
import com.dreamhaus.tracking.ui.ConfirmDialog
import com.dreamhaus.tracking.ui.ScreenHeader
import com.dreamhaus.tracking.ui.SectionCard
import java.time.LocalDate

@Composable
fun RatesScreen(state: AppState) {
    val workersList = state.allKnownWorkersForLookup
    var selectedWorkerId by remember { mutableStateOf<Long?>(null) }
    var workerDropdownOpen by remember { mutableStateOf(false) }

    var showCreate by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<RateHistoryEntry?>(null) }
    var deleteCandidate by remember { mutableStateOf<RateHistoryEntry?>(null) }

    val filtered = remember(state.rateHistory, selectedWorkerId) {
        state.rateHistory
            .filter { selectedWorkerId == null || it.workerId == selectedWorkerId }
            .sortedWith(
                compareByDescending<RateHistoryEntry> { DateUtils.parseRuDate(it.effectiveFrom) ?: LocalDate.MIN }
                    .thenByDescending { it.id }
            )
    }

    Column(modifier = Modifier.fillMaxSize().padding(20.dp)) {
        ScreenHeader(
            title = "История ставок",
            subtitle = "Табель считает начисления по ставке, действовавшей на дату смены",
            actions = {
                Button(onClick = { showCreate = true }) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Добавить ставку")
                }
            }
        )

        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box {
                val chosenName = workersList.firstOrNull { it.id == selectedWorkerId }?.fullName ?: "Все сотрудники"
                OutlinedButton(onClick = { workerDropdownOpen = true }) {
                    Text(chosenName)
                }
                DropdownMenu(
                    expanded = workerDropdownOpen,
                    onDismissRequest = { workerDropdownOpen = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("Все сотрудники") },
                        onClick = {
                            selectedWorkerId = null
                            workerDropdownOpen = false
                        }
                    )
                    workersList.forEach { w ->
                        DropdownMenuItem(
                            text = { Text(if (w.isArchivedPlaceholder) "${w.fullName} (архив)" else w.fullName) },
                            onClick = {
                                selectedWorkerId = w.id
                                workerDropdownOpen = false
                            }
                        )
                    }
                }
            }
            Text("Записей: ${filtered.size}", fontSize = 13.sp, color = AppColors.TextSecondary)
        }

        SectionCard(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFFF0F4F8))
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Text("Действует с", Modifier.width(120.dp), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Text("Сотрудник", Modifier.weight(1.3f), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Text("Ставка", Modifier.width(110.dp), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Text("Примечание", Modifier.weight(1.3f), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.width(84.dp))
                }
                HorizontalDivider(color = AppColors.Border)

                if (filtered.isEmpty()) {
                    Text(
                        text = "История ставок пуста",
                        color = AppColors.TextSecondary,
                        modifier = Modifier.padding(24.dp)
                    )
                } else {
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        items(filtered, key = { it.id }) { rate ->
                            val workerName = workersList.firstOrNull { it.id == rate.workerId }?.fullName ?: "Архив #${rate.workerId}"
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(rate.effectiveFrom, Modifier.width(120.dp), fontSize = 13.sp)
                                Text(workerName, Modifier.weight(1.3f), fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                Text(
                                    "${DateUtils.formatHours(rate.rate)} zł/ч",
                                    Modifier.width(110.dp),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = AppColors.Accent
                                )
                                Text(rate.note, Modifier.weight(1.3f), fontSize = 12.sp, color = AppColors.TextSecondary)
                                Row(Modifier.width(84.dp), horizontalArrangement = Arrangement.End) {
                                    IconButton(onClick = { editing = rate }, modifier = Modifier.size(34.dp)) {
                                        Icon(Icons.Default.Edit, contentDescription = "Редактировать", tint = AppColors.Primary, modifier = Modifier.size(18.dp))
                                    }
                                    IconButton(onClick = { deleteCandidate = rate }, modifier = Modifier.size(34.dp)) {
                                        Icon(Icons.Default.Delete, contentDescription = "Удалить", tint = AppColors.Danger, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                            HorizontalDivider(color = Color(0xFFEDF1F5))
                        }
                    }
                }
            }
        }
    }

    if (showCreate) {
        val defaultWorker = workersList.firstOrNull { it.id == selectedWorkerId } ?: workersList.firstOrNull()
        RateEditDialog(
            workers = workersList,
            initial = RateHistoryEntry(
                id = System.currentTimeMillis(),
                workerId = defaultWorker?.id ?: 0L,
                rate = defaultWorker?.hourlyRate ?: 35.0,
                effectiveFrom = DateUtils.todayRu(),
                note = "Ставка с ${DateUtils.todayRu()}"
            ),
            isNew = true,
            onSave = { entry, updateCurrent ->
                state.saveRate(entry, updateCurrent)
                showCreate = false
            },
            onDismiss = { showCreate = false }
        )
    }

    editing?.let { item ->
        RateEditDialog(
            workers = workersList,
            initial = item,
            isNew = false,
            onSave = { entry, updateCurrent ->
                state.saveRate(entry, updateCurrent)
                editing = null
            },
            onDismiss = { editing = null }
        )
    }

    deleteCandidate?.let { item ->
        ConfirmDialog(
            title = "Удалить запись ставки?",
            message = "Удалить ставку ${DateUtils.formatHours(item.rate)} zł/ч с ${item.effectiveFrom}?",
            confirmText = "Удалить",
            isDestructive = true,
            onConfirm = {
                state.deleteRate(item)
                deleteCandidate = null
            },
            onDismiss = { deleteCandidate = null }
        )
    }
}

@Composable
private fun RateEditDialog(
    workers: List<WorkerDisplay>,
    initial: RateHistoryEntry,
    isNew: Boolean,
    onSave: (RateHistoryEntry, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedWorkerId by remember { mutableStateOf(initial.workerId) }
    var workerDropdownOpen by remember { mutableStateOf(false) }
    var rateText by remember { mutableStateOf(DateUtils.formatHours(initial.rate)) }
    var effectiveFrom by remember { mutableStateOf(initial.effectiveFrom) }
    var note by remember { mutableStateOf(initial.note) }
    var updateWorkerRate by remember { mutableStateOf(isNew) }
    var error by remember { mutableStateOf<String?>(null) }

    val selectedWorker = workers.firstOrNull { it.id == selectedWorkerId }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isNew) "Новая ставка" else "Редактировать ставку", fontWeight = FontWeight.SemiBold) },
        text = {
            Column(modifier = Modifier.width(380.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Box {
                    OutlinedButton(onClick = { workerDropdownOpen = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(selectedWorker?.fullName ?: "Выберите сотрудника")
                    }
                    DropdownMenu(
                        expanded = workerDropdownOpen,
                        onDismissRequest = { workerDropdownOpen = false }
                    ) {
                        workers.forEach { w ->
                            DropdownMenuItem(
                                text = { Text(w.fullName) },
                                onClick = {
                                    selectedWorkerId = w.id
                                    workerDropdownOpen = false
                                }
                            )
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = rateText,
                        onValueChange = { rateText = it; error = null },
                        label = { Text("Ставка zł/ч") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = effectiveFrom,
                        onValueChange = { effectiveFrom = it; error = null },
                        label = { Text("С даты (ДД.ММ.ГГГГ)") },
                        singleLine = true,
                        modifier = Modifier.weight(1.2f)
                    )
                }
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("Примечание") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = updateWorkerRate, onCheckedChange = { updateWorkerRate = it })
                    Text("Также обновить текущую ставку в карточке", fontSize = 12.sp)
                }
                if (error != null) {
                    Text(error!!, color = AppColors.Danger, fontSize = 12.sp)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val workerId = selectedWorker?.id ?: initial.workerId
                    if (workerId == 0L) {
                        error = "Выберите сотрудника"
                        return@Button
                    }
                    val rateVal = DateUtils.parseFlexibleDouble(rateText)
                    if (rateVal == null || rateVal <= 0.0) {
                        error = "Укажите корректную ставку"
                        return@Button
                    }
                    if (DateUtils.parseRuDate(effectiveFrom) == null) {
                        error = "Формат даты: ДД.ММ.ГГГГ"
                        return@Button
                    }
                    onSave(
                        initial.copy(
                            workerId = workerId,
                            rate = rateVal,
                            effectiveFrom = effectiveFrom.trim(),
                            note = note.trim()
                        ),
                        updateWorkerRate
                    )
                }
            ) {
                Text("Сохранить")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Отмена") }
        }
    )
}
