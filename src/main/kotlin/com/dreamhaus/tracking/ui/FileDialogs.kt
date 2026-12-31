package com.dreamhaus.tracking.ui

import java.awt.Desktop
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import javax.swing.JFileChooser
import javax.swing.filechooser.FileNameExtensionFilter

object FileDialogs {

    fun openJsonFile(title: String = "Выберите JSON-файл резервной копии"): File? {
        return try {
            val dialog = FileDialog(null as Frame?, title, FileDialog.LOAD).apply {
                file = "*.json"
                isVisible = true
            }
            val dir = dialog.directory ?: return null
            val name = dialog.file ?: return null
            File(dir, name)
        } catch (_: Throwable) {
            val chooser = JFileChooser().apply {
                dialogTitle = title
                fileFilter = FileNameExtensionFilter("JSON files (*.json)", "json")
            }
            if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) chooser.selectedFile else null
        }
    }

    fun saveJsonFile(
        defaultName: String = "dreamhaus_backup.json",
        title: String = "Сохранить JSON-дамп"
    ): File? {
        return try {
            val dialog = FileDialog(null as Frame?, title, FileDialog.SAVE).apply {
                file = defaultName
                isVisible = true
            }
            val dir = dialog.directory ?: return null
            val name = dialog.file ?: return null
            val target = File(dir, name)
            if (target.extension.equals("json", ignoreCase = true)) target else File(target.parentFile, "${target.name}.json")
        } catch (_: Throwable) {
            val chooser = JFileChooser().apply {
                dialogTitle = title
                selectedFile = File(defaultName)
                fileFilter = FileNameExtensionFilter("JSON files (*.json)", "json")
            }
            if (chooser.showSaveDialog(null) == JFileChooser.APPROVE_OPTION) {
                val target = chooser.selectedFile
                if (target.extension.equals("json", ignoreCase = true)) target else File(target.parentFile, "${target.name}.json")
            } else {
                null
            }
        }
    }

    fun openExcelFile(title: String = "Выберите Excel-файл (.xlsx)"): File? {
        return try {
            val dialog = FileDialog(null as Frame?, title, FileDialog.LOAD).apply {
                file = "*.xlsx"
                isVisible = true
            }
            val dir = dialog.directory ?: return null
            val name = dialog.file ?: return null
            File(dir, name)
        } catch (_: Throwable) {
            val chooser = JFileChooser().apply {
                dialogTitle = title
                fileFilter = FileNameExtensionFilter("Excel files (*.xlsx)", "xlsx")
            }
            if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) chooser.selectedFile else null
        }
    }

    fun saveExcelFile(
        defaultName: String,
        title: String = "Сохранить Excel-файл (.xlsx)"
    ): File? {
        return try {
            val dialog = FileDialog(null as Frame?, title, FileDialog.SAVE).apply {
                file = defaultName
                isVisible = true
            }
            val dir = dialog.directory ?: return null
            val name = dialog.file ?: return null
            val target = File(dir, name)
            if (target.extension.equals("xlsx", ignoreCase = true)) target else File(target.parentFile, "${target.name}.xlsx")
        } catch (_: Throwable) {
            val chooser = JFileChooser().apply {
                dialogTitle = title
                selectedFile = File(defaultName)
                fileFilter = FileNameExtensionFilter("Excel files (*.xlsx)", "xlsx")
            }
            if (chooser.showSaveDialog(null) == JFileChooser.APPROVE_OPTION) {
                val target = chooser.selectedFile
                if (target.extension.equals("xlsx", ignoreCase = true)) target else File(target.parentFile, "${target.name}.xlsx")
            } else {
                null
            }
        }
    }

    fun chooseFolder(title: String = "Выберите папку для сохранения Excel"): File? {
        val chooser = JFileChooser().apply {
            dialogTitle = title
            fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
        }
        return if (chooser.showSaveDialog(null) == JFileChooser.APPROVE_OPTION) chooser.selectedFile else null
    }

    fun openFolder(folder: File) {
        runCatching {
            if (!folder.exists()) folder.mkdirs()
            if (Desktop.isDesktopSupported()) {
                Desktop.getDesktop().open(folder)
            }
        }
    }
}
