package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalObsidianPalette
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object TextFileHelper {

    private val PREVIEWABLE_EXTENSIONS = setOf(
        "txt", "md", "markdown", "json", "jsonl", "csv", "tsv", "xml",
        "yaml", "yml", "log", "py", "kt", "kts", "java", "js", "jsx",
        "ts", "tsx", "html", "htm", "css", "scss", "sh", "bash", "bat",
        "cmd", "ps1", "ini", "conf", "cfg", "toml", "sql", "gradle",
        "properties", "c", "cc", "cpp", "h", "hpp", "rs", "go", "rb",
        "php", "swift", "dart", "env", "gitignore", "dockerfile", "rtf"
    )

    private val MARKDOWN_EXTENSIONS = setOf("md", "markdown")
    private val JSON_EXTENSIONS = setOf("json", "jsonl")
    private val CODE_EXTENSIONS = setOf(
        "py", "kt", "kts", "java", "js", "jsx", "ts", "tsx", "html", "htm",
        "css", "scss", "sh", "bash", "bat", "cmd", "ps1", "xml", "yaml",
        "yml", "toml", "sql", "gradle", "properties", "c", "cc", "cpp",
        "h", "hpp", "rs", "go", "rb", "php", "swift", "dart"
    )

    fun extensionOf(fileName: String?): String =
        fileName?.substringAfterLast('.', "")?.lowercase(Locale.US).orEmpty()

    fun isPreviewableTextFile(fileName: String?, mimeType: String?): Boolean {
        val ext = extensionOf(fileName)
        if (ext in PREVIEWABLE_EXTENSIONS) return true
        val mime = mimeType?.lowercase(Locale.US).orEmpty()
        if (mime.startsWith("text/")) return true
        if (mime == "application/json" ||
            mime == "application/xml" ||
            mime == "application/javascript" ||
            mime == "application/x-sh" ||
            mime == "application/x-shellscript" ||
            mime.endsWith("+json") ||
            mime.endsWith("+xml")
        ) {
            return true
        }
        return false
    }

    fun isMarkdownFile(fileName: String?, mimeType: String?): Boolean {
        val ext = extensionOf(fileName)
        return ext in MARKDOWN_EXTENSIONS || mimeType.equals("text/markdown", ignoreCase = true)
    }

    fun isJsonFile(fileName: String?, mimeType: String?): Boolean {
        val ext = extensionOf(fileName)
        return ext in JSON_EXTENSIONS ||
            mimeType.equals("application/json", ignoreCase = true) ||
            mimeType?.lowercase(Locale.US)?.endsWith("+json") == true
    }

    fun isCodeOrStructuredFile(fileName: String?, mimeType: String?): Boolean {
        val ext = extensionOf(fileName)
        return ext in CODE_EXTENSIONS || isJsonFile(fileName, mimeType)
    }

    fun fileBadgeLabel(fileName: String?, mimeType: String?): String {
        val ext = extensionOf(fileName)
        return when {
            isMarkdownFile(fileName, mimeType) -> "MARKDOWN"
            isJsonFile(fileName, mimeType) -> "JSON"
            ext.isNotBlank() -> ext.uppercase(Locale.US)
            else -> "TEXT"
        }
    }

    fun formatJsonPretty(raw: String): Pair<String, Boolean> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return "" to false
        return try {
            when {
                trimmed.startsWith("{") -> JSONObject(trimmed).toString(2) to true
                trimmed.startsWith("[") -> JSONArray(trimmed).toString(2) to true
                else -> raw to false
            }
        } catch (_: Exception) {
            raw to false
        }
    }

    fun detectSuggestedExtension(text: String): String {
        val trimmed = text.trim()
        if ((trimmed.startsWith("{") && trimmed.endsWith("}")) ||
            (trimmed.startsWith("[") && trimmed.endsWith("]"))
        ) {
            if (formatJsonPretty(trimmed).second) return "json"
        }
        val lines = trimmed.lines()
        val hasMdMarker = lines.any { line ->
            line.startsWith("# ") ||
                line.startsWith("## ") ||
                line.startsWith("### ") ||
                line.startsWith("```") ||
                line.startsWith("- ") ||
                line.startsWith("* ")
        } || trimmed.contains("**")
        return if (hasMdMarker) "md" else "txt"
    }

    fun suggestedFileNameForText(text: String, nowMs: Long = System.currentTimeMillis()): String {
        val ext = detectSuggestedExtension(text)
        val stamp = SimpleDateFormat("HHmmss", Locale.US).format(Date(nowMs))
        return "message_$stamp.$ext"
    }

    fun mimeForExtension(ext: String): String = when (ext.lowercase(Locale.US).trimStart('.')) {
        "md", "markdown" -> "text/markdown"
        "json" -> "application/json"
        "csv" -> "text/csv"
        "xml" -> "application/xml"
        else -> "text/plain"
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TextFileViewerDialog(
    fileName: String,
    mimeType: String?,
    content: String,
    onDismiss: () -> Unit,
    onSaveToDownloads: (() -> Unit)? = null,
    onShare: (() -> Unit)? = null,
    onMessageToast: (String) -> Unit
) {
    val context = LocalContext.current
    val palette = LocalObsidianPalette.current

    val isMarkdown = remember(fileName, mimeType) { TextFileHelper.isMarkdownFile(fileName, mimeType) }
    val isJson = remember(fileName, mimeType) { TextFileHelper.isJsonFile(fileName, mimeType) }
    val isCode = remember(fileName, mimeType) { TextFileHelper.isCodeOrStructuredFile(fileName, mimeType) }
    val badge = remember(fileName, mimeType) { TextFileHelper.fileBadgeLabel(fileName, mimeType) }

    val (prettyJson, jsonValid) = remember(content, isJson) {
        if (isJson) TextFileHelper.formatJsonPretty(content) else content to false
    }

    var formattedMode by remember(fileName, content) { mutableStateOf(true) }
    var wrapLines by remember(fileName) { mutableStateOf(!isJson && !isCode) }

    val activeCopyContent = when {
        isJson && formattedMode && jsonValid -> prettyJson
        else -> content
    }

    val lineCount = remember(content) {
        if (content.isEmpty()) 0 else content.count { it == '\n' } + 1
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Scaffold(
            containerColor = palette.canvas,
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = palette.bar,
                        titleContentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    navigationIcon = {
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("text_viewer_close_button")
                        ) {
                            Icon(Icons.Filled.Close, contentDescription = "Close viewer")
                        }
                    },
                    title = {
                        Column {
                            Text(
                                text = fileName,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "$badge • $lineCount lines • ${content.length} chars",
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.accent,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = {
                                copyTextToClipboard(context, fileName, activeCopyContent)
                                onMessageToast("Copied $fileName content")
                            },
                            modifier = Modifier.testTag("text_viewer_copy_button")
                        ) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = "Copy all text")
                        }
                        if (onSaveToDownloads != null) {
                            IconButton(
                                onClick = onSaveToDownloads,
                                modifier = Modifier.testTag("text_viewer_save_button")
                            ) {
                                Icon(Icons.Filled.Download, contentDescription = "Save to Downloads")
                            }
                        }
                        if (onShare != null) {
                            IconButton(
                                onClick = onShare,
                                modifier = Modifier.testTag("text_viewer_share_button")
                            ) {
                                Icon(Icons.Filled.Share, contentDescription = "Share file")
                            }
                        }
                    }
                )
            }
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(palette.bar.copy(alpha = 0.72f))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (isMarkdown || isJson) {
                        FilterChip(
                            selected = formattedMode,
                            onClick = { formattedMode = true },
                            label = {
                                Text(if (isMarkdown) "Formatted" else if (jsonValid) "Pretty JSON" else "Formatted")
                            }
                        )
                        FilterChip(
                            selected = !formattedMode,
                            onClick = { formattedMode = false },
                            label = { Text("Raw Text") }
                        )
                    }
                    if (!isMarkdown || !formattedMode) {
                        FilterChip(
                            selected = wrapLines,
                            onClick = { wrapLines = !wrapLines },
                            label = { Text("Wrap") }
                        )
                    }
                }

                HorizontalDivider(color = palette.divider)

                val vScroll = rememberScrollState()
                val hScroll = rememberScrollState()

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(14.dp)
                ) {
                    Surface(
                        color = if ((isCode || (isMarkdown && !formattedMode)) && !isMarkdown) palette.codeBg else palette.surfaceVariant,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, palette.divider),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        SelectionContainer {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(vScroll)
                                    .padding(14.dp)
                            ) {
                                when {
                                    isMarkdown && formattedMode -> {
                                        MarkdownMessageView(
                                            text = content,
                                            textColor = MaterialTheme.colorScheme.onSurface,
                                            onMessageToast = onMessageToast
                                        )
                                    }

                                    isJson || isCode || !formattedMode -> {
                                        val shownText = if (isJson && formattedMode && jsonValid) prettyJson else content
                                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                            val textModifier = if (wrapLines) {
                                                Modifier.fillMaxWidth()
                                            } else {
                                                Modifier
                                                    .fillMaxWidth()
                                                    .horizontalScroll(hScroll)
                                            }
                                            Text(
                                                text = shownText.ifEmpty { "(Empty file)" },
                                                style = TextStyle(
                                                    fontFamily = JetBrainsMonoFamily,
                                                    fontSize = 13.sp,
                                                    lineHeight = 20.sp,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    textDirection = TextDirection.Ltr
                                                ),
                                                modifier = textModifier
                                            )
                                        }
                                    }

                                    else -> {
                                        val textModifier = if (wrapLines) {
                                            Modifier.fillMaxWidth()
                                        } else {
                                            Modifier
                                                .fillMaxWidth()
                                                .horizontalScroll(hScroll)
                                        }
                                        BidiText(
                                            text = content.ifEmpty { "(Empty file)" },
                                            style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 23.sp),
                                            color = MaterialTheme.colorScheme.onSurface,
                                            modifier = textModifier
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SendAsFileDialog(
    messageText: String,
    onDismiss: () -> Unit,
    onSendFile: (fileName: String, mimeType: String) -> Unit
) {
    val palette = LocalObsidianPalette.current
    val detectedExt = remember(messageText) { TextFileHelper.detectSuggestedExtension(messageText) }
    var selectedExt by remember(messageText) { mutableStateOf(detectedExt) }
    val initialBase = remember(messageText) {
        TextFileHelper.suggestedFileNameForText(messageText).substringBeforeLast('.')
    }
    var baseName by remember(messageText) { mutableStateOf(initialBase) }

    val fullName = "${baseName.trim().ifEmpty { "message" }}.$selectedExt"

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Filled.NoteAdd, contentDescription = null, tint = palette.accent) },
        title = { Text("Send Message as File") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Package your typed text (${messageText.length} chars) into a file attachment instead of a text message.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = baseName,
                    onValueChange = { baseName = it },
                    label = { Text("File name") },
                    suffix = { Text(".$selectedExt") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("txt", "md", "json").forEach { ext ->
                        FilterChip(
                            selected = selectedExt == ext,
                            onClick = { selectedExt = ext },
                            label = { Text(".${ext.uppercase(Locale.US)}") }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSendFile(fullName, TextFileHelper.mimeForExtension(selectedExt)) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = palette.accent,
                    contentColor = palette.onAccent
                ),
                modifier = Modifier.testTag("confirm_send_as_file_button")
            ) {
                Icon(Icons.Filled.Description, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Send $fullName")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun EditMessageDialog(
    initialText: String,
    senderLabel: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    val palette = LocalObsidianPalette.current
    var editedText by remember(initialText) { mutableStateOf(BidiTextHelper.stripBidiControls(initialText)) }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Filled.Edit, contentDescription = null, tint = palette.accent) },
        title = { Text("Edit Message") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Editing message from $senderLabel",
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.accent
                )
                OutlinedTextField(
                    value = editedText,
                    onValueChange = { editedText = it },
                    label = { Text("Message text") },
                    minLines = 3,
                    maxLines = 8,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("edit_message_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(editedText.trim()) },
                enabled = editedText.isNotBlank(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = palette.accent,
                    contentColor = palette.onAccent
                ),
                modifier = Modifier.testTag("save_edited_message_button")
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
