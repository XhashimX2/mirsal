package com.example.apk

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class DesktopAppExporter(private val context: Context) {

    companion object {
        const val ZIP_FILE_NAME = "Mirsal-PC-Python.zip"
        const val SCRIPT_FILE_NAME = "mirsal_desktop.py"
        private val ASSET_FILES = listOf(
            "mirsal_pc/mirsal_desktop.py" to "Mirsal-PC/mirsal_desktop.py",
            "mirsal_pc/run_mirsal_pc.bat" to "Mirsal-PC/run_mirsal_pc.bat",
            "mirsal_pc/README.md" to "Mirsal-PC/README.md"
        )
    }

    suspend fun exportPythonBundleZipToUri(destinationUri: Uri): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.openOutputStream(destinationUri)?.use { out ->
                ZipOutputStream(out).use { zos ->
                    ASSET_FILES.forEach { (assetPath, zipEntryPath) ->
                        zos.putNextEntry(ZipEntry(zipEntryPath))
                        context.assets.open(assetPath).use { input ->
                            input.copyTo(zos)
                        }
                        zos.closeEntry()
                    }
                }
            } ?: error("تعذر الحفظ في المسار المحدد")
        }
    }

    suspend fun exportPythonScriptToUri(destinationUri: Uri): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.openOutputStream(destinationUri)?.use { out ->
                context.assets.open("mirsal_pc/mirsal_desktop.py").use { input ->
                    input.copyTo(out)
                }
                out.flush()
            } ?: error("تعذر الحفظ في المسار المحدد")
        }
    }

    suspend fun buildShareBundleIntent(): Result<Intent> = withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(context.cacheDir, "shared_pc_app").apply { mkdirs() }
            val zipFile = File(dir, ZIP_FILE_NAME)
            FileOutputStream(zipFile).use { fos ->
                ZipOutputStream(fos).use { zos ->
                    ASSET_FILES.forEach { (assetPath, zipEntryPath) ->
                        zos.putNextEntry(ZipEntry(zipEntryPath))
                        context.assets.open(assetPath).use { input ->
                            input.copyTo(zos)
                        }
                        zos.closeEntry()
                    }
                }
            }
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                zipFile
            )
            Intent(Intent.ACTION_SEND).apply {
                type = "application/zip"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "تطبيق مرسال للكمبيوتر (Python + SQLite)")
                putExtra(Intent.EXTRA_TEXT, "فك الضغط وشغّل mirsal_desktop.py للتواصل المباشر مع الهاتف.")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
    }
}
