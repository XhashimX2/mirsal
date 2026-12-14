package com.example.network

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

object VpnBypassScriptGenerator {

    fun windowsBatchFilename(): String = "Mirsal-VPN-Bypass.bat"
    fun unixShellFilename(): String = "Mirsal-VPN-Bypass.sh"

    fun generateWindowsBatch(port: Int): String = buildString {
        append("@echo off\r\n")
        append("chcp 65001 >nul\r\n")
        append("title Mirsal VPN Bypass Launcher\r\n")
        append("echo ============================================\r\n")
        append("echo   Mirsal - Local VPN Bypass (USB ADB Tunnel)\r\n")
        append("echo ============================================\r\n")
        append("echo.\r\n")
        append("set \"ADB_EXE=adb\"\r\n")
        append("where adb >nul 2>nul\r\n")
        append("if %errorlevel% neq 0 (\r\n")
        append("    if exist \"%LOCALAPPDATA%\\Android\\Sdk\\platform-tools\\adb.exe\" (\r\n")
        append("        set \"ADB_EXE=%LOCALAPPDATA%\\Android\\Sdk\\platform-tools\\adb.exe\"\r\n")
        append("    ) else if exist \"%USERPROFILE%\\platform-tools\\adb.exe\" (\r\n")
        append("        set \"ADB_EXE=%USERPROFILE%\\platform-tools\\adb.exe\"\r\n")
        append("    ) else if exist \"%~dp0adb.exe\" (\r\n")
        append("        set \"ADB_EXE=%~dp0adb.exe\"\r\n")
        append("    ) else (\r\n")
        append("        echo [!] ADB tool not found.\r\n")
        append("        echo Download Android Platform Tools and place adb.exe next to this file.\r\n")
        append("        pause\r\n")
        append("        exit /b 1\r\n")
        append("    )\r\n")
        append(")\r\n")
        append("echo [*] Connecting to phone over USB...\r\n")
        append("\"%ADB_EXE%\" start-server >nul 2>nul\r\n")
        append("\"%ADB_EXE%\" forward tcp:$port tcp:$port\r\n")
        append("if %errorlevel% neq 0 (\r\n")
        append("    echo [!] Failed to forward port $port. Make sure USB cable is connected and USB Debugging is enabled.\r\n")
        append("    pause\r\n")
        append("    exit /b 1\r\n")
        append(")\r\n")
        append("echo [OK] Tunnel ready! Opening http://127.0.0.1:$port in Chrome...\r\n")
        append("start \"\" chrome \"http://127.0.0.1:$port\" 2>nul || start \"\" \"http://127.0.0.1:$port\"\r\n")
        append("timeout /t 3 >nul\r\n")
    }

    fun generateUnixShell(port: Int): String = buildString {
        append("#!/usr/bin/env bash\n")
        append("set -e\n")
        append("echo \"=== Mirsal VPN Bypass (USB ADB Tunnel) ===\"\n")
        append("if ! command -v adb >/dev/null 2>&1; then\n")
        append("  echo \"Error: adb not found. Install android-platform-tools first.\"\n")
        append("  exit 1\n")
        append("fi\n")
        append("adb start-server >/dev/null 2>&1 || true\n")
        append("adb forward tcp:$port tcp:$port\n")
        append("URL=\"http://127.0.0.1:$port\"\n")
        append("echo \"Opening \$URL ...\"\n")
        append("if command -v google-chrome >/dev/null 2>&1; then\n")
        append("  google-chrome \"\$URL\" >/dev/null 2>&1 &\n")
        append("elif command -v open >/dev/null 2>&1; then\n")
        append("  open -a \"Google Chrome\" \"\$URL\" || open \"\$URL\"\n")
        append("elif command -v xdg-open >/dev/null 2>&1; then\n")
        append("  xdg-open \"\$URL\" >/dev/null 2>&1 &\n")
        append("else\n")
        append("  echo \"Open \$URL in your browser.\"\n")
        append("fi\n")
    }

    suspend fun saveScriptToUri(
        context: Context,
        uri: Uri,
        content: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(content.toByteArray(Charsets.UTF_8))
                out.flush()
            } ?: error("تعذر حفظ الملف في المسار المحدد")
        }
    }

    suspend fun buildShareScriptIntent(
        context: Context,
        fileName: String,
        content: String
    ): Result<Intent> = withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(context.cacheDir, "shared_scripts").apply { mkdirs() }
            val file = File(dir, fileName)
            file.writeText(content, Charsets.UTF_8)
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
            Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, fileName)
                putExtra(Intent.EXTRA_TEXT, "شغّل هذا الملف على الكمبيوتر لتجاوز الـ VPN وفتح مرسال فوراً عبر USB.")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
    }
}
