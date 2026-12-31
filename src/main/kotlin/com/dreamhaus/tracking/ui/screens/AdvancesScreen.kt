package com.dreamhaus.tracking.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dreamhaus.tracking.data.DateUtils
import com.dreamhaus.tracking.excel.ExcelManager
import com.dreamhaus.tracking.model.Advance
import com.dreamhaus.tracking.model.WorkerDisplay
import com.dreamhaus.tracking.ui.AppColors
import com.dreamhaus.tracking.ui.AppState
import com.dreamhaus.tracking.ui.ConfirmDialog
import com.dreamhaus.tracking.ui.FileDialogs
import com.dreamhaus.tracking.ui.ScreenHeader
import com.dreamhaus.tracking.ui.SectionCard
import com.dreamhaus.tracking.ui.StatBadge
import java.time.LocalDate
import java.time.YearMonth

@Composable
fun AdvancesScreen(state: AppState) {
    val selectedMonth = state.selectedMonth
    var filterByMonth by remember { mutableStateOf(false) }
    var selectedWorkerId by remember { mutableStateOf<Long?>(null) }
    var workerDropdownOpen by remember { mutableStateOf(false) }

    var showExportDialog by remember { mutableStateOf(false) }
    var showCreate by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Advance?>(null) }
    var deleteCandidate by remember { mutableStateOf<Advance?>(null) }

    val workersList = state.allKnownWorkersForLookup

    val filtered = remember(state.advances, filterByMonth, selectedMonth, selectedWorkerId) {
        state.advances
            .filter { adv ->
                if (!filterByMonth) true
                else {
                    val d = DateUtils.parseRuDate(adv.date)
                    d != null && d.year == selectedMonth.year && d.monthValue == selectedMonth.monthValue
                }
            }
            .filter { adv -> selectedWorkerId == null || adv.workerId == selectedWorkerId }
            .sortedWith(
                compareByDescending<Advance> { DateUtils.parseRuDate(it.date) ?: LocalDate.MIN }
                    .thenByDescending { it.id }
            )
    }

    val totalSum = filtered.sumOf { it.amount }

    Column(modifier = Modifier.fillMaxSize().padding(20.dp)) {
        ScreenHeader(
            title = "Авансы и выплаты",
            subtitle = "Учёт выданных авансов в zł",
            actions = {
                OutlinedButton(
                    enabled = !state.isBusy,
                    onClick = { showExportDialog = true }
                ) {
                    Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Экспорт / Диск")
                }
                Button(onClick = { showCreate = true }) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Добавить аванс")
                }
            }
        )

        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterChip(
                selected = filterByMonth,
                onClick = { filterByMonth = !filterByMonth },
                label = { Text("За ${DateUtils.formatMonthTitle(selectedMonth)}") }
            )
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
            Spacer(Modifier.weight(1f))
            StatBadge("Записей", filtered.size.toString(), AppColors.Primary)
            StatBadge("Сумма", DateUtils.formatMoney(totalSum), AppColors.Warning)
        }

        SectionCard(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFFF0F4F8))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Дата", Modifier.width(105.dp), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Text("Сотрудник", Modifier.weight(1.4f), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Text("Сумма", Modifier.width(110.dp), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Text("Способ", Modifier.width(115.dp), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Text("Комментарий", Modifier.weight(1f), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.width(84.dp))
                }
                HorizontalDivider(color = AppColors.Border)

                if (filtered.isEmpty()) {
                    Text(
                        text = "Записей авансов нет",
                        color = AppColors.TextSecondary,
                        modifier = Modifier.padding(24.dp)
                    )
                } else {
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        items(filtered, key = { it.id }) { adv ->
                            val resolvedName = adv.workerName.ifBlank {
                                workersList.firstOrNull { it.id == adv.workerId }?.fullName ?: "ID #${adv.workerId}"
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(adv.date, Modifier.width(105.dp), fontSize = 13.sp)
                                Text(resolvedName, Modifier.weight(1.4f), fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                Text(
                                    DateUtils.formatMoney(adv.amount, adv.currency),
                                    Modifier.width(110.dp),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = AppColors.Warning
                                )
                                Text(adv.paymentMethod, Modifier.width(115.dp), fontSize = 12.sp, color = AppColors.TextSecondary)
                                Text(adv.comment, Modifier.weight(1f), fontSize = 12.sp, color = AppColors.TextSecondary)
                                Row(Modifier.width(84.dp), horizontalArrangement = Arrangement.End) {
                                    IconButton(onClick = { editing = adv }, modifier = Modifier.size(34.dp)) {
                                        Icon(Icons.Default.Edit, contentDescription = "Редактировать", tint = AppColors.Primary, modifier = Modifier.size(18.dp))
                                    }
                                    IconButton(onClick = { deleteCandidate = adv }, modifier = Modifier.size(34.dp)) {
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

    if (showExportDialog) {
        AdvancesExportDialog(
            state = state,
            workers = workersList,
            initialFilterByMonth = filterByMonth,
            initialMonth = selectedMonth,
            initialWorkerId = selectedWorkerId,
            onDismiss = { showExportDialog = false }
        )
    }

    if (showCreate) {
        val defaultWorker = workersList.firstOrNull { it.id == selectedWorkerId } ?: workersList.firstOrNull()
        AdvanceEditDialog(
            workers = workersList,
            initial = Advance(
                id = System.currentTimeMillis(),
                workerId = defaultWorker?.id ?: 0L,
                workerName = defaultWorker?.fullName ?: "",
                date = DateUtils.todayRu(),
                amount = 700.0,
                currency = "zł",
                comment = "Аванс",
                paymentMethod = "Наличные"
            ),
            isNew = true,
            onSave = {
                state.saveAdvance(it)
                showCreate = false
            },
            onDismiss = { showCreate = false }
        )
    }

    editing?.let { item ->
        AdvanceEditDialog(
            workers = workersList,
            initial = item,
            isNew = false,
            onSave = {
                state.saveAdvance(it)
                editing = null
            },
            onDismiss = { editing = null }
        )
    }

    deleteCandidate?.let { item ->
        ConfirmDialog(
            title = "Удалить аванс?",
            message = "Удалить запись от ${item.date} на сумму ${DateUtils.formatMoney(item.amount, item.currency)} (${item.workerName})?",
            confirmText = "Удалить",
            isDestructive = true,
            onConfirm = {
                state.deleteAdvance(item)
                deleteCandidate = null
            },
            onDismiss = { deleteCandidate = null }
        )
    }
}

@Composable
private fun AdvanceEditDialog(
    workers: List<WorkerDisplay>,
    initial: Advance,
    isNew: Boolean,
    onSave: (Advance) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedWorkerId by remember { mutableStateOf(initial.workerId) }
    var workerDropdownOpen by remember { mutableStateOf(false) }
    var date by remember { mutableStateOf(initial.date) }
    var amount by remember { mutableStateOf(DateUtils.formatHours(initial.amount)) }
    var currency by remember { mutableStateOf(initial.currency) }
    var method by remember { mutableStateOf(initial.paymentMethod) }
    var comment by remember { mutableStateOf(initial.comment) }
    var error by remember { mutableStateOf<String?>(null) }

    val selectedWorker = workers.firstOrNull { it.id == selectedWorkerId }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isNew) "Новый аванс" else "Редактировать аванс", fontWeight = FontWeight.SemiBold) },
        text = {
            Column(modifier = Modifier.width(400.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Box {
                    OutlinedButton(
                        onClick = { workerDropdownOpen = true },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(selectedWorker?.fullName ?: initial.workerName.ifBlank { "Выберите сотрудника" })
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
                        value = date,
                        onValueChange = { date = it; error = null },
                        label = { Text("Дата (ДД.ММ.ГГГГ)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = amount,
                        onValueChange = { amount = it; error = null },
                        label = { Text("Сумма") },
                        singleLine = true,
                        modifier = Modifier.width(110.dp)
                    )
                    OutlinedTextField(
                        value = currency,
                        onValueChange = { currency = it },
                        label = { Text("Валюта") },
                        singleLine = true,
                        modifier = Modifier.width(75.dp)
                    )
                }
                OutlinedTextField(
                    value = method,
                    onValueChange = { method = it },
                    label = { Text("Способ оплаты") },
                    placeholder = { Text("Наличные / Перевод") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = comment,
                    onValueChange = { comment = it },
                    label = { Text("Комментарий") },
                    singleLine = true,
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
                    val workerId = selectedWorker?.id ?: initial.workerId
                    if (workerId == 0L) {
                        error = "Выберите сотрудника"
                        return@Button
                    }
                    if (DateUtils.parseRuDate(date) == null) {
                        error = "Формат даты: ДД.ММ.ГГГГ"
                        return@Button
                    }
                    val amountVal = DateUtils.parseFlexibleDouble(amount)
                    if (amountVal == null || amountVal <= 0.0) {
                        error = "Укажите корректную сумму"
                        return@Button
                    }
                    onSave(
                        initial.copy(
                            workerId = workerId,
                            workerName = selectedWorker?.fullName ?: initial.workerName,
                            date = date.trim(),
                            amount = amountVal,
                            currency = currency.trim().ifBlank { "zł" },
                            paymentMethod = method.trim().ifBlank { "Наличные" },
                            comment = comment.trim()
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

@Composable
private fun AdvancesExportDialog(
    state: AppState,
    workers: List<WorkerDisplay>,
    initialFilterByMonth: Boolean,
    initialMonth: YearMonth,
    initialWorkerId: Long?,
    onDismiss: () -> Unit
) {
    var useMonthFilter by remember { mutableStateOf(initialFilterByMonth) }
    var chosenMonth by remember { mutableStateOf(initialMonth) }
    var useWorkerFilter by remember { mutableStateOf(initialWorkerId != null) }
    var selectedWorkerIds by remember {
        mutableStateOf(if (initialWorkerId != null) setOf(initialWorkerId) else workers.map { it.id }.toSet())
    }

    val availableMonths = remember(state.advances) {
        state.advances
            .mapNotNull { DateUtils.parseRuDate(it.date)?.let { d -> YearMonth.of(d.year, d.monthValue) } }
            .distinct()
            .sortedDescending()
    }

    val filteredForExport = remember(state.advances, useMonthFilter, chosenMonth, useWorkerFilter, selectedWorkerIds) {
        state.advances
            .filter { adv ->
                if (!useMonthFilter) true
                else {
                    val d = DateUtils.parseRuDate(adv.date)
                    d != null && d.year == chosenMonth.year && d.monthValue == chosenMonth.monthValue
                }
            }
            .filter { adv ->
                if (!useWorkerFilter) true else adv.workerId in selectedWorkerIds
            }
    }

    val totalAmount = filteredForExport.sumOf { it.amount }
    val selectedWorkerNames = remember(workers, useWorkerFilter, selectedWorkerIds) {
        if (!useWorkerFilter) emptyList()
        else workers.filter { it.id in selectedWorkerIds }.map { it.fullName }
    }
    val periodLabel = if (useMonthFilter) DateUtils.formatMonthTitle(chosenMonth) else "Все месяцы"
    val workerLabel = when {
        !useWorkerFilter || selectedWorkerNames.size == workers.size -> "Все сотрудники"
        selectedWorkerNames.isEmpty() -> "Не выбраны"
        selectedWorkerNames.size <= 3 -> selectedWorkerNames.joinToString(", ")
        else -> "${selectedWorkerNames.take(2).joinToString(", ")} и ещё ${selectedWorkerNames.size - 2}"
    }
    val fileName = ExcelManager.advancesFileName(
        yearMonth = if (useMonthFilter) chosenMonth else null,
        selectedWorkerNames = if (useWorkerFilter && selectedWorkerNames.size < workers.size) selectedWorkerNames else emptyList()
    )
    val canExport = filteredForExport.isNotEmpty() && (!useWorkerFilter || selectedWorkerIds.isNotEmpty())
    val driveConnected = state.driveAccountLabel != null

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text("Выгрузка авансов в Excel (.xlsx)", fontWeight = FontWeight.SemiBold)
        },
        text = {
            Column(
                modifier = Modifier.width(460.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Period selection
                Text("1. Выбор периода", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = AppColors.TextPrimary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    FilterChip(
                        selected = !useMonthFilter,
                        onClick = { useMonthFilter = false },
                        label = { Text("Все месяцы") }
                    )
                    FilterChip(
                        selected = useMonthFilter,
                        onClick = { useMonthFilter = true },
                        label = { Text("Конкретный месяц") }
                    )
                }
                if (useMonthFilter) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = AppColors.Surface
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = { chosenMonth = chosenMonth.minusMonths(1) }) {
                                    Icon(Icons.Default.ChevronLeft, contentDescription = "Предыдущий месяц")
                                }
                                Text(
                                    text = DateUtils.formatMonthTitle(chosenMonth),
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.sp,
                                    modifier = Modifier.width(128.dp),
                                    textAlign = TextAlign.Center
                                )
                                IconButton(onClick = { chosenMonth = chosenMonth.plusMonths(1) }) {
                                    Icon(Icons.Default.ChevronRight, contentDescription = "Следующий месяц")
                                }
                            }
                        }
                    }
                    if (availableMonths.isNotEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            availableMonths.take(4).forEach { ym ->
                                FilterChip(
                                    selected = chosenMonth == ym,
                                    onClick = { chosenMonth = ym },
                                    label = { Text(DateUtils.formatMonthTitle(ym), fontSize = 11.sp) }
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(color = AppColors.Border)

                // Worker selection
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("2. Выбор работников", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = AppColors.TextPrimary)
                    if (useWorkerFilter) {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(onClick = { selectedWorkerIds = workers.map { it.id }.toSet() }) {
                                Text("Всех", fontSize = 11.sp)
                            }
                            TextButton(onClick = { selectedWorkerIds = emptySet() }) {
                                Text("Снять", fontSize = 11.sp)
                            }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !useWorkerFilter,
                        onClick = { useWorkerFilter = false },
                        label = { Text("Все сотрудники") }
                    )
                    FilterChip(
                        selected = useWorkerFilter,
                        onClick = {
                            useWorkerFilter = true
                            if (selectedWorkerIds.isEmpty()) {
                                selectedWorkerIds = workers.map { it.id }.toSet()
                            }
                        },
                        label = { Text("Выбрать (${selectedWorkerIds.size}/${workers.size})") }
                    )
                }

                if (useWorkerFilter) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 170.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        workers.forEach { w ->
                            val checked = w.id in selectedWorkerIds
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = { isChecked ->
                                        selectedWorkerIds = if (isChecked) {
                                            selectedWorkerIds + w.id
                                        } else {
                                            selectedWorkerIds - w.id
                                        }
                                    }
                                )
                                Text(
                                    text = if (w.isArchivedPlaceholder) "${w.fullName} (архив)" else w.fullName,
                                    fontSize = 13.sp,
                                    color = if (w.isArchivedPlaceholder) AppColors.TextSecondary else AppColors.TextPrimary
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(color = AppColors.Border)

                // Live summary preview
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp),
                    color = Color(0xFFF0F4F8)
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = "Записей: ${filteredForExport.size}   •   Сумма: ${DateUtils.formatMoney(totalAmount)}",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (filteredForExport.isNotEmpty()) AppColors.Primary else AppColors.Danger
                        )
                        Text(
                            text = "Файл: $fileName",
                            fontSize = 11.sp,
                            color = AppColors.TextSecondary
                        )
                        if (!driveConnected) {
                            Text(
                                text = "Для выгрузки на Google Диск войдите в разделе «Диск и бэкап».",
                                fontSize = 11.sp,
                                color = AppColors.Warning
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    enabled = canExport && !state.isBusy,
                    onClick = {
                        FileDialogs.saveExcelFile(fileName, "Сохранить авансы в Excel")?.let { target ->
                            state.exportAdvancesExcelLocal(target, filteredForExport, periodLabel, workerLabel)
                            onDismiss()
                        }
                    }
                ) {
                    Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("На ПК")
                }
                Button(
                    enabled = canExport && driveConnected && !state.isBusy,
                    colors = ButtonDefaults.buttonColors(containerColor = AppColors.Accent),
                    onClick = {
                        state.uploadAdvancesExcelToDrive(fileName, filteredForExport, periodLabel, workerLabel)
                        onDismiss()
                    }
                ) {
                    Icon(Icons.Default.CloudUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("На Google Диск")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Закрыть") }
        }
    )
}
