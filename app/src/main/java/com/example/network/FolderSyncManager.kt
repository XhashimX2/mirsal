package com.example.network

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import com.example.data.prefs.DevicePreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.util.Locale
import java.util.UUID

data class SyncFolderMapping(
    val id: String,
    val alias: String,
    val friendlyPath: String,
    val treeUriString: String? = null,
    val isInternal: Boolean = false,
    val includeSubfolders: Boolean = true
)

data class SyncFileEntry(
    val relativePath: String,
    val size: Long,
    val modifiedMs: Long
)

enum class SyncChangeKind {
    CONFLICT,
    MODIFIED,
    ADDED,
    DELETED,
    CASE_MISMATCH
}

data class SyncChangeItem(
    val id: String,
    val folderId: String,
    val relativePath: String,
    val kind: SyncChangeKind,
    val details: String,
    val phoneSize: Long?,
    val phoneModifiedMs: Long?,
    val backupFilePath: String? = null
)

data class SyncFileMeta(
    val size: Long,
    val modifiedMs: Long
)

class FolderSyncManager(
    private val context: Context,
    private val preferences: DevicePreferences
) {
    private val internalSyncDir: File by lazy {
        File(context.filesDir, "MirsalSync").apply { mkdirs() }
    }

    private val conflictBackupRoot: File by lazy {
        File(context.filesDir, "mirsal_sync_conflicts").apply { mkdirs() }
    }

    private val baselineFile: File by lazy {
        File(context.filesDir, "mirsal_sync_baseline.json")
    }

    private val _changes = MutableStateFlow<List<SyncChangeItem>>(emptyList())
    val changes: StateFlow<List<SyncChangeItem>> = _changes.asStateFlow()

    val foldersFlow: Flow<List<SyncFolderMapping>> = preferences.syncFoldersJson.map { raw ->
        ensureInternalFolderPresent(parseFoldersJson(raw))
    }

    suspend fun getFoldersOnce(): List<SyncFolderMapping> {
        val raw = preferences.getSyncFoldersJsonOnce()
        val parsed = parseFoldersJson(raw)
        val ensured = ensureInternalFolderPresent(parsed)
        if (ensured.size != parsed.size) {
            preferences.setSyncFoldersJson(encodeFoldersJson(ensured))
        }
        return ensured
    }

    suspend fun addSafFolder(uri: Uri): Result<SyncFolderMapping> = withContext(Dispatchers.IO) {
        runCatching {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            runCatching { context.contentResolver.takePersistableUriPermission(uri, flags) }

            val docId = runCatching { DocumentsContract.getTreeDocumentId(uri) }.getOrNull().orEmpty()
            val friendly = deriveFriendlyPathFromDocId(docId, uri)
            val alias = friendly.substringAfterLast('/').ifBlank { "SyncedFolder" }

            val current = getFoldersOnce().toMutableList()
            val existingIdx = current.indexOfFirst { it.treeUriString == uri.toString() }
            val mapping = SyncFolderMapping(
                id = if (existingIdx >= 0) current[existingIdx].id else "fld_${UUID.randomUUID().toString().replace("-", "").take(10)}",
                alias = alias,
                friendlyPath = friendly,
                treeUriString = uri.toString(),
                isInternal = false,
                includeSubfolders = true
            )
            if (existingIdx >= 0) {
                current[existingIdx] = mapping
            } else {
                current += mapping
            }
            preferences.setSyncFoldersJson(encodeFoldersJson(current))
            mapping
        }
    }

    suspend fun setIncludeSubfolders(folderId: String, include: Boolean) {
        val current = getFoldersOnce().map {
            if (it.id == folderId) it.copy(includeSubfolders = include) else it
        }
        preferences.setSyncFoldersJson(encodeFoldersJson(current))
    }

    suspend fun removeFolder(folderId: String) {
        val current = getFoldersOnce().filterNot { it.id == folderId && !it.isInternal }
        preferences.setSyncFoldersJson(encodeFoldersJson(current))
        _changes.value = _changes.value.filterNot { it.folderId == folderId }
    }

    suspend fun listFilesForProtocol(requestedPath: String, recursiveParam: Boolean?): List<SyncFileEntry>? {
        val folder = resolveFolder(requestedPath) ?: return null
        val recursive = recursiveParam ?: folder.includeSubfolders
        return listFilesInFolder(folder, recursive)
    }

    suspend fun readFileBytesForProtocol(requestedPath: String, relativePath: String): Pair<String, ByteArray>? =
        withContext(Dispatchers.IO) {
            val cleanRel = sanitizeRelativePath(relativePath) ?: return@withContext null
            val folder = resolveFolder(requestedPath) ?: return@withContext null

            if (folder.isInternal) {
                val root = internalSyncDir
                val target = resolveSafeFile(root, cleanRel) ?: return@withContext null
                if (!target.exists() || !target.isFile) return@withContext null
                return@withContext target.name to target.readBytes()
            }

            val treeUri = folder.treeUriString?.let(Uri::parse) ?: return@withContext null
            val docUri = findSafFileUri(treeUri, cleanRel) ?: return@withContext null
            val bytes = context.contentResolver.openInputStream(docUri)?.use { it.readBytes() }
                ?: return@withContext null
            val name = cleanRel.substringAfterLast('/')
            name to bytes
        }

    suspend fun writeFileFromProtocol(
        requestedPath: String,
        relativePath: String,
        modifiedMs: Long,
        inputStream: InputStream
    ): Result<SyncFileEntry> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanRel = sanitizeRelativePath(relativePath)
                ?: throw SecurityException("Invalid relative path")
            val folder = resolveFolder(requestedPath)
                ?: throw IllegalArgumentException("Sync folder not mapped on phone: $requestedPath")

            val tempFile = File(context.cacheDir, "sync_in_${UUID.randomUUID()}.tmp")
            val incomingSize = FileOutputStream(tempFile).use { fos ->
                var total = 0L
                val buf = ByteArray(65536)
                while (true) {
                    val read = inputStream.read(buf)
                    if (read <= 0) break
                    fos.write(buf, 0, read)
                    total += read
                }
                fos.flush()
                total
            }

            try {
                val safeModifiedMs = if (modifiedMs > 0L) modifiedMs else System.currentTimeMillis()
                detectAndStageConflictIfNeeded(folder, cleanRel, incomingSize, safeModifiedMs)

                if (folder.isInternal) {
                    val target = resolveSafeFile(internalSyncDir, cleanRel)
                        ?: throw SecurityException("Invalid file destination")
                    target.parentFile?.mkdirs()
                    FileInputStream(tempFile).use { ins ->
                        FileOutputStream(target).use { out ->
                            ins.copyTo(out, 65536)
                            out.flush()
                        }
                    }
                    target.setLastModified(safeModifiedMs)
                    val entry = SyncFileEntry(cleanRel, target.length(), safeModifiedMs)
                    updateBaselineEntry(folder.id, cleanRel, SyncFileMeta(entry.size, entry.modifiedMs))
                    entry
                } else {
                    val treeUri = folder.treeUriString?.let(Uri::parse)
                        ?: throw IllegalStateException("SAF folder permission missing")
                    val docUri = createOrOpenSafFile(treeUri, cleanRel)
                        ?: throw IllegalStateException("Failed to create file in SAF folder")
                    context.contentResolver.openOutputStream(docUri, "wt")?.use { out ->
                        FileInputStream(tempFile).use { ins ->
                            ins.copyTo(out, 65536)
                            out.flush()
                        }
                    } ?: throw IllegalStateException("Unable to open destination file stream")

                    val entry = SyncFileEntry(cleanRel, incomingSize, safeModifiedMs)
                    updateBaselineEntry(folder.id, cleanRel, SyncFileMeta(entry.size, entry.modifiedMs))
                    entry
                }
            } finally {
                tempFile.delete()
            }
        }
    }

    suspend fun deleteFileForProtocol(requestedPath: String, relativePath: String): Result<Boolean> =
        withContext(Dispatchers.IO) {
            runCatching {
                val cleanRel = sanitizeRelativePath(relativePath)
                    ?: throw SecurityException("Invalid relative path")
                val folder = resolveFolder(requestedPath)
                    ?: throw IllegalArgumentException("Sync folder not mapped on phone: $requestedPath")

                val deleted = if (folder.isInternal) {
                    val target = resolveSafeFile(internalSyncDir, cleanRel)
                        ?: throw SecurityException("Invalid path")
                    if (target.exists() && target.isFile) target.delete() else false
                } else {
                    val treeUri = folder.treeUriString?.let(Uri::parse)
                        ?: throw IllegalStateException("SAF folder permission missing")
                    val docUri = findSafFileUri(treeUri, cleanRel)
                    if (docUri != null) {
                        DocumentsContract.deleteDocument(context.contentResolver, docUri)
                    } else {
                        false
                    }
                }
                removeBaselineEntry(folder.id, cleanRel)
                deleted
            }
        }

    suspend fun scanFolderChanges(folderId: String): List<SyncChangeItem> = withContext(Dispatchers.IO) {
        val folder = getFoldersOnce().firstOrNull { it.id == folderId } ?: return@withContext emptyList()
        val currentFiles = listFilesInFolder(folder, folder.includeSubfolders)
        val currentMap = currentFiles.associateBy { it.relativePath }
        val baseline = loadBaseline()[folderId].orEmpty()
        val existingConflicts = _changes.value.filter { it.folderId == folderId && it.kind == SyncChangeKind.CONFLICT }

        val detected = mutableListOf<SyncChangeItem>()
        detected += existingConflicts

        // Detect case-insensitive duplicate filenames (e.g. Readme.md vs readme.md)
        currentFiles.groupBy { it.relativePath.lowercase(Locale.US) }
            .filter { (_, group) -> group.size > 1 }
            .forEach { (_, group) ->
                val names = group.joinToString(" vs ") { it.relativePath }
                detected += SyncChangeItem(
                    id = "case_${folderId}_${group.first().relativePath}",
                    folderId = folderId,
                    relativePath = group.first().relativePath,
                    kind = SyncChangeKind.CASE_MISMATCH,
                    details = "Case difference detected: $names",
                    phoneSize = group.first().size,
                    phoneModifiedMs = group.first().modifiedMs
                )
            }

        currentMap.forEach { (rel, entry) ->
            val base = baseline[rel]
            if (base == null) {
                detected += SyncChangeItem(
                    id = "add_${folderId}_$rel",
                    folderId = folderId,
                    relativePath = rel,
                    kind = SyncChangeKind.ADDED,
                    details = "New file on phone (${entry.size} B)",
                    phoneSize = entry.size,
                    phoneModifiedMs = entry.modifiedMs
                )
            } else if (base.size != entry.size || kotlin.math.abs(base.modifiedMs - entry.modifiedMs) > 2000L) {
                detected += SyncChangeItem(
                    id = "mod_${folderId}_$rel",
                    folderId = folderId,
                    relativePath = rel,
                    kind = SyncChangeKind.MODIFIED,
                    details = "Modified locally (was ${base.size} B, now ${entry.size} B)",
                    phoneSize = entry.size,
                    phoneModifiedMs = entry.modifiedMs
                )
            }
        }

        baseline.forEach { (rel, _) ->
            if (!currentMap.containsKey(rel)) {
                detected += SyncChangeItem(
                    id = "del_${folderId}_$rel",
                    folderId = folderId,
                    relativePath = rel,
                    kind = SyncChangeKind.DELETED,
                    details = "Missing from phone since last baseline",
                    phoneSize = null,
                    phoneModifiedMs = null
                )
            }
        }

        val otherFolders = _changes.value.filter { it.folderId != folderId }
        val merged = otherFolders + detected
        _changes.value = merged
        detected
    }

    suspend fun acceptBaselineForFolder(folderId: String) = withContext(Dispatchers.IO) {
        val folder = getFoldersOnce().firstOrNull { it.id == folderId } ?: return@withContext
        val entries = listFilesInFolder(folder, folder.includeSubfolders)
        val allBaseline = loadBaseline().toMutableMap()
        allBaseline[folderId] = entries.associate {
            it.relativePath to SyncFileMeta(it.size, it.modifiedMs)
        }.toMutableMap()
        saveBaseline(allBaseline)
        _changes.value = _changes.value.filterNot { it.folderId == folderId && it.kind != SyncChangeKind.CONFLICT }
    }

    suspend fun resolveConflictKeepPhoneBackup(item: SyncChangeItem): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val backupPath = item.backupFilePath ?: error("Backup copy not found")
            val backupFile = File(backupPath)
            if (!backupFile.exists()) error("Backup copy missing")
            val folder = getFoldersOnce().firstOrNull { it.id == item.folderId }
                ?: error("Folder not found")

            val mod = item.phoneModifiedMs ?: backupFile.lastModified()
            if (folder.isInternal) {
                val target = resolveSafeFile(internalSyncDir, item.relativePath) ?: error("Invalid path")
                target.parentFile?.mkdirs()
                FileInputStream(backupFile).use { ins ->
                    FileOutputStream(target).use { out -> ins.copyTo(out, 65536) }
                }
                target.setLastModified(mod)
                updateBaselineEntry(folder.id, item.relativePath, SyncFileMeta(target.length(), mod))
            } else {
                val treeUri = folder.treeUriString?.let(Uri::parse) ?: error("SAF URI missing")
                val docUri = createOrOpenSafFile(treeUri, item.relativePath) ?: error("Unable to open SAF file")
                context.contentResolver.openOutputStream(docUri, "wt")?.use { out ->
                    FileInputStream(backupFile).use { ins -> ins.copyTo(out, 65536) }
                } ?: error("Write stream unavailable")
                updateBaselineEntry(folder.id, item.relativePath, SyncFileMeta(backupFile.length(), mod))
            }
            backupFile.delete()
            _changes.value = _changes.value.filterNot { it.id == item.id }
        }
    }

    suspend fun resolveConflictKeepPcVersion(item: SyncChangeItem): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            item.backupFilePath?.let { runCatching { File(it).delete() } }
            _changes.value = _changes.value.filterNot { it.id == item.id }
        }
    }

    suspend fun dismissChangeItem(itemId: String) {
        _changes.value = _changes.value.filterNot { it.id == itemId }
    }

    private suspend fun resolveFolder(rawPath: String): SyncFolderMapping? {
        val folders = getFoldersOnce()
        val normalized = normalizeIncomingPath(rawPath)
        if (normalized.isEmpty()) {
            return folders.firstOrNull { it.isInternal } ?: folders.firstOrNull()
        }

        // 1. Exact URI or friendlyPath or internal absolute path
        folders.firstOrNull {
            it.treeUriString == rawPath ||
                normalizeIncomingPath(it.friendlyPath).equals(normalized, ignoreCase = true) ||
                normalizeIncomingPath(it.alias).equals(normalized, ignoreCase = true) ||
                (it.isInternal && normalizeIncomingPath(internalSyncDir.absolutePath).equals(normalized, ignoreCase = true))
        }?.let { return it }

        // 2. Suffix match (e.g. "Documents/Notes" matching "/storage/emulated/0/Documents/Notes")
        folders.firstOrNull {
            val friendlyNorm = normalizeIncomingPath(it.friendlyPath)
            friendlyNorm.endsWith("/$normalized", ignoreCase = true) ||
                normalized.endsWith("/$friendlyNorm", ignoreCase = true)
        }?.let { return it }

        // 3. Fallback to internal default if named "MirsalSync"
        if (normalized.equals("MirsalSync", ignoreCase = true)) {
            return folders.firstOrNull { it.isInternal }
        }
        return null
    }

    private suspend fun listFilesInFolder(folder: SyncFolderMapping, recursive: Boolean): List<SyncFileEntry> =
        withContext(Dispatchers.IO) {
            val baseline = loadBaseline()[folder.id].orEmpty()
            if (folder.isInternal) {
                val results = mutableListOf<SyncFileEntry>()
                collectInternalFiles(internalSyncDir, "", recursive, results)
                results.sortedBy { it.relativePath.lowercase(Locale.US) }
            } else {
                val treeUri = folder.treeUriString?.let(Uri::parse) ?: return@withContext emptyList()
                val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
                    ?: return@withContext emptyList()
                val results = mutableListOf<SyncFileEntry>()
                collectSafFiles(treeUri, rootDocId, "", recursive, baseline, results)
                results.sortedBy { it.relativePath.lowercase(Locale.US) }
            }
        }

    private fun collectInternalFiles(
        dir: File,
        prefix: String,
        recursive: Boolean,
        out: MutableList<SyncFileEntry>
    ) {
        val children = dir.listFiles() ?: return
        for (child in children) {
            if (child.name.startsWith(".mirsal_")) continue
            val rel = if (prefix.isEmpty()) child.name else "$prefix/${child.name}"
            if (child.isDirectory) {
                if (recursive) collectInternalFiles(child, rel, true, out)
            } else if (child.isFile) {
                out += SyncFileEntry(
                    relativePath = rel.replace('\\', '/'),
                    size = child.length(),
                    modifiedMs = child.lastModified()
                )
            }
        }
    }

    private fun collectSafFiles(
        treeUri: Uri,
        parentDocId: String,
        prefix: String,
        recursive: Boolean,
        baseline: Map<String, SyncFileMeta>,
        out: MutableList<SyncFileEntry>
    ) {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED
        )
        context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
            val idCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mimeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
            val sizeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
            val modCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)

            while (cursor.moveToNext()) {
                val docId = if (idCol >= 0) cursor.getString(idCol) else continue
                val name = if (nameCol >= 0) cursor.getString(nameCol) ?: continue else continue
                if (name.startsWith(".mirsal_")) continue
                val mime = if (mimeCol >= 0) cursor.getString(mimeCol) ?: "" else ""
                val size = if (sizeCol >= 0) cursor.getLong(sizeCol) else 0L
                val osMod = if (modCol >= 0) cursor.getLong(modCol) else 0L

                val rel = if (prefix.isEmpty()) name else "$prefix/$name"
                if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                    if (recursive) collectSafFiles(treeUri, docId, rel, true, baseline, out)
                } else {
                    val base = baseline[rel]
                    // Preserve exact PC-supplied modifiedMs when file size hasn't changed locally
                    val effectiveMod = if (base != null && base.size == size) base.modifiedMs else osMod
                    out += SyncFileEntry(
                        relativePath = rel.replace('\\', '/'),
                        size = size,
                        modifiedMs = effectiveMod
                    )
                }
            }
        }
    }

    private fun findSafFileUri(treeUri: Uri, relativePath: String): Uri? {
        val segments = relativePath.split('/').filter { it.isNotBlank() }
        if (segments.isEmpty()) return null
        var currentDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull() ?: return null

        for (i in segments.indices) {
            val targetName = segments[i]
            val expectDir = i < segments.lastIndex
            val child = findChildSafDoc(treeUri, currentDocId, targetName) ?: return null
            if (expectDir && child.mimeType != DocumentsContract.Document.MIME_TYPE_DIR) return null
            if (!expectDir && child.mimeType == DocumentsContract.Document.MIME_TYPE_DIR) return null
            currentDocId = child.docId
        }
        return DocumentsContract.buildDocumentUriUsingTree(treeUri, currentDocId)
    }

    private fun createOrOpenSafFile(treeUri: Uri, relativePath: String): Uri? {
        val segments = relativePath.split('/').filter { it.isNotBlank() }
        if (segments.isEmpty()) return null
        var currentDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull() ?: return null

        for (i in 0 until segments.lastIndex) {
            val dirName = segments[i]
            val existing = findChildSafDoc(treeUri, currentDocId, dirName)
            currentDocId = if (existing != null && existing.mimeType == DocumentsContract.Document.MIME_TYPE_DIR) {
                existing.docId
            } else {
                val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, currentDocId)
                val createdUri = DocumentsContract.createDocument(
                    context.contentResolver,
                    parentUri,
                    DocumentsContract.Document.MIME_TYPE_DIR,
                    dirName
                ) ?: return null
                DocumentsContract.getDocumentId(createdUri)
            }
        }

        val fileName = segments.last()
        val existingFile = findChildSafDoc(treeUri, currentDocId, fileName)
        if (existingFile != null) {
            return DocumentsContract.buildDocumentUriUsingTree(treeUri, existingFile.docId)
        }
        val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, currentDocId)
        return DocumentsContract.createDocument(
            context.contentResolver,
            parentUri,
            "application/octet-stream",
            fileName
        )
    }

    private data class SafDocInfo(val docId: String, val mimeType: String, val size: Long, val modifiedMs: Long)

    private fun findChildSafDoc(treeUri: Uri, parentDocId: String, name: String): SafDocInfo? {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED
        )
        context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
            val idCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mimeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
            val sizeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
            val modCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
            while (cursor.moveToNext()) {
                val disp = if (nameCol >= 0) cursor.getString(nameCol) else null
                if (disp == name) {
                    return SafDocInfo(
                        docId = if (idCol >= 0) cursor.getString(idCol) else "",
                        mimeType = if (mimeCol >= 0) cursor.getString(mimeCol) ?: "" else "",
                        size = if (sizeCol >= 0) cursor.getLong(sizeCol) else 0L,
                        modifiedMs = if (modCol >= 0) cursor.getLong(modCol) else 0L
                    )
                }
            }
        }
        return null
    }

    private fun detectAndStageConflictIfNeeded(
        folder: SyncFolderMapping,
        relPath: String,
        incomingSize: Long,
        incomingModMs: Long
    ) {
        val base = loadBaseline()[folder.id]?.get(relPath) ?: return
        var currentSize = -1L
        var currentMod = -1L
        var currentBytes: ByteArray? = null

        if (folder.isInternal) {
            val f = resolveSafeFile(internalSyncDir, relPath)
            if (f != null && f.exists() && f.isFile) {
                currentSize = f.length()
                currentMod = f.lastModified()
                val locallyModified = currentSize != base.size || kotlin.math.abs(currentMod - base.modifiedMs) > 2000L
                val differsFromIncoming = currentSize != incomingSize || kotlin.math.abs(currentMod - incomingModMs) > 2000L
                if (locallyModified && differsFromIncoming) {
                    currentBytes = runCatching { f.readBytes() }.getOrNull()
                }
            }
        } else {
            val treeUri = folder.treeUriString?.let(Uri::parse)
            val docUri = treeUri?.let { findSafFileUri(it, relPath) }
            if (docUri != null) {
                context.contentResolver.query(
                    docUri,
                    arrayOf(DocumentsContract.Document.COLUMN_SIZE, DocumentsContract.Document.COLUMN_LAST_MODIFIED),
                    null, null, null
                )?.use { c ->
                    if (c.moveToFirst()) {
                        currentSize = c.getLong(0)
                        currentMod = c.getLong(1)
                    }
                }
                val locallyModified = currentSize >= 0 && currentSize != base.size
                val differsFromIncoming = currentSize != incomingSize
                if (locallyModified && differsFromIncoming) {
                    currentBytes = runCatching {
                        context.contentResolver.openInputStream(docUri)?.use { it.readBytes() }
                    }.getOrNull()
                }
            }
        }

        if (currentBytes != null) {
            val backup = File(conflictBackupRoot, "${folder.id}_${UUID.randomUUID().toString().take(8)}_${relPath.substringAfterLast('/')}")
            runCatching { backup.writeBytes(currentBytes) }
            val conflict = SyncChangeItem(
                id = "conflict_${folder.id}_${relPath}_${System.currentTimeMillis()}",
                folderId = folder.id,
                relativePath = relPath,
                kind = SyncChangeKind.CONFLICT,
                details = "Modified locally ($currentSize B) before PC overwrite ($incomingSize B). Choose which version to keep.",
                phoneSize = currentSize,
                phoneModifiedMs = currentMod,
                backupFilePath = backup.absolutePath
            )
            _changes.value = _changes.value + conflict
        }
    }

    private fun ensureInternalFolderPresent(list: List<SyncFolderMapping>): List<SyncFolderMapping> {
        if (list.any { it.isInternal }) return list
        val internalMapping = SyncFolderMapping(
            id = "internal_mirsal_sync",
            alias = "MirsalSync",
            friendlyPath = "/MirsalSync",
            treeUriString = null,
            isInternal = true,
            includeSubfolders = true
        )
        return listOf(internalMapping) + list
    }

    private fun deriveFriendlyPathFromDocId(docId: String, uri: Uri): String {
        if (docId.startsWith("primary:", ignoreCase = true)) {
            val sub = docId.substringAfter(':').trimStart('/')
            return if (sub.isEmpty()) "/storage/emulated/0" else "/storage/emulated/0/$sub"
        }
        if (docId.contains(':')) {
            val vol = docId.substringBefore(':')
            val sub = docId.substringAfter(':').trimStart('/')
            return if (sub.isEmpty()) "/storage/$vol" else "/storage/$vol/$sub"
        }
        return uri.lastPathSegment?.substringAfter(':')?.let { "/$it" } ?: "/SharedFolder"
    }

    private fun loadBaseline(): MutableMap<String, MutableMap<String, SyncFileMeta>> {
        if (!baselineFile.exists()) return mutableMapOf()
        return runCatching {
            val root = JSONObject(baselineFile.readText())
            val out = mutableMapOf<String, MutableMap<String, SyncFileMeta>>()
            val fKeys = root.keys()
            while (fKeys.hasNext()) {
                val fid = fKeys.next()
                val obj = root.optJSONObject(fid) ?: continue
                val map = mutableMapOf<String, SyncFileMeta>()
                val rKeys = obj.keys()
                while (rKeys.hasNext()) {
                    val rel = rKeys.next()
                    val m = obj.optJSONObject(rel) ?: continue
                    map[rel] = SyncFileMeta(m.optLong("s", 0L), m.optLong("m", 0L))
                }
                out[fid] = map
            }
            out
        }.getOrDefault(mutableMapOf())
    }

    @Synchronized
    private fun updateBaselineEntry(folderId: String, relPath: String, meta: SyncFileMeta) {
        val all = loadBaseline()
        val map = all.getOrPut(folderId) { mutableMapOf() }
        map[relPath] = meta
        saveBaseline(all)
    }

    @Synchronized
    private fun removeBaselineEntry(folderId: String, relPath: String) {
        val all = loadBaseline()
        all[folderId]?.remove(relPath)
        saveBaseline(all)
    }

    private fun saveBaseline(all: Map<String, Map<String, SyncFileMeta>>) {
        val root = JSONObject()
        all.forEach { (fid, files) ->
            val obj = JSONObject()
            files.forEach { (rel, meta) ->
                obj.put(rel, JSONObject().apply {
                    put("s", meta.size)
                    put("m", meta.modifiedMs)
                })
            }
            root.put(fid, obj)
        }
        runCatching { baselineFile.writeText(root.toString()) }
    }

    private fun parseFoldersJson(raw: String): List<SyncFolderMapping> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    add(
                        SyncFolderMapping(
                            id = o.optString("id"),
                            alias = o.optString("alias"),
                            friendlyPath = o.optString("friendlyPath"),
                            treeUriString = o.optString("treeUriString").takeIf { it.isNotBlank() },
                            isInternal = o.optBoolean("isInternal", false),
                            includeSubfolders = o.optBoolean("includeSubfolders", true)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun encodeFoldersJson(list: List<SyncFolderMapping>): String {
        val arr = JSONArray()
        list.forEach { f ->
            arr.put(JSONObject().apply {
                put("id", f.id)
                put("alias", f.alias)
                put("friendlyPath", f.friendlyPath)
                put("treeUriString", f.treeUriString ?: "")
                put("isInternal", f.isInternal)
                put("includeSubfolders", f.includeSubfolders)
            })
        }
        return arr.toString()
    }

    companion object {
        fun normalizeIncomingPath(raw: String): String {
            return raw.replace('\\', '/').trim().trimEnd('/')
        }

        /**
         * Normalizes and validates a relative path against traversal attacks (`..`, null bytes, leading slash).
         */
        fun sanitizeRelativePath(raw: String): String? {
            if (raw.contains('\u0000')) return null
            val normalized = raw.replace('\\', '/').trim().trimStart('/')
            if (normalized.isEmpty()) return null
            val parts = normalized.split('/')
            if (parts.any { it.isEmpty() || it == "." || it == ".." }) return null
            return parts.joinToString("/")
        }

        fun resolveSafeFile(rootDir: File, cleanRelativePath: String): File? {
            val candidate = File(rootDir, cleanRelativePath)
            val rootCanonical = rootDir.canonicalPath
            val candCanonical = candidate.canonicalPath
            if (candCanonical != rootCanonical && !candCanonical.startsWith(rootCanonical + File.separator)) {
                return null
            }
            return candidate
        }
    }
}
