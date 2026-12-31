package com.dreamhaus.tracking.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dreamhaus.tracking.data.DateUtils
import com.dreamhaus.tracking.model.Worker
import com.dreamhaus.tracking.ui.AppColors
import com.dreamhaus.tracking.ui.AppState
import com.dreamhaus.tracking.ui.ConfirmDialog
import com.dreamhaus.tracking.ui.ScreenHeader
import com.dreamhaus.tracking.ui.SectionCard
import com.dreamhaus.tracking.ui.StatusPill

@Composable
fun WorkersScreen(state: AppState) {
    var searchQuery by remember { mutableStateOf("") }
    var onlyActive by remember { mutableStateOf(false) }
    var editingWorker by remember { mutableStateOf<Worker?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var deleteCandidate by remember { mutableStateOf<Worker?>(null) }

    val filtered = remember(state.workers, searchQuery, onlyActive) {
        val q = searchQuery.trim().lowercase()
        state.workers
            .filter { (!onlyActive || it.isActive) }
            .filter {
                q.isEmpty() ||
                    it.fullName.lowercase().contains(q) ||
                    it.position.lowercase().contains(q) ||
                    it.phone.lowercase().contains(q) ||
                    it.sepDetails.lowercase().contains(q) ||
                    it.notes.lowercase().contains(q)
            }
            .sortedWith(compareBy<Worker> { it.orderIndex }.thenBy { it.id })
    }

    Column(modifier = Modifier.fillMaxSize().padding(20.dp)) {
        ScreenHeader(
            title = "Сотрудники",
            subtitle = "Всего в списке: ${state.workers.size} (активных: ${state.workers.count { it.isActive }})",
            actions = {
                Button(onClick = { showCreateDialog = true }) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Добавить")
                }
            }
        )

        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Поиск по ФИО, должности, телефону, SEP или заметкам...") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            FilterChip(
                selected = onlyActive,
                onClick = { onlyActive = !onlyActive },
                label = { Text("Только активные") }
            )
        }

        if (filtered.isEmpty()) {
            SectionCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "Сотрудники не найдены",
                    color = AppColors.TextSecondary,
                    modifier = Modifier.padding(28.dp)
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(filtered, key = { it.id }) { worker ->
                    WorkerCard(
                        worker = worker,
                        onEdit = { editingWorker = worker },
                        onDelete = { deleteCandidate = worker }
                    )
                }
            }
        }
    }

    if (showCreateDialog) {
        val nextOrder = (state.workers.maxOfOrNull { it.orderIndex } ?: 0) + 1
        WorkerEditDialog(
            initial = Worker(
                id = System.currentTimeMillis(),
                orderIndex = nextOrder,
                fullName = "",
                position = "электромонтажник",
                hourlyRate = 35.0
            ),
            isNew = true,
            onSave = {
                state.saveWorker(it)
                showCreateDialog = false
            },
            onDismiss = { showCreateDialog = false }
        )
    }

    editingWorker?.let { worker ->
        WorkerEditDialog(
            initial = worker,
            isNew = false,
            onSave = {
                state.saveWorker(it)
                editingWorker = null
            },
            onDismiss = { editingWorker = null }
        )
    }

    deleteCandidate?.let { worker ->
        ConfirmDialog(
            title = "Удалить сотрудника из списка?",
            message = "«${worker.fullName}» будет удалён из текущего списка, но его прошлые смены, авансы и ставки останутся в базе и в JSON-дампе.",
            confirmText = "Удалить",
            isDestructive = true,
            onConfirm = {
                state.deleteWorker(worker)
                deleteCandidate = null
            },
            onDismiss = { deleteCandidate = null }
        )
    }
}

@Composable
private fun WorkerCard(
    worker: Worker,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    SectionCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "#${worker.orderIndex}  ${worker.fullName}",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = AppColors.TextPrimary
                    )
                    StatusPill(
                        text = if (worker.isActive) "Активен" else "Архив",
                        bg = if (worker.isActive) AppColors.HoursCellBg else AppColors.EmptyMarkerBg,
                        fg = if (worker.isActive) AppColors.HoursCellText else AppColors.TextSecondary
                    )
                    if (worker.hasSep) {
                        StatusPill(
                            text = if (worker.sepDetails.isNotBlank()) "SEP: ${worker.sepDetails}" else "SEP",
                            bg = AppColors.PrimarySoft,
                            fg = AppColors.PrimaryDark
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                    InfoPair("Должность", worker.position.ifBlank { "—" })
                    InfoPair("Ставка", "${DateUtils.formatHours(worker.hourlyRate)} zł/ч")
                    InfoPair("Телефон", worker.phone.ifBlank { "—" })
                    InfoPair("Год рожд.", worker.birthYear?.toString() ?: "—")
                }

                if (worker.shoeSize.isNotBlank() || worker.jacketSize.isNotBlank() || worker.pantsSize.isNotBlank()) {
                    Text(
                        text = "Размеры: обувь ${worker.shoeSize.ifBlank { "—" }}, куртка ${worker.jacketSize.ifBlank { "—" }}, штаны ${worker.pantsSize.ifBlank { "—" }}",
                        fontSize = 12.sp,
                        color = AppColors.TextSecondary
                    )
                }

                if (worker.notes.isNotBlank()) {
                    Text(
                        text = worker.notes,
                        fontSize = 12.sp,
                        color = AppColors.TextPrimary
                    )
                }
            }

            Row {
                IconButton(onClick = onEdit) {
                    Icon(Icons.Default.Edit, contentDescription = "Редактировать", tint = AppColors.Primary)
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Default.Delete, contentDescription = "Удалить", tint = AppColors.Danger)
                }
            }
        }
    }
}

@Composable
private fun InfoPair(label: String, value: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("$label:", fontSize = 12.sp, color = AppColors.TextSecondary)
        Text(value, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = AppColors.TextPrimary)
    }
}

@Composable
private fun WorkerEditDialog(
    initial: Worker,
    isNew: Boolean,
    onSave: (Worker) -> Unit,
    onDismiss: () -> Unit
) {
    var fullName by remember { mutableStateOf(initial.fullName) }
    var position by remember { mutableStateOf(initial.position) }
    var hourlyRate by remember { mutableStateOf(DateUtils.formatHours(initial.hourlyRate)) }
    var orderIndex by remember { mutableStateOf(initial.orderIndex.toString()) }
    var phone by remember { mutableStateOf(initial.phone) }
    var birthYear by remember { mutableStateOf(initial.birthYear?.toString() ?: "") }
    var hasSep by remember { mutableStateOf(initial.hasSep) }
    var sepDetails by remember { mutableStateOf(initial.sepDetails) }
    var shoeSize by remember { mutableStateOf(initial.shoeSize) }
    var jacketSize by remember { mutableStateOf(initial.jacketSize) }
    var pantsSize by remember { mutableStateOf(initial.pantsSize) }
    var isActive by remember { mutableStateOf(initial.isActive) }
    var notes by remember { mutableStateOf(initial.notes) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isNew) "Новый сотрудник" else "Редактировать сотрудника", fontWeight = FontWeight.SemiBold) },
        text = {
            Column(
                modifier = Modifier.width(460.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = fullName,
                    onValueChange = { fullName = it; error = null },
                    label = { Text("ФИО *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = position,
                        onValueChange = { position = it },
                        label = { Text("Должность") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = hourlyRate,
                        onValueChange = { hourlyRate = it; error = null },
                        label = { Text("Ставка zł/ч") },
                        singleLine = true,
                        modifier = Modifier.width(120.dp)
                    )
                    OutlinedTextField(
                        value = orderIndex,
                        onValueChange = { orderIndex = it },
                        label = { Text("№") },
                        singleLine = true,
                        modifier = Modifier.width(70.dp)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = phone,
                        onValueChange = { phone = it },
                        label = { Text("Телефон") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = birthYear,
                        onValueChange = { birthYear = it },
                        label = { Text("Год рожд.") },
                        singleLine = true,
                        modifier = Modifier.width(120.dp)
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = hasSep, onCheckedChange = { hasSep = it })
                        Text("Есть SEP", fontSize = 13.sp)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = isActive, onCheckedChange = { isActive = it })
                        Text("Активен", fontSize = 13.sp)
                    }
                }
                if (hasSep) {
                    OutlinedTextField(
                        value = sepDetails,
                        onValueChange = { sepDetails = it },
                        label = { Text("Номер / детали SEP") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = shoeSize,
                        onValueChange = { shoeSize = it },
                        label = { Text("Обувь") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = jacketSize,
                        onValueChange = { jacketSize = it },
                        label = { Text("Куртка") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = pantsSize,
                        onValueChange = { pantsSize = it },
                        label = { Text("Штаны") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Заметки (жильё, IBAN и т. д.)") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )
                if (error != null) {
                    Text(error!!, color = AppColors.Danger, fontSize = 12.sp)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (fullName.isBlank()) {
                        error = "Укажите ФИО сотрудника"
                        return@Button
                    }
                    val rateVal = DateUtils.parseFlexibleDouble(hourlyRate) ?: 0.0
                    onSave(
                        initial.copy(
                            fullName = fullName.trim(),
                            position = position.trim(),
                            hourlyRate = rateVal,
                            orderIndex = orderIndex.trim().toIntOrNull() ?: initial.orderIndex,
                            phone = phone.trim(),
                            birthYear = birthYear.trim().toIntOrNull(),
                            hasSep = hasSep,
                            sepDetails = if (hasSep) sepDetails.trim() else "",
                            shoeSize = shoeSize.trim(),
                            jacketSize = jacketSize.trim(),
                            pantsSize = pantsSize.trim(),
                            isActive = isActive,
                            notes = notes
                        )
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
