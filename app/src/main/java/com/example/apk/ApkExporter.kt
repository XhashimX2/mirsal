package com.example.apk

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import com.example.data.repo.ChatRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

data class ApkInfo(
    val appName: String,
    val versionName: String,
    val versionCode: Long,
    val sizeBytes: Long,
    val sourcePath: String,
    val suggestedFileName: String
)

class ApkExporter(private val context: Context) {

    fun getApkInfo(): ApkInfo {
        val appInfo = context.applicationInfo
        val sourceFile = File(appInfo.sourceDir)
        val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageInfo(
                context.packageName,
                PackageManager.PackageInfoFlags.of(0)
            )
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, 0)
        }
        val versionName = pkgInfo.versionName ?: "1.0"
        val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pkgInfo.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            pkgInfo.versionCode.toLong()
        }
        return ApkInfo(
            appName = "Fast",
            versionName = versionName,
            versionCode = versionCode,
            sizeBytes = sourceFile.length(),
            sourcePath = sourceFile.absolutePath,
            suggestedFileName = "Fast_v${versionName}.apk"
        )
    }

    suspend fun exportApkToUri(destinationUri: Uri): Result<Long> = withContext(Dispatchers.IO) {
        runCatching {
            val info = getApkInfo()
            val src = File(info.sourcePath)
            if (!src.exists()) error("تعذر العثور على ملف التطبيق المصدر")
            var written = 0L
            context.contentResolver.openOutputStream(destinationUri)?.use { out ->
                FileInputStream(src).use { input ->
                    written = ChatRepository.copyStreamFast(input, out)
                }
            } ?: error("تعذر الكتابة إلى المسار المحدد")
            written
        }
    }

    suspend fun prepareShareableApkFile(): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val info = getApkInfo()
            val src = File(info.sourcePath)
            val shareDir = File(context.cacheDir, "shared_apk").apply { mkdirs() }
            val dest = File(shareDir, info.suggestedFileName)
            if (!dest.exists() || dest.length() != src.length()) {
                FileInputStream(src).use { input ->
                    FileOutputStream(dest).use { output ->
                        ChatRepository.copyStreamFast(input, output)
                    }
                }
            }
            dest
        }
    }

    fun buildShareApkIntent(apkFile: File): Intent {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile
        )
        return Intent(Intent.ACTION_SEND).apply {
            type = "application/vnd.android.package-archive"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "Fast Messenger APK Installer")
            putExtra(Intent.EXTRA_TEXT, "Install Fast on your Android phone for instant cloud sync and high-speed local transfers.")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun buildOpenFileIntent(file: File, mimeType: String): Intent {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun buildShareFileIntent(file: File, mimeType: String): Intent {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        return Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }
}
