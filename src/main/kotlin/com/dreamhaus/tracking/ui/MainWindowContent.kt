package com.dreamhaus.tracking.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.AttachMoney
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Group
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import javax.imageio.ImageIO
import com.dreamhaus.tracking.data.DateUtils
import com.dreamhaus.tracking.ui.screens.AdvancesScreen
import com.dreamhaus.tracking.ui.screens.RatesScreen
import com.dreamhaus.tracking.ui.screens.SyncAndSettingsScreen
import com.dreamhaus.tracking.ui.screens.TimesheetScreen
import com.dreamhaus.tracking.ui.screens.WorkersScreen

@Composable
fun MainWindowContent(state: AppState) {
    Row(modifier = Modifier.fillMaxSize().background(AppColors.Background)) {
        // Left Sidebar
        Column(
            modifier = Modifier
                .width(220.dp)
                .fillMaxHeight()
                .background(AppColors.Sidebar)
                .padding(vertical = 18.dp, horizontal = 12.dp)
        ) {
            val logoBitmap = remember {
                Thread.currentThread().contextClassLoader
                    ?.getResourceAsStream("dreamhaus_icon.png")
                    ?.use { ImageIO.read(it).toComposeImageBitmap() }
            }
            Row(
                modifier = Modifier.padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (logoBitmap != null) {
                    Image(
                        bitmap = logoBitmap,
                        contentDescription = "DreamHaus logo",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(38.dp).clip(RoundedCornerShape(8.dp))
                    )
                }
                Column {
                    Text(
                        text = state.settings.companyName.ifBlank { "DreamHaus" },
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    Text(
                        text = state.settings.responsiblePerson.ifBlank { "Учёт рабочих" },
                        fontSize = 11.sp,
                        color = AppColors.SidebarText.copy(alpha = 0.75f)
                    )
                }
            }

            Spacer(Modifier.height(20.dp))

            SidebarItem(NavSection.TIMESHEET, Icons.Default.CalendarMonth, state)
            SidebarItem(NavSection.WORKERS, Icons.Default.Group, state)
            SidebarItem(NavSection.ADVANCES, Icons.Default.AttachMoney, state)
            SidebarItem(NavSection.RATES, Icons.AutoMirrored.Filled.TrendingUp, state)
            SidebarItem(NavSection.SYNC, Icons.Default.CloudSync, state)

            Spacer(Modifier.weight(1f))

            HorizontalDivider(color = Color.White.copy(alpha = 0.12f))
            Spacer(Modifier.height(10.dp))
            Text(
                text = "Формат: JSON v${state.settings.backupVersion}",
                fontSize = 11.sp,
                color = AppColors.SidebarText.copy(alpha = 0.7f),
                modifier = Modifier.padding(horizontal = 8.dp)
            )
            Text(
                text = "Диск: ${if (state.driveAccountLabel != null) "подключён" else "не подключён"}",
                fontSize = 11.sp,
                color = if (state.driveAccountLabel != null) Color(0xFF81E6A6) else AppColors.SidebarText.copy(alpha = 0.6f),
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
            )
            if (state.isBusy) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        strokeWidth = 2.dp,
                        color = Color.White
                    )
                    Text("Выполняется...", fontSize = 11.sp, color = Color.White)
                }
            }
        }

        // Main Area
        Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
            state.statusMessage?.let { msg ->
                Surface(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
                    shape = RoundedCornerShape(8.dp),
                    color = if (state.isStatusError) AppColors.SickBg else AppColors.HoursCellBg
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = msg,
                            fontSize = 13.sp,
                            color = if (state.isStatusError) AppColors.SickText else AppColors.HoursCellText,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { state.clearStatus() }, modifier = Modifier.size(24.dp)) {
                            Icon(
                                Icons.Default.Close,
                                contentDescription = "Закрыть",
                                tint = if (state.isStatusError) AppColors.SickText else AppColors.HoursCellText,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when (state.currentSection) {
                    NavSection.TIMESHEET -> TimesheetScreen(state)
                    NavSection.WORKERS -> WorkersScreen(state)
                    NavSection.ADVANCES -> AdvancesScreen(state)
                    NavSection.RATES -> RatesScreen(state)
                    NavSection.SYNC -> SyncAndSettingsScreen(state)
                }
            }
        }
    }

    state.pendingOverwriteConflict?.let { conflict ->
        val remoteTs = conflict.remoteInfo.backupTimestamp ?: conflict.remoteInfo.modifiedTimeMs
        ConfirmDialog(
            title = "На Google Диске более свежий дамп",
            message = "Локальная дата: ${DateUtils.formatTimestamp(conflict.localTimestamp)}\n" +
                "На Google Диске: ${DateUtils.formatTimestamp(remoteTs)}\n\n" +
                "Перезаписать файл «${conflict.remoteInfo.fileName}» в облаке локальными данными?",
            confirmText = "Перезаписать",
            cancelText = "Отмена",
            isDestructive = true,
            onConfirm = { state.confirmForceUploadToDrive() },
            onDismiss = { state.pendingOverwriteConflict = null }
        )
    }
}

@Composable
private fun SidebarItem(
    section: NavSection,
    icon: ImageVector,
    state: AppState
) {
    val active = state.currentSection == section
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
            .background(
                color = if (active) AppColors.SidebarItemActive else Color.Transparent,
                shape = RoundedCornerShape(8.dp)
            )
            .clickable { state.currentSection = section }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (active) Color.White else AppColors.SidebarText.copy(alpha = 0.8f),
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = section.title,
            fontSize = 13.sp,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
            color = if (active) Color.White else AppColors.SidebarText
        )
    }
}
