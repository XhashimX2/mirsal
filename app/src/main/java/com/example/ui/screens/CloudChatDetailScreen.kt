package com.example.ui.screens

import android.graphics.BitmapFactory
import android.util.Base64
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Forward
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.cloud.CloudChat
import com.example.data.cloud.CloudMessage
import com.example.data.cloud.CloudMsgType
import com.example.data.cloud.CloudSyncRepository
import com.example.data.repo.ChatRepository
import com.example.ui.components.BidiText
import com.example.ui.components.BidiTextHelper
import com.example.ui.components.ChatAvatarBadge
import com.example.ui.components.ChatVisuals
import com.example.ui.components.EditMessageDialog
import com.example.ui.components.MarkdownMessageView
import com.example.ui.components.SendAsFileDialog
import com.example.ui.components.TextFileHelper
import com.example.ui.components.TextFileViewerDialog
import com.example.ui.components.copyTextToClipboard
import com.example.ui.components.dayBucketKey
import com.example.ui.components.defaultChatVisuals
import com.example.ui.components.formatClockOnly
import com.example.ui.components.formatDayBanner
import com.example.ui.theme.LocalObsidianPalette
import com.example.ui.viewmodel.CloudSyncViewModel
import com.example.ui.viewmodel.CloudUiState
import com.google.firebase.Timestamp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CloudChatDetailScreen(
    chatId: String,
    viewModel: CloudSyncViewModel,
    autoSplitLongMessages: Boolean,
    markdownEnabled: Boolean,
    chatVisualsMap: Map<String, ChatVisuals>,
    onUpdateChatVisual: (ChatVisuals) -> Unit,
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val palette = LocalObsidianPalette.current

    val chatsState by viewModel.chatsState.collectAsStateWithLifecycle()
    val messagesState by viewModel.messagesState.collectAsStateWithLifecycle()
    val replyingTo by viewModel.replyingTo.collectAsStateWithLifecycle()
    val isSending by viewModel.isSending.collectAsStateWithLifecycle()

    val chats = (chatsState as? CloudUiState.Success)?.data.orEmpty()
    val currentChat = chats.firstOrNull { it.id == chatId }
    val chatTitle = currentChat?.title?.takeIf { it.isNotBlank() }
        ?: if (chatId == CloudSyncRepository.CHAT_GENERAL) "General Cloud" else "Cloud Chat"
    val visuals = chatVisualsMap[chatId] ?: defaultChatVisuals(chatId)

    val allMessages = (messagesState as? CloudUiState.Success)?.data.orEmpty()
    val chatMessages = remember(allMessages, chatId) {
        allMessages.filter { (it.chatId.ifBlank { CloudSyncRepository.CHAT_GENERAL }) == chatId }
    }

    var searchExpanded by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var inputText by remember { mutableStateOf("") }
    var overflowOpen by remember { mutableStateOf(false) }
    var forwardingMessages by remember { mutableStateOf<List<CloudMessage>>(emptyList()) }
    var showClearConfirm by remember { mutableStateOf(false) }
    var showBulkDeleteConfirm by remember { mutableStateOf(false) }
    var showAppearanceDialog by remember { mutableStateOf(false) }
    var showSendAsFileDialog by remember { mutableStateOf(false) }
    var editingMessage by remember { mutableStateOf<CloudMessage?>(null) }
    var viewingTextFile by remember { mutableStateOf<CloudMessage?>(null) }
    var selectedIds by remember(chatId) { mutableStateOf(emptySet<String>()) }

    val inSelectionMode = selectedIds.isNotEmpty()
    BackHandler(enabled = inSelectionMode) {
        selectedIds = emptySet()
    }

    val listState = rememberLazyListState()

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        uri?.let { viewModel.sendAttachment(context, chatId, it) }
    }
    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let { viewModel.sendAttachment(context, chatId, it) }
    }

    DisposableEffect(chatId) {
        viewModel.setActiveChat(context, chatId)
        onDispose {
            viewModel.setActiveChat(context, null)
            viewModel.setReplyingTo(null)
        }
    }

    val displayedMessages = remember(chatMessages, searchQuery) {
        val q = searchQuery.trim()
        if (q.isEmpty()) chatMessages
        else chatMessages.filter {
            it.textContent.contains(q, ignoreCase = true) ||
                (it.fileName?.contains(q, ignoreCase = true) == true)
        }
    }

    val selectedMessages = remember(displayedMessages, selectedIds) {
        displayedMessages.filter { it.id in selectedIds }
    }

    LaunchedEffect(displayedMessages.size) {
        if (displayedMessages.isNotEmpty() && searchQuery.isBlank()) {
            listState.animateScrollToItem(displayedMessages.size - 1)
        }
    }

    Scaffold(
        containerColor = palette.canvas,
        topBar = {
            when {
                inSelectionMode -> {
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = palette.accentDeep,
                            titleContentColor = palette.accentSoftText
                        ),
                        navigationIcon = {
                            IconButton(
                                onClick = { selectedIds = emptySet() },
                                modifier = Modifier.testTag("selection_close_button")
                            ) {
                                Icon(Icons.Filled.Close, contentDescription = "Clear selection", tint = palette.accentSoftText)
                            }
                        },
                        title = {
                            Text(
                                text = "${selectedIds.size}",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                        },
                        actions = {
                            if (selectedMessages.size == 1) {
                                IconButton(
                                    onClick = {
                                        viewModel.setReplyingTo(selectedMessages.first())
                                        selectedIds = emptySet()
                                    },
                                    modifier = Modifier.testTag("selection_reply_button")
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.Reply, contentDescription = "Reply", tint = palette.accentSoftText)
                                }
                                val singleSelected = selectedMessages.first()
                                if (singleSelected.textContent.isNotBlank() ||
                                    CloudMsgType.safeParse(singleSelected.msgType) == CloudMsgType.TEXT
                                ) {
                                    IconButton(
                                        onClick = {
                                            editingMessage = singleSelected
                                            selectedIds = emptySet()
                                        },
                                        modifier = Modifier.testTag("selection_edit_button")
                                    ) {
                                        Icon(Icons.Filled.Edit, contentDescription = "Edit message", tint = palette.accentSoftText)
                                    }
                                }
                            }
                            if (selectedMessages.any { it.textContent.isNotBlank() }) {
                                IconButton(
                                    onClick = {
                                        val joined = selectedMessages
                                            .mapNotNull { it.textContent.takeIf { t -> t.isNotBlank() } }
                                            .joinToString("\n\n") { BidiTextHelper.stripBidiControls(it) }
                                        copyTextToClipboard(context, "Fast", joined)
                                        onShowMessage(if (selectedMessages.size == 1) "Message copied" else "${selectedMessages.size} messages copied")
                                        selectedIds = emptySet()
                                    },
                                    modifier = Modifier.testTag("selection_copy_button")
                                ) {
                                    Icon(Icons.Filled.ContentCopy, contentDescription = "Copy selected", tint = palette.accentSoftText)
                                }
                            }
                            IconButton(
                                onClick = { forwardingMessages = selectedMessages },
                                modifier = Modifier.testTag("selection_forward_button")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.Forward, contentDescription = "Forward selected", tint = palette.accentSoftText)
                            }
                            IconButton(
                                onClick = { showBulkDeleteConfirm = true },
                                modifier = Modifier.testTag("selection_delete_button")
                            ) {
                                Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete selected", tint = palette.accentSoftText)
                            }
                        }
                    )
                }

                searchExpanded -> {
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = palette.bar,
                            titleContentColor = MaterialTheme.colorScheme.onSurface
                        ),
                        navigationIcon = {
                            IconButton(onClick = {
                                searchExpanded = false
                                searchQuery = ""
                            }) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Close search")
                            }
                        },
                        title = {
                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                placeholder = { Text("Search in chat…") },
                                singleLine = true,
                                shape = RoundedCornerShape(24.dp),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    )
                }

                else -> {
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = palette.bar,
                            titleContentColor = MaterialTheme.colorScheme.onSurface
                        ),
                        navigationIcon = {
                            IconButton(onClick = onBack, modifier = Modifier.testTag("chat_detail_back")) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                            }
                        },
                        title = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.clickable { showAppearanceDialog = true }
                            ) {
                                ChatAvatarBadge(visuals = visuals, size = 38.dp)
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    BidiText(
                                        text = chatTitle,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = currentChat?.subtitle?.ifBlank { "Cloud Synced" } ?: "Cloud Synced",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        },
                        actions = {
                            IconButton(
                                onClick = { viewModel.startRing(chatId, chatTitle) },
                                modifier = Modifier.testTag("chat_ring_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Call,
                                    contentDescription = "Ring your other devices",
                                    tint = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Box {
                                IconButton(
                                    onClick = { overflowOpen = true },
                                    modifier = Modifier.testTag("chat_detail_menu_button")
                                ) {
                                    Icon(Icons.Filled.MoreVert, contentDescription = "More options")
                                }
                                DropdownMenu(
                                    expanded = overflowOpen,
                                    onDismissRequest = { overflowOpen = false }
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("Search") },
                                        leadingIcon = { Icon(Icons.Filled.Search, null) },
                                        onClick = {
                                            overflowOpen = false
                                            searchExpanded = true
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Customize icon & color") },
                                        leadingIcon = { Icon(Icons.Filled.Palette, null) },
                                        onClick = {
                                            overflowOpen = false
                                            showAppearanceDialog = true
                                        }
                                    )
                                    if (currentChat != null) {
                                        DropdownMenuItem(
                                            text = { Text(if (currentChat.muted) "Unmute notifications" else "Mute notifications") },
                                            leadingIcon = { Icon(Icons.Filled.NotificationsOff, null) },
                                            onClick = {
                                                overflowOpen = false
                                                viewModel.toggleMute(currentChat)
                                            }
                                        )
                                    }
                                    if (inputText.isNotBlank()) {
                                        DropdownMenuItem(
                                            text = { Text("Send typed text as file…") },
                                            leadingIcon = { Icon(Icons.Filled.NoteAdd, null) },
                                            onClick = {
                                                overflowOpen = false
                                                showSendAsFileDialog = true
                                            }
                                        )
                                    }
                                    DropdownMenuItem(
                                        text = { Text("Clear chat") },
                                        leadingIcon = { Icon(Icons.Filled.DeleteOutline, null) },
                                        onClick = {
                                            overflowOpen = false
                                            showClearConfirm = true
                                        }
                                    )
                                }
                            }
                        }
                    )
                }
            }
        },
        bottomBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(palette.canvas)
                    .navigationBarsPadding()
                    .imePadding()
            ) {
                if (replyingTo != null) {
                    val reply = replyingTo!!
                    Surface(
                        color = palette.bar,
                        shape = RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(4.dp)
                                    .height(34.dp)
                                    .background(palette.accent, RoundedCornerShape(2.dp))
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = reply.senderDevice.ifBlank { "Device" },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = palette.accent,
                                    fontWeight = FontWeight.Bold
                                )
                                BidiText(
                                    text = reply.textContent.ifBlank { reply.fileName ?: "Attachment" },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(
                                onClick = { viewModel.setReplyingTo(null) },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(Icons.Filled.Close, contentDescription = "Cancel reply", modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }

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
                                placeholder = { Text("Message") },
                                maxLines = 5,
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = Color.Transparent,
                                    unfocusedBorderColor = Color.Transparent,
                                    focusedContainerColor = Color.Transparent,
                                    unfocusedContainerColor = Color.Transparent
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("cloud_message_input")
                            )
                            if (inputText.isNotBlank()) {
                                IconButton(
                                    onClick = {
                                        val cleanText = BidiTextHelper.stripBidiControls(inputText)
                                        val name = TextFileHelper.suggestedFileNameForText(cleanText)
                                        val mime = TextFileHelper.mimeForExtension(TextFileHelper.extensionOf(name))
                                        viewModel.sendTextAsFile(chatId, cleanText, name, mime)
                                        inputText = ""
                                    },
                                    enabled = !isSending,
                                    modifier = Modifier.testTag("cloud_send_as_file_button")
                                ) {
                                    Icon(
                                        Icons.Filled.NoteAdd,
                                        contentDescription = "Send message as file",
                                        tint = palette.accent
                                    )
                                }
                            }
                            IconButton(
                                onClick = { filePicker.launch(arrayOf("*/*")) },
                                enabled = !isSending,
                                modifier = Modifier.testTag("cloud_file_button")
                            ) {
                                Icon(
                                    Icons.Filled.AttachFile,
                                    contentDescription = "Attach file",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(
                                onClick = {
                                    photoPicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                enabled = !isSending,
                                modifier = Modifier.testTag("cloud_photo_button")
                            ) {
                                Icon(
                                    Icons.Filled.PhotoLibrary,
                                    contentDescription = "Send photo",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    FilledIconButton(
                        onClick = {
                            if (inputText.isNotBlank()) {
                                val cleanText = BidiTextHelper.stripBidiControls(inputText)
                                viewModel.sendText(chatId, cleanText, autoSplit = autoSplitLongMessages)
                                inputText = ""
                            }
                        },
                        enabled = inputText.isNotBlank() && !isSending,
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = palette.accent,
                            contentColor = palette.onAccent
                        ),
                        modifier = Modifier
                            .size(50.dp)
                            .testTag("cloud_send_button")
                    ) {
                        if (isSending) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                color = palette.onAccent,
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send")
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        val patternColor = palette.wallpaperPattern
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .drawBehind {
                    // Subtle WhatsApp-inspired Obsidian dot/geometric wallpaper pattern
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
        ) {
            if (displayedMessages.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        color = palette.bar.copy(alpha = 0.92f),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ChatAvatarBadge(visuals = visuals, size = 54.dp)
                            BidiText(
                                text = chatTitle,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = palette.accent
                            )
                            Text(
                                text = "Messages, photos, Markdown, and small files sent here sync across all devices signed into your Google account.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    itemsIndexed(displayedMessages, key = { _, msg -> msg.id }) { idx, msg ->
                        val tsMillis = (msg.updatedAt ?: msg.createdAt ?: Timestamp.now()).toDate().time
                        val prevTs = if (idx > 0) {
                            (displayedMessages[idx - 1].updatedAt ?: displayedMessages[idx - 1].createdAt ?: Timestamp.now()).toDate().time
                        } else null

                        val showDateHeader = prevTs == null || dayBucketKey(tsMillis) != dayBucketKey(prevTs)
                        if (showDateHeader) {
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
                                        text = formatDayBanner(tsMillis),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontWeight = FontWeight.Medium,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }

                        val isOutgoing = msg.senderDeviceId == viewModel.deviceId
                        val isSelected = msg.id in selectedIds
                        WhatsAppCloudBubble(
                            message = msg,
                            isOutgoing = isOutgoing,
                            isSelected = isSelected,
                            inSelectionMode = inSelectionMode,
                            markdownEnabled = markdownEnabled,
                            onToggleSelect = {
                                selectedIds = if (msg.id in selectedIds) {
                                    selectedIds - msg.id
                                } else {
                                    selectedIds + msg.id
                                }
                            },
                            onReply = { viewModel.setReplyingTo(msg) },
                            onEdit = { editingMessage = msg },
                            onForward = { forwardingMessages = listOf(msg) },
                            onCopy = {
                                copyTextToClipboard(context, "Fast", msg.textContent)
                                onShowMessage("Message copied")
                            },
                            onOpenTextFile = { viewingTextFile = msg },
                            onSave = { viewModel.saveAttachmentToDownloads(context, msg) },
                            onDelete = { viewModel.deleteMessages(listOf(msg.id)) },
                            onMessageToast = onShowMessage
                        )
                    }
                }
            }
        }
    }

    if (forwardingMessages.isNotEmpty()) {
        ForwardChatPickerDialog(
            chats = chats,
            chatVisualsMap = chatVisualsMap,
            count = forwardingMessages.size,
            onDismiss = { forwardingMessages = emptyList() },
            onSelectChat = { targetChat ->
                val toForward = forwardingMessages
                forwardingMessages = emptyList()
                selectedIds = emptySet()
                viewModel.forwardMessages(targetChat.id, toForward)
            }
        )
    }

    if (showBulkDeleteConfirm) {
        val count = selectedIds.size
        AlertDialog(
            onDismissRequest = { showBulkDeleteConfirm = false },
            title = { Text("Delete $count ${if (count == 1) "message" else "messages"}?") },
            text = { Text("Selected messages will be deleted from Cloud Sync across your devices.") },
            confirmButton = {
                TextButton(onClick = {
                    val toDelete = selectedIds.toList()
                    showBulkDeleteConfirm = false
                    selectedIds = emptySet()
                    viewModel.deleteMessages(toDelete)
                }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showBulkDeleteConfirm = false }) { Text("Cancel") }
            }
        )
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text("Clear all messages?") },
            text = { Text("This clears the message history inside \"$chatTitle\" across your devices.") },
            confirmButton = {
                TextButton(onClick = {
                    showClearConfirm = false
                    viewModel.clearChat(chatId)
                }) {
                    Text("Clear", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) { Text("Cancel") }
            }
        )
    }

    if (showAppearanceDialog) {
        ChatAppearanceDialog(
            chatTitle = chatTitle,
            initialVisuals = visuals,
            onDismiss = { showAppearanceDialog = false },
            onSave = { updated ->
                onUpdateChatVisual(updated)
                showAppearanceDialog = false
                onShowMessage("Chat appearance updated")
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
                viewModel.sendTextAsFile(chatId, cleanText, fileName, mimeType)
                inputText = ""
            }
        )
    }

    editingMessage?.let { msg ->
        EditMessageDialog(
            initialText = msg.textContent,
            senderLabel = msg.senderDevice.ifBlank { "Device" },
            onDismiss = { editingMessage = null },
            onSave = { updatedText ->
                val isLatest = chatMessages.lastOrNull()?.id == msg.id
                editingMessage = null
                viewModel.editMessage(msg, updatedText, isLatest)
            }
        )
    }

    viewingTextFile?.let { fileMsg ->
        val decodedText = remember(fileMsg.id, fileMsg.payloadBase64) {
            runCatching {
                val bytes = Base64.decode(fileMsg.payloadBase64.orEmpty(), Base64.DEFAULT)
                String(bytes, Charsets.UTF_8)
            }.getOrDefault("")
        }
        TextFileViewerDialog(
            fileName = fileMsg.fileName ?: "document.txt",
            mimeType = fileMsg.mimeType,
            content = decodedText,
            onDismiss = { viewingTextFile = null },
            onSaveToDownloads = { viewModel.saveAttachmentToDownloads(context, fileMsg) },
            onMessageToast = onShowMessage
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun WhatsAppCloudBubble(
    message: CloudMessage,
    isOutgoing: Boolean,
    isSelected: Boolean,
    inSelectionMode: Boolean,
    markdownEnabled: Boolean,
    onToggleSelect: () -> Unit,
    onReply: () -> Unit,
    onEdit: () -> Unit,
    onForward: () -> Unit,
    onCopy: () -> Unit,
    onOpenTextFile: () -> Unit,
    onSave: () -> Unit,
    onDelete: () -> Unit,
    onMessageToast: (String) -> Unit
) {
    val palette = LocalObsidianPalette.current
    var menuOpen by remember { mutableStateOf(false) }
    val msgType = CloudMsgType.safeParse(message.msgType)
    val tsMillis = (message.updatedAt ?: message.createdAt ?: Timestamp.now()).toDate().time

    val bubbleColor = if (isOutgoing) palette.outgoingBubble else palette.incomingBubble
    val bubbleShape = if (isOutgoing) {
        RoundedCornerShape(topStart = 14.dp, topEnd = 4.dp, bottomStart = 14.dp, bottomEnd = 14.dp)
    } else {
        RoundedCornerShape(topStart = 4.dp, topEnd = 14.dp, bottomStart = 14.dp, bottomEnd = 14.dp)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (isSelected) palette.accent.copy(alpha = 0.22f) else Color.Transparent)
            .combinedClickable(
                onClick = {
                    if (inSelectionMode) onToggleSelect() else menuOpen = true
                },
                onLongClick = { onToggleSelect() }
            )
            .padding(horizontal = 2.dp, vertical = 1.dp),
        horizontalArrangement = if (isOutgoing) Arrangement.End else Arrangement.Start
    ) {
        Box {
            Surface(
                color = bubbleColor,
                shape = bubbleShape,
                tonalElevation = 1.dp,
                modifier = Modifier
                    .widthIn(min = 110.dp, max = 324.dp)
                    .combinedClickable(
                        onClick = {
                            if (inSelectionMode) onToggleSelect() else menuOpen = true
                        },
                        onLongClick = { onToggleSelect() }
                    )
            ) {
                Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)) {
                    if (!isOutgoing) {
                        Text(
                            text = message.senderDevice.ifBlank { "Other Device" },
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.accent,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                    }

                    if (!message.replyToText.isNullOrBlank()) {
                        Surface(
                            color = Color.Black.copy(alpha = 0.20f),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 5.dp)
                        ) {
                            Row(modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)) {
                                Box(
                                    modifier = Modifier
                                        .width(3.dp)
                                        .height(28.dp)
                                        .background(palette.accent, RoundedCornerShape(2.dp))
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Column {
                                    Text(
                                        text = message.replyToDevice?.ifBlank { "Reply" } ?: "Reply",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = palette.accent,
                                        fontWeight = FontWeight.Bold
                                    )
                                    BidiText(
                                        text = message.replyToText,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    if (msgType == CloudMsgType.IMAGE && !message.payloadBase64.isNullOrBlank()) {
                        val bitmap = remember(message.id, message.payloadBase64) {
                            runCatching {
                                val bytes = Base64.decode(message.payloadBase64, Base64.DEFAULT)
                                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                            }.getOrNull()
                        }
                        if (bitmap != null) {
                            Image(
                                bitmap = bitmap,
                                contentDescription = message.fileName ?: "Photo",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(190.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        if (inSelectionMode) onToggleSelect() else onSave()
                                    }
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                        }
                    } else if (msgType == CloudMsgType.FILE && !message.fileName.isNullOrBlank()) {
                        val isTextPreviewable = remember(message.fileName, message.mimeType, message.payloadBase64) {
                            !message.payloadBase64.isNullOrBlank() &&
                                TextFileHelper.isPreviewableTextFile(message.fileName, message.mimeType)
                        }
                        Surface(
                            color = Color.Black.copy(alpha = 0.18f),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    when {
                                        inSelectionMode -> onToggleSelect()
                                        isTextPreviewable -> onOpenTextFile()
                                        else -> onSave()
                                    }
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Filled.InsertDriveFile,
                                    contentDescription = null,
                                    tint = palette.accent,
                                    modifier = Modifier.size(26.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = message.fileName,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val metaSuffix = if (isTextPreviewable) " • Tap to view" else ""
                                    Text(
                                        text = "${ChatRepository.formatFileSize(message.fileSizeBytes)}$metaSuffix",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Icon(
                                    imageVector = if (isTextPreviewable) Icons.Filled.OpenInNew else Icons.Filled.Download,
                                    contentDescription = if (isTextPreviewable) "Open text file" else "Save file",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                    }

                    if (message.textContent.isNotBlank()) {
                        if (markdownEnabled) {
                            MarkdownMessageView(
                                text = message.textContent,
                                textColor = MaterialTheme.colorScheme.onSurface,
                                onMessageToast = onMessageToast
                            )
                        } else {
                            BidiText(
                                text = message.textContent,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    val wasEdited = remember(message.createdAt, message.updatedAt) {
                        val c = message.createdAt?.seconds ?: 0L
                        val u = message.updatedAt?.seconds ?: 0L
                        c > 0L && u > c + 2L
                    }
                    Row(
                        modifier = Modifier
                            .align(Alignment.End)
                            .padding(top = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (wasEdited) {
                            Text(
                                text = "edited",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                            )
                        }
                        Text(
                            text = formatClockOnly(tsMillis),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (isOutgoing) {
                            Icon(
                                imageVector = Icons.Filled.DoneAll,
                                contentDescription = "Synced",
                                tint = palette.readTick,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }
            }

            DropdownMenu(
                expanded = menuOpen && !inSelectionMode,
                onDismissRequest = { menuOpen = false }
            ) {
                DropdownMenuItem(
                    text = { Text("Select") },
                    leadingIcon = { Icon(Icons.Filled.CheckBox, null) },
                    onClick = {
                        menuOpen = false
                        onToggleSelect()
                    }
                )
                DropdownMenuItem(
                    text = { Text("Reply") },
                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.Reply, null) },
                    onClick = {
                        menuOpen = false
                        onReply()
                    }
                )
                if (message.textContent.isNotBlank() || msgType == CloudMsgType.TEXT) {
                    DropdownMenuItem(
                        text = { Text("Edit") },
                        leadingIcon = { Icon(Icons.Filled.Edit, null) },
                        onClick = {
                            menuOpen = false
                            onEdit()
                        }
                    )
                }
                DropdownMenuItem(
                    text = { Text("Forward") },
                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.Forward, null) },
                    onClick = {
                        menuOpen = false
                        onForward()
                    }
                )
                if (message.textContent.isNotBlank()) {
                    DropdownMenuItem(
                        text = { Text("Copy") },
                        leadingIcon = { Icon(Icons.Filled.ContentCopy, null) },
                        onClick = {
                            menuOpen = false
                            onCopy()
                        }
                    )
                }
                if (!message.payloadBase64.isNullOrBlank() &&
                    msgType == CloudMsgType.FILE &&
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
                if (!message.payloadBase64.isNullOrBlank()) {
                    DropdownMenuItem(
                        text = { Text("Save to Downloads") },
                        leadingIcon = { Icon(Icons.Filled.Download, null) },
                        onClick = {
                            menuOpen = false
                            onSave()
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
private fun ForwardChatPickerDialog(
    chats: List<CloudChat>,
    chatVisualsMap: Map<String, ChatVisuals>,
    count: Int,
    onDismiss: () -> Unit,
    onSelectChat: (CloudChat) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (count > 1) "Forward $count messages to…" else "Forward to…") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                chats.forEach { chat ->
                    val visuals = chatVisualsMap[chat.id] ?: defaultChatVisuals(chat.id)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onSelectChat(chat) }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ChatAvatarBadge(visuals = visuals, size = 32.dp)
                        Spacer(modifier = Modifier.width(10.dp))
                        BidiText(
                            text = chat.title,
                            style = MaterialTheme.typography.bodyLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
