package com.example.ui.screens

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.R
import com.example.apk.ApkExporter
import com.example.data.db.ChatMessageEntity
import com.example.data.db.ChatSessionEntity
import com.example.data.db.MessageSender
import com.example.data.db.MessageType
import com.example.data.repo.ChatRepository
import com.example.ui.components.BidiText
import com.example.ui.components.BidiTextHelper
import com.example.ui.components.EditMessageDialog
import com.example.ui.components.MarkdownMessageView
import com.example.ui.components.SendAsFileDialog
import com.example.ui.components.SessionAvatar
import com.example.ui.components.TextFileHelper
import com.example.ui.components.TextFileViewerDialog
import com.example.ui.components.copyTextToClipboard
import com.example.ui.components.dayBucketKey
import com.example.ui.components.formatClockOnly
import com.example.ui.components.formatDayBanner
import com.example.ui.theme.LocalObsidianPalette
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatDetailScreen(
    session: ChatSessionEntity?,
    messages: List<ChatMessageEntity>,
    markdownEnabled: Boolean,
    apkExporter: ApkExporter,
    onBack: () -> Unit,
    onSendText: (String) -> Unit,
    onSendTextAsFile: (text: String, fileName: String, mimeType: String) -> Unit,
    onSendUri: (android.net.Uri) -> Unit,
    onSendSelfApk: () -> Unit,
    onEditMessage: (ChatMessageEntity, String) -> Unit,
    onSaveToDownloads: (ChatMessageEntity) -> Unit,
    onDeleteMessage: (ChatMessageEntity) -> Unit,
    onClearHistory: () -> Unit,
    onShowToast: (String) -> Unit
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val palette = LocalObsidianPalette.current
    var inputText by remember { mutableStateOf("") }
    var showAttachSheet by remember { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showClearConfirm by remember { mutableStateOf(false) }
    var showSendAsFileDialog by remember { mutableStateOf(false) }
    var editingMessage by remember { mutableStateOf<ChatMessageEntity?>(null) }
    var previewImageMessage by remember { mutableStateOf<ChatMessageEntity?>(null) }
    var viewingTextFileMessage by remember { mutableStateOf<ChatMessageEntity?>(null) }

    val listState = rememberLazyListState()

    val singleMediaLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri -> uri?.let(onSendUri) }

    val multiMediaLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(10)
    ) { uris -> uris.forEach(onSendUri) }

    val documentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris -> uris.forEach(onSendUri) }

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.size - 1)
        }
    }

    Scaffold(
        containerColor = palette.canvas,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = palette.bar,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                ),
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("chat_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (session != null) {
                            SessionAvatar(
                                sessionId = session.id,
                                transportMode = session.transportMode,
                                size = 38.dp
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                        }
                        Column {
                            BidiText(
                                text = session?.title ?: "Local Session",
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = session?.subtitle ?: "Offline local storage",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                },
                actions = {
                    Box {
                        IconButton(
                            onClick = { showOverflowMenu = true },
                            modifier = Modifier.testTag("chat_menu_button")
                        ) {
                            Icon(Icons.Filled.MoreVert, contentDescription = "Chat options")
                        }
                        DropdownMenu(
                            expanded = showOverflowMenu,
                            onDismissRequest = { showOverflowMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Send Fast APK") },
                                leadingIcon = { Icon(Icons.Filled.Android, contentDescription = null) },
                                onClick = {
                                    showOverflowMenu = false
                                    onSendSelfApk()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Clear chat history") },
                                leadingIcon = { Icon(Icons.Filled.DeleteOutline, contentDescription = null) },
                                onClick = {
                                    showOverflowMenu = false
                                    showClearConfirm = true
                                }
                            )
                        }
                    }
                }
            )
        },
        bottomBar = {
            Surface(
                color = palette.canvas,
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .imePadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.Bottom
                ) {
                    Surface(
                        color = palette.surfaceVariant,
                        shape = RoundedCornerShape(26.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        ) {
                            OutlinedTextField(
                                value = inputText,
                                onValueChange = { inputText = it },
                                placeholder = { Text("Message", maxLines = 1) },
                                maxLines = 4,
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = Color.Transparent,
                                    unfocusedBorderColor = Color.Transparent,
                                    focusedContainerColor = Color.Transparent,
                                    unfocusedContainerColor = Color.Transparent
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("message_input")
                            )
                            if (inputText.isNotBlank()) {
                                IconButton(
                                    onClick = {
                                        val cleanText = BidiTextHelper.stripBidiControls(inputText)
                                        val fileName = TextFileHelper.suggestedFileNameForText(cleanText)
                                        val mime = TextFileHelper.mimeForExtension(TextFileHelper.extensionOf(fileName))
                                        onSendTextAsFile(cleanText, fileName, mime)
                                        inputText = ""
                                    },
                                    modifier = Modifier.testTag("local_send_as_file_button")
                                ) {
                                    Icon(
                                        Icons.Filled.NoteAdd,
                                        contentDescription = "Send message as file",
                                        tint = palette.accent
                                    )
                                }
                            }
                            IconButton(
                                onClick = { showAttachSheet = true },
                                modifier = Modifier.testTag("attach_button")
                            ) {
                                Icon(
                                    Icons.Filled.AttachFile,
                                    contentDescription = "Attach file",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(
                                onClick = {
                                    singleMediaLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                modifier = Modifier.testTag("quick_photo_button")
                            ) {
                                Icon(
                                    Icons.Filled.PhotoLibrary,
                                    contentDescription = "Pick photo",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.width(6.dp))

                    FilledIconButton(
                        onClick = {
                            if (inputText.isNotBlank()) {
                                onSendText(BidiTextHelper.stripBidiControls(inputText))
                                inputText = ""
                            }
                        },
                        enabled = inputText.isNotBlank(),
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = palette.accent,
                            contentColor = palette.onAccent
                        ),
                        modifier = Modifier
                            .size(50.dp)
                            .testTag("send_message_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send")
                    }
                }
            }
        }
    ) { innerPadding ->
        val patternColor = palette.wallpaperPattern
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(palette.canvas)
                .drawBehind {
                    val step = 28.dp.toPx()
                    val r = 1.4.dp.toPx()
                    var y = step / 2f
                    var row = 0
                    while (y < size.height) {
                        var x = if (row % 2 == 0) step / 2f else step
                        while (x < size.width) {
                            drawCircle(color = patternColor, radius = r, center = Offset(x, y))
                            x += step
                        }
                        y += step
                        row++
                    }
                }
                .padding(innerPadding)
        ) {
            if (messages.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.img_local_bridge),
                        contentDescription = "Local transfer bridge illustration",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 380.dp)
                            .height(190.dp)
                            .clip(RoundedCornerShape(20.dp))
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Surface(
                        color = palette.bar,
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "High-Speed Local Transfer",
                                style = MaterialTheme.typography.titleMedium,
                                color = palette.accent
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Send large files, original photos, or text directly over Wi-Fi, Hotspot, or USB without internet.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    itemsIndexed(messages, key = { _, msg -> msg.id }) { idx, msg ->
                        val prevTs = if (idx > 0) messages[idx - 1].timestamp else null
                        if (prevTs == null || dayBucketKey(msg.timestamp) != dayBucketKey(prevTs)) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 6.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Surface(
                                    color = palette.bar.copy(alpha = 0.9f),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Text(
                                        text = formatDayBanner(msg.timestamp),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }

                        MessageBubbleItem(
                            message = msg,
                            markdownEnabled = markdownEnabled,
                            onImageClick = { previewImageMessage = msg },
                            onOpenTextFile = { viewingTextFileMessage = msg },
                            onOpenFile = {
                                val path = msg.localFilePath ?: return@MessageBubbleItem
                                val file = File(path)
                                if (file.exists()) {
                                    val intent = apkExporter.buildOpenFileIntent(file, msg.mimeType ?: "*/*")
                                    runCatching {
                                        context.startActivity(Intent.createChooser(intent, "Open file with"))
                                    }.onFailure {
                                        onShowToast("No app found to open this file type")
                                    }
                                }
                            },
                            onShareFile = {
                                val path = msg.localFilePath ?: return@MessageBubbleItem
                                val file = File(path)
                                if (file.exists()) {
                                    val intent = apkExporter.buildShareFileIntent(file, msg.mimeType ?: "*/*")
                                    context.startActivity(Intent.createChooser(intent, "Share file"))
                                }
                            },
                            onSaveDownloads = { onSaveToDownloads(msg) },
                            onEdit = { editingMessage = msg },
                            onCopyText = {
                                copyTextToClipboard(context, "Fast", msg.textContent)
                                onShowToast("Copied to clipboard")
                            },
                            onDelete = { onDeleteMessage(msg) },
                            onShowToast = onShowToast
                        )
                    }
                }
            }
        }
    }

    if (showAttachSheet) {
        ModalBottomSheet(onDismissRequest = { showAttachSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Attach & Send", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(bottom = 4.dp))
                if (inputText.isNotBlank()) {
                    AttachmentOptionRow(
                        icon = Icons.Filled.NoteAdd,
                        title = "Send Typed Text as File",
                        subtitle = "Package your message as .txt, .md, or .json attachment",
                        onClick = {
                            showAttachSheet = false
                            showSendAsFileDialog = true
                        }
                    )
                }
                AttachmentOptionRow(
                    icon = Icons.Filled.PhotoLibrary,
                    title = "Pick Photos from Gallery",
                    subtitle = "Send full-resolution images without storage permissions",
                    onClick = {
                        showAttachSheet = false
                        multiMediaLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }
                )
                AttachmentOptionRow(
                    icon = Icons.Filled.FolderOpen,
                    title = "Pick Files or Documents",
                    subtitle = "Fast local transfer for ZIP, PDF, Video, or any file",
                    onClick = {
                        showAttachSheet = false
                        documentLauncher.launch(arrayOf("*/*"))
                    }
                )
                AttachmentOptionRow(
                    icon = Icons.Filled.Android,
                    title = "Send Fast APK",
                    subtitle = "Share the Fast installer package directly in chat",
                    onClick = {
                        showAttachSheet = false
                        onSendSelfApk()
                    }
                )
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text("Clear chat history?") },
            text = { Text("All messages and locally cached attachments in this session will be deleted.") },
            confirmButton = {
                TextButton(onClick = {
                    showClearConfirm = false
                    onClearHistory()
                }) {
                    Text("Clear", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) { Text("Cancel") }
            }
        )
    }

    previewImageMessage?.let { imgMsg ->
        ImageViewerDialog(
            message = imgMsg,
            onDismiss = { previewImageMessage = null },
            onSave = { onSaveToDownloads(imgMsg) },
            onShare = {
                val f = imgMsg.localFilePath?.let { File(it) }
                if (f != null && f.exists()) {
                    val intent = apkExporter.buildShareFileIntent(f, imgMsg.mimeType ?: "image/*")
                    context.startActivity(Intent.createChooser(intent, "Share photo"))
                }
            }
        )
    }

    if (showSendAsFileDialog && inputText.isNotBlank()) {
        val cleanText = BidiTextHelper.stripBidiControls(inputText)
        SendAsFileDialog(
            messageText = cleanText,
            onDismiss = { showSendAsFileDialog = false },
            onSendFile = { fileName, mimeType ->
                showSendAsFileDialog = false
                onSendTextAsFile(cleanText, fileName, mimeType)
                inputText = ""
            }
        )
    }

    editingMessage?.let { msg ->
        EditMessageDialog(
            initialText = msg.textContent,
            senderLabel = msg.senderName,
            onDismiss = { editingMessage = null },
            onSave = { newText ->
                editingMessage = null
                onEditMessage(msg, newText)
            }
        )
    }

    viewingTextFileMessage?.let { fileMsg ->
        val fileContent = remember(fileMsg.id, fileMsg.localFilePath) {
            runCatching {
                fileMsg.localFilePath?.let { path -> File(path).takeIf { it.exists() }?.readText(Charsets.UTF_8) }
            }.getOrNull().orEmpty()
        }
        TextFileViewerDialog(
            fileName = fileMsg.fileName ?: "document.txt",
            mimeType = fileMsg.mimeType,
            content = fileContent,
            onDismiss = { viewingTextFileMessage = null },
            onSaveToDownloads = { onSaveToDownloads(fileMsg) },
            onShare = {
                val f = fileMsg.localFilePath?.let { File(it) }
                if (f != null && f.exists()) {
                    val intent = apkExporter.buildShareFileIntent(f, fileMsg.mimeType ?: "text/plain")
                    context.startActivity(Intent.createChooser(intent, "Share file"))
                }
            },
            onMessageToast = onShowToast
        )
    }
}

@Composable
private fun AttachmentOptionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    val palette = LocalObsidianPalette.current
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = palette.surfaceVariant.copy(alpha = 0.6f),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(palette.accentDeep)
            ) {
                Icon(icon, contentDescription = null, tint = palette.accent)
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column {
                Text(text = title, style = MaterialTheme.typography.titleMedium)
                Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageBubbleItem(
    message: ChatMessageEntity,
    markdownEnabled: Boolean,
    onImageClick: () -> Unit,
    onOpenTextFile: () -> Unit,
    onOpenFile: () -> Unit,
    onShareFile: () -> Unit,
    onSaveDownloads: () -> Unit,
    onEdit: () -> Unit,
    onCopyText: () -> Unit,
    onDelete: () -> Unit,
    onShowToast: (String) -> Unit
) {
    val palette = LocalObsidianPalette.current
    var menuOpen by remember { mutableStateOf(false) }
    val isMe = message.sender == MessageSender.ME
    val bubbleColor = if (isMe) palette.outgoingBubble else palette.incomingBubble
    val bubbleShape = RoundedCornerShape(
        topStart = if (isMe) 16.dp else 4.dp,
        topEnd = if (isMe) 4.dp else 16.dp,
        bottomStart = 16.dp,
        bottomEnd = 16.dp
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isMe) Arrangement.End else Arrangement.Start
    ) {
        Box {
            Surface(
                color = bubbleColor,
                shape = bubbleShape,
                tonalElevation = 1.dp,
                modifier = Modifier
                    .widthIn(min = 110.dp, max = 324.dp)
                    .combinedClickable(
                        onClick = { menuOpen = true },
                        onLongClick = { menuOpen = true }
                    )
            ) {
                Column(modifier = Modifier.padding(10.dp)) {
                    if (!isMe) {
                        Text(
                            text = message.senderName,
                            style = MaterialTheme.typography.labelMedium,
                            color = palette.accent,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                    }

                    when (message.type) {
                        MessageType.IMAGE -> {
                            val imgFile = message.localFilePath?.let { File(it) }
                            if (imgFile != null && imgFile.exists()) {
                                AsyncImage(
                                    model = imgFile,
                                    contentDescription = message.fileName ?: "Photo",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(190.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable(onClick = onImageClick)
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                            }
                        }

                        MessageType.FILE, MessageType.APK -> {
                            val isTextPreviewable = remember(message.fileName, message.mimeType, message.localFilePath) {
                                message.type == MessageType.FILE &&
                                    !message.localFilePath.isNullOrBlank() &&
                                    TextFileHelper.isPreviewableTextFile(message.fileName, message.mimeType)
                            }
                            Surface(
                                color = Color.Black.copy(alpha = 0.16f),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        if (isTextPreviewable) onOpenTextFile() else onOpenFile()
                                    }
                            ) {
                                Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = if (message.type == MessageType.APK) Icons.Filled.Android else Icons.Filled.InsertDriveFile,
                                        contentDescription = null,
                                        tint = palette.accent,
                                        modifier = Modifier.size(32.dp)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = message.fileName ?: "File",
                                            style = MaterialTheme.typography.titleMedium,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        val suffix = if (isTextPreviewable) " • Tap to view" else ""
                                        Text(
                                            text = "${ChatRepository.formatFileSize(message.fileSizeBytes)}$suffix",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                        }
                    }

                    if (message.textContent.isNotBlank()) {
                        if (markdownEnabled) {
                            MarkdownMessageView(
                                text = message.textContent,
                                textColor = MaterialTheme.colorScheme.onSurface,
                                onMessageToast = onShowToast
                            )
                        } else {
                            BidiText(
                                text = message.textContent,
                                style = MaterialTheme.typography.bodyLarge
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val speedLabel = ChatRepository.formatSpeed(message.transferSpeedBytesPerSec)
                            if (speedLabel.isNotEmpty()) {
                                Icon(Icons.Filled.Speed, contentDescription = null, tint = palette.accent, modifier = Modifier.size(13.dp))
                                Spacer(modifier = Modifier.width(3.dp))
                                Text(text = speedLabel, style = MaterialTheme.typography.labelSmall, color = palette.accent)
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(text = formatClockOnly(message.timestamp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (isMe) {
                                Spacer(modifier = Modifier.width(4.dp))
                                Icon(Icons.Filled.DoneAll, contentDescription = "Sent", tint = palette.readTick, modifier = Modifier.size(15.dp))
                            }
                        }
                    }
                }
            }

            DropdownMenu(
                expanded = menuOpen,
                onDismissRequest = { menuOpen = false }
            ) {
                if (message.textContent.isNotBlank() || message.type == MessageType.TEXT) {
                    DropdownMenuItem(
                        text = { Text("Edit") },
                        leadingIcon = { Icon(Icons.Filled.Edit, null) },
                        onClick = {
                            menuOpen = false
                            onEdit()
                        }
                    )
                }
                if (message.textContent.isNotBlank()) {
                    DropdownMenuItem(
                        text = { Text("Copy") },
                        leadingIcon = { Icon(Icons.Filled.ContentCopy, null) },
                        onClick = {
                            menuOpen = false
                            onCopyText()
                        }
                    )
                }
                if (message.type == MessageType.FILE &&
                    !message.localFilePath.isNullOrBlank() &&
                    TextFileHelper.isPreviewableTextFile(message.fileName, message.mimeType)
                ) {
                    DropdownMenuItem(
                        text = { Text("Open in App") },
                        leadingIcon = { Icon(Icons.Filled.OpenInNew, null) },
                        onClick = {
                            menuOpen = false
                            onOpenTextFile()
                        }
                    )
                }
                if (message.type == MessageType.FILE || message.type == MessageType.APK) {
                    DropdownMenuItem(
                        text = { Text("Open externally") },
                        leadingIcon = { Icon(Icons.Filled.OpenInNew, null) },
                        onClick = {
                            menuOpen = false
                            onOpenFile()
                        }
                    )
                }
                if (message.localFilePath != null) {
                    DropdownMenuItem(
                        text = { Text("Save to Downloads") },
                        leadingIcon = { Icon(Icons.Filled.Download, null) },
                        onClick = {
                            menuOpen = false
                            onSaveDownloads()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Share") },
                        leadingIcon = { Icon(Icons.Filled.Share, null) },
                        onClick = {
                            menuOpen = false
                            onShareFile()
                        }
                    )
                }
                DropdownMenuItem(
                    text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                    leadingIcon = { Icon(Icons.Filled.DeleteOutline, null, tint = MaterialTheme.colorScheme.error) },
                    onClick = {
                        menuOpen = false
                        onDelete()
                    }
                )
            }
        }
    }
}

@Composable
private fun ImageViewerDialog(
    message: ChatMessageEntity,
    onDismiss: () -> Unit,
    onSave: () -> Unit,
    onShare: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.94f))
        ) {
            val file = message.localFilePath?.let { File(it) }
            if (file != null && file.exists()) {
                AsyncImage(
                    model = file,
                    contentDescription = message.fileName ?: "Photo preview",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp)
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.Close, contentDescription = "Close", tint = Color.White)
                }
                Row {
                    IconButton(onClick = onSave) {
                        Icon(Icons.Filled.Download, contentDescription = "Save to Downloads", tint = Color.White)
                    }
                    IconButton(onClick = onShare) {
                        Icon(Icons.Filled.Share, contentDescription = "Share", tint = Color.White)
                    }
                }
            }
        }
    }
}
