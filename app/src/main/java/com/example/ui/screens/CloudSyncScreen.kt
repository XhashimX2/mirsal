package com.example.ui.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AddComment
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.cloud.CloudChat
import com.example.data.cloud.CloudMessage
import com.example.data.cloud.CloudSyncRepository
import com.example.ui.components.BidiText
import com.example.ui.components.CHAT_AVATAR_COLORS
import com.example.ui.components.CHAT_AVATAR_EMOJIS
import com.example.ui.components.ChatAvatarBadge
import com.example.ui.components.ChatVisuals
import com.example.ui.components.defaultChatVisuals
import com.example.ui.components.formatTimeShort
import com.example.ui.components.randomChatVisuals
import com.example.ui.theme.LocalObsidianPalette
import com.example.ui.viewmodel.CloudSyncViewModel
import com.example.ui.viewmodel.CloudUiState
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
    val listener = FirebaseAuth.AuthStateListener { auth ->
        trySend(auth.currentUser)
    }
    addAuthStateListener(listener)
    awaitClose { removeAuthStateListener(listener) }
}

private tailrec fun Context?.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private fun attemptAutoSignIn(
    context: Context,
    credentialManager: CredentialManager,
    scope: CoroutineScope,
    onDone: () -> Unit
) {
    if (Firebase.auth.currentUser != null) {
        onDone()
        return
    }
    val clientId = try {
        context.getString(R.string.default_web_client_id)
    } catch (_: Exception) {
        onDone()
        return
    }
    val activity = context.findActivity() ?: run {
        onDone()
        return
    }
    val googleIdOption = GetGoogleIdOption.Builder()
        .setFilterByAuthorizedAccounts(true)
        .setServerClientId(clientId)
        .setAutoSelectEnabled(true)
        .build()
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(googleIdOption)
        .build()

    scope.launch {
        try {
            val cred = credentialManager.getCredential(activity, request).credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                Firebase.auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
            }
        } catch (_: Exception) {
            // Silent check fallback to interactive Sign-In button
        } finally {
            onDone()
        }
    }
}

private fun onGoogleSignInClicked(
    context: Context,
    credentialManager: CredentialManager,
    scope: CoroutineScope,
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit,
    onAuthCancelled: () -> Unit
) {
    val clientId = try {
        context.getString(R.string.default_web_client_id)
    } catch (_: Exception) {
        onAuthError("Sign-in configuration error: default_web_client_id is missing")
        return
    }
    val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(signInOption)
        .build()

    scope.launch {
        try {
            val activity = context.findActivity() ?: run {
                onAuthError("Unable to open sign-in prompt from this screen")
                return@launch
            }
            val cred = credentialManager.getCredential(activity, request).credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                Firebase.auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                onAuthSuccess()
            } else {
                onAuthError("Unsupported credential type returned")
            }
        } catch (e: GetCredentialCancellationException) {
            Log.w("Auth", "Google Sign-In cancelled: ${e.message}", e)
            onAuthCancelled()
        } catch (e: Exception) {
            Log.e("Auth", "Google Sign-In failed", e)
            onAuthError(e.localizedMessage ?: "Google Sign-In failed")
        }
    }
}

suspend fun signOutGoogleAccount(context: Context) {
    val credentialManager = CredentialManager.create(context)
    withContext(NonCancellable) {
        try {
            credentialManager.clearCredentialState(ClearCredentialStateRequest())
        } catch (e: Exception) {
            Log.w("Auth", "Clear credential failed: ${e.message}")
        } finally {
            Firebase.auth.signOut()
        }
    }
}

@Composable
fun CloudAuthScreen(
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val palette = LocalObsidianPalette.current
    val credentialManager = remember { CredentialManager.create(context) }
    var isLoading by remember { mutableStateOf(false) }
    var autoTried by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        if (!autoTried) {
            autoTried = true
            attemptAutoSignIn(context, credentialManager, scope) {}
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        modifier = modifier.fillMaxSize()
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(20.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Card(
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = palette.bar),
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 500.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(72.dp)
                            .clip(CircleShape)
                            .background(palette.accent.copy(alpha = 0.16f))
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CloudDone,
                            contentDescription = null,
                            tint = palette.accent,
                            modifier = Modifier.size(38.dp)
                        )
                    }

                    Text(
                        text = "Welcome to Fast Cloud",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )

                    Text(
                        text = "Sign in once with your Google account to unlock multi-chat cloud threads, instant ring alerts, and direct notification replies across all your devices.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Surface(
                        color = MaterialTheme.colorScheme.background.copy(alpha = 0.65f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text("• Multiple separate cloud chats synced across devices", style = MaterialTheme.typography.bodySmall)
                            Text("• Instant ring alerts & inline replies from notifications", style = MaterialTheme.typography.bodySmall)
                            Text("• Private to your Google account • Local servers stay off until needed", style = MaterialTheme.typography.bodySmall)
                        }
                    }

                    if (errorText != null) {
                        Text(
                            text = errorText.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }

                    Button(
                        onClick = {
                            isLoading = true
                            errorText = null
                            onGoogleSignInClicked(
                                context = context,
                                credentialManager = credentialManager,
                                scope = scope,
                                onAuthSuccess = {
                                    isLoading = false
                                    onShowMessage("Signed in & Cloud Sync ready")
                                },
                                onAuthError = { msg ->
                                    isLoading = false
                                    errorText = msg
                                },
                                onAuthCancelled = {
                                    isLoading = false
                                }
                            )
                        },
                        enabled = !isLoading,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.accent,
                            contentColor = palette.onAccent
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("google_sign_in_button")
                    ) {
                        if (isLoading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(22.dp),
                                color = palette.onAccent,
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(Icons.Filled.CloudQueue, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Continue with Google", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

private enum class ChatFilter(val label: String) {
    ALL("All"),
    UNREAD("Unread"),
    PINNED("Pinned")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CloudChatsTab(
    user: FirebaseUser,
    viewModel: CloudSyncViewModel,
    chatVisualsMap: Map<String, ChatVisuals>,
    onUpdateChatVisual: (String, ChatVisuals) -> Unit,
    onOpenChat: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val palette = LocalObsidianPalette.current

    val chatsState by viewModel.chatsState.collectAsStateWithLifecycle()
    val messagesState by viewModel.messagesState.collectAsStateWithLifecycle()
    val devices by viewModel.devicesState.collectAsStateWithLifecycle()

    var searchExpanded by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableStateOf(ChatFilter.ALL) }
    var overflowMenuOpen by remember { mutableStateOf(false) }
    var showNewChatDialog by remember { mutableStateOf(false) }
    var renamingChat by remember { mutableStateOf<CloudChat?>(null) }
    var deletingChat by remember { mutableStateOf<CloudChat?>(null) }
    var customizingChat by remember { mutableStateOf<CloudChat?>(null) }

    val allMessages = (messagesState as? CloudUiState.Success)?.data.orEmpty()
    val latestByChat = remember(allMessages) {
        allMessages.groupBy { it.chatId.ifBlank { CloudSyncRepository.CHAT_GENERAL } }
            .mapValues { (_, list) -> list.lastOrNull() }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        modifier = modifier.fillMaxSize(),
        topBar = {
            if (searchExpanded) {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = palette.bar,
                        titleContentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    title = {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text("Search chats…") },
                            singleLine = true,
                            shape = RoundedCornerShape(24.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("cloud_chats_search_input")
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = {
                            searchExpanded = false
                            searchQuery = ""
                        }) {
                            Icon(Icons.Filled.Close, contentDescription = "Close search")
                        }
                    }
                )
            } else {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = palette.bar,
                        titleContentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    title = {
                        Column {
                            Text(
                                text = "Fast",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "${devices.size.coerceAtLeast(1)} synced device(s) • ${user.email ?: user.displayName ?: "Cloud"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = { searchExpanded = true },
                            modifier = Modifier.testTag("cloud_chats_search_button")
                        ) {
                            Icon(Icons.Filled.Search, contentDescription = "Search chats")
                        }
                        Box {
                            IconButton(
                                onClick = { overflowMenuOpen = true },
                                modifier = Modifier.testTag("cloud_chats_menu_button")
                            ) {
                                Icon(Icons.Filled.MoreVert, contentDescription = "More options")
                            }
                            DropdownMenu(
                                expanded = overflowMenuOpen,
                                onDismissRequest = { overflowMenuOpen = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("New cloud chat") },
                                    leadingIcon = { Icon(Icons.Filled.AddComment, null) },
                                    onClick = {
                                        overflowMenuOpen = false
                                        showNewChatDialog = true
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Settings") },
                                    leadingIcon = { Icon(Icons.Filled.Settings, null) },
                                    onClick = {
                                        overflowMenuOpen = false
                                        onOpenSettings()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Sign out") },
                                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.Logout, null) },
                                    onClick = {
                                        overflowMenuOpen = false
                                        scope.launch { signOutGoogleAccount(context) }
                                    }
                                )
                            }
                        }
                    }
                )
            }
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showNewChatDialog = true },
                containerColor = palette.accent,
                contentColor = palette.onAccent,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.testTag("new_cloud_chat_fab")
            ) {
                Icon(Icons.Filled.AddComment, contentDescription = "New cloud chat")
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(ChatFilter.entries) { filter ->
                    val selected = selectedFilter == filter
                    FilterChip(
                        selected = selected,
                        onClick = { selectedFilter = filter },
                        label = { Text(filter.label) },
                        shape = RoundedCornerShape(50),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = palette.accentDeep,
                            selectedLabelColor = palette.accentSoftText
                        )
                    )
                }
            }

            when (val state = chatsState) {
                is CloudUiState.Loading -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = palette.accent)
                    }
                }

                is CloudUiState.Error -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Filled.ErrorOutline, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(38.dp))
                            Text(state.message, color = MaterialTheme.colorScheme.error)
                        }
                    }
                }

                is CloudUiState.Success -> {
                    val q = searchQuery.trim()
                    val filtered = state.data.filter { chat ->
                        val matchesQuery = q.isEmpty() ||
                            chat.title.contains(q, ignoreCase = true) ||
                            chat.lastMessagePreview.contains(q, ignoreCase = true)
                        val matchesFilter = when (selectedFilter) {
                            ChatFilter.ALL -> true
                            ChatFilter.UNREAD -> chat.unreadCount > 0
                            ChatFilter.PINNED -> chat.pinned
                        }
                        matchesQuery && matchesFilter
                    }

                    if (filtered.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = if (q.isEmpty()) "No chats match this filter" else "No chats found for \"$q\"",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                TextButton(onClick = { showNewChatDialog = true }) {
                                    Text("Create a new cloud chat")
                                }
                            }
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(bottom = 88.dp)
                        ) {
                            items(filtered, key = { it.id }) { chat ->
                                val latestMsg = latestByChat[chat.id]
                                val visuals = chatVisualsMap[chat.id] ?: defaultChatVisuals(chat.id)
                                CloudChatRow(
                                    chat = chat,
                                    visuals = visuals,
                                    latestMessage = latestMsg,
                                    myDeviceId = viewModel.deviceId,
                                    onClick = { onOpenChat(chat.id) },
                                    onTogglePin = { viewModel.togglePin(chat) },
                                    onToggleMute = { viewModel.toggleMute(chat) },
                                    onCustomizeAppearance = { customizingChat = chat },
                                    onRename = { renamingChat = chat },
                                    onClear = { viewModel.clearChat(chat.id) },
                                    onDelete = { deletingChat = chat }
                                )
                                HorizontalDivider(
                                    color = palette.divider.copy(alpha = 0.55f),
                                    modifier = Modifier.padding(start = 78.dp, end = 16.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showNewChatDialog) {
        ChatEditorDialog(
            dialogTitle = "New Cloud Chat",
            confirmLabel = "Create",
            initialTitle = "",
            initialSubtitle = "",
            showSubtitleField = true,
            onDismiss = { showNewChatDialog = false },
            onConfirm = { title, subtitle ->
                showNewChatDialog = false
                viewModel.createChat(title, subtitle) { newId ->
                    onUpdateChatVisual(newId, randomChatVisuals())
                    onOpenChat(newId)
                }
            }
        )
    }

    renamingChat?.let { target ->
        ChatEditorDialog(
            dialogTitle = "Rename Chat",
            confirmLabel = "Save",
            initialTitle = target.title,
            initialSubtitle = target.subtitle,
            showSubtitleField = false,
            onDismiss = { renamingChat = null },
            onConfirm = { newTitle, _ ->
                renamingChat = null
                viewModel.renameChat(target.id, newTitle)
            }
        )
    }

    customizingChat?.let { target ->
        val currentVisuals = chatVisualsMap[target.id] ?: defaultChatVisuals(target.id)
        ChatAppearanceDialog(
            chatTitle = target.title.ifBlank { "Cloud Chat" },
            initialVisuals = currentVisuals,
            onDismiss = { customizingChat = null },
            onSave = { updated ->
                onUpdateChatVisual(target.id, updated)
                customizingChat = null
                onShowMessage("Chat appearance updated")
            }
        )
    }

    deletingChat?.let { target ->
        AlertDialog(
            onDismissRequest = { deletingChat = null },
            title = { Text("Delete \"${target.title}\"?") },
            text = { Text("All messages inside this cloud chat will be permanently removed across your synced devices.") },
            confirmButton = {
                TextButton(onClick = {
                    deletingChat = null
                    viewModel.deleteChat(target.id)
                }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingChat = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CloudChatRow(
    chat: CloudChat,
    visuals: ChatVisuals,
    latestMessage: CloudMessage?,
    myDeviceId: String,
    onClick: () -> Unit,
    onTogglePin: () -> Unit,
    onToggleMute: () -> Unit,
    onCustomizeAppearance: () -> Unit,
    onRename: () -> Unit,
    onClear: () -> Unit,
    onDelete: () -> Unit
) {
    val palette = LocalObsidianPalette.current
    var menuOpen by remember { mutableStateOf(false) }
    val tsMillis = (chat.updatedAt ?: chat.createdAt ?: Timestamp.now()).toDate().time
    val isLastMine = latestMessage != null && latestMessage.senderDeviceId == myDeviceId

    Box {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = { menuOpen = true }
                )
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .testTag("cloud_chat_row_${chat.id}"),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ChatAvatarBadge(
                visuals = visuals,
                size = 50.dp,
                onClick = onCustomizeAppearance
            )

            Spacer(modifier = Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BidiText(
                        text = chat.title.ifBlank { "Cloud Chat" },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = formatTimeShort(tsMillis),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (chat.unreadCount > 0) palette.accent else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (isLastMine) {
                        Icon(
                            imageVector = Icons.Filled.DoneAll,
                            contentDescription = "Synced",
                            tint = palette.readTick,
                            modifier = Modifier
                                .size(16.dp)
                                .padding(end = 4.dp)
                        )
                    }
                    BidiText(
                        text = chat.lastMessagePreview.ifBlank { chat.subtitle.ifBlank { "No messages yet" } },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    if (chat.muted) {
                        Icon(
                            imageVector = Icons.Filled.NotificationsOff,
                            contentDescription = "Muted",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                    }
                    if (chat.pinned) {
                        Icon(
                            imageVector = Icons.Filled.PushPin,
                            contentDescription = "Pinned",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                    }
                    if (chat.unreadCount > 0) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(palette.accent)
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = chat.unreadCount.toString(),
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.onAccent,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }

        DropdownMenu(
            expanded = menuOpen,
            onDismissRequest = { menuOpen = false }
        ) {
            DropdownMenuItem(
                text = { Text("Customize icon & color") },
                leadingIcon = { Icon(Icons.Filled.Palette, null) },
                onClick = {
                    menuOpen = false
                    onCustomizeAppearance()
                }
            )
            DropdownMenuItem(
                text = { Text(if (chat.pinned) "Unpin chat" else "Pin chat") },
                leadingIcon = { Icon(Icons.Filled.PushPin, null) },
                onClick = {
                    menuOpen = false
                    onTogglePin()
                }
            )
            DropdownMenuItem(
                text = { Text(if (chat.muted) "Unmute notifications" else "Mute notifications") },
                leadingIcon = { Icon(Icons.Filled.NotificationsOff, null) },
                onClick = {
                    menuOpen = false
                    onToggleMute()
                }
            )
            DropdownMenuItem(
                text = { Text("Rename") },
                leadingIcon = { Icon(Icons.Filled.Edit, null) },
                onClick = {
                    menuOpen = false
                    onRename()
                }
            )
            DropdownMenuItem(
                text = { Text("Clear messages") },
                leadingIcon = { Icon(Icons.Filled.DeleteOutline, null) },
                onClick = {
                    menuOpen = false
                    onClear()
                }
            )
            if (chat.id != CloudSyncRepository.CHAT_GENERAL) {
                DropdownMenuItem(
                    text = { Text("Delete chat", color = MaterialTheme.colorScheme.error) },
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChatAppearanceDialog(
    chatTitle: String,
    initialVisuals: ChatVisuals,
    onDismiss: () -> Unit,
    onSave: (ChatVisuals) -> Unit
) {
    val palette = LocalObsidianPalette.current
    var selectedColor by remember { mutableLongStateOf(initialVisuals.colorHex) }
    var selectedEmoji by remember { mutableStateOf(initialVisuals.emoji) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Customize \"$chatTitle\"") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    ChatAvatarBadge(
                        visuals = ChatVisuals(selectedColor, selectedEmoji),
                        size = 54.dp
                    )
                    OutlinedButton(
                        onClick = {
                            val rand = randomChatVisuals(selectedEmoji)
                            selectedColor = rand.colorHex
                            selectedEmoji = rand.emoji
                        }
                    ) {
                        Icon(Icons.Filled.Shuffle, null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Randomize")
                    }
                }

                Text("Badge color", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CHAT_AVATAR_COLORS.forEach { hex ->
                        val isChosen = selectedColor == hex
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(Color(hex))
                                .border(
                                    width = if (isChosen) 2.5.dp else 1.dp,
                                    color = if (isChosen) Color.White else Color.White.copy(alpha = 0.25f),
                                    shape = CircleShape
                                )
                                .clickable { selectedColor = hex }
                        ) {
                            if (isChosen) {
                                Icon(Icons.Filled.Check, null, tint = Color.White, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }

                Text("Chat icon", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    CHAT_AVATAR_EMOJIS.forEach { emoji ->
                        val isChosen = selectedEmoji == emoji
                        Surface(
                            color = if (isChosen) palette.accentDeep else MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { selectedEmoji = emoji }
                        ) {
                            Text(
                                text = emoji,
                                fontSize = 20.sp,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(ChatVisuals(selectedColor, selectedEmoji)) }) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun ChatEditorDialog(
    dialogTitle: String,
    confirmLabel: String,
    initialTitle: String,
    initialSubtitle: String,
    showSubtitleField: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (String, String) -> Unit
) {
    var title by remember { mutableStateOf(initialTitle) }
    var subtitle by remember { mutableStateOf(initialSubtitle) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(dialogTitle) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Chat name") },
                    placeholder = { Text("e.g. Work Links, Family Photos") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("chat_editor_title_input")
                )
                if (showSubtitleField) {
                    OutlinedTextField(
                        value = subtitle,
                        onValueChange = { subtitle = it },
                        label = { Text("Description (optional)") },
                        placeholder = { Text("Notes or devices in this thread") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(title, subtitle) },
                enabled = title.trim().isNotEmpty(),
                modifier = Modifier.testTag("chat_editor_confirm_button")
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
