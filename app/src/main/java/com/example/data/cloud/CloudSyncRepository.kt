package com.example.data.cloud

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Base64
import com.example.R
import com.example.data.repo.ChatRepository
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream

class CloudSyncRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    companion object {
        const val MAX_TEXT_LENGTH = 4000
        const val MAX_CLOUD_ATTACHMENT_BYTES = 500_000
        const val MAX_BASE64_LENGTH = 720_000
    }

    private fun requireUserId(): String {
        return auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("يجب تسجيل الدخول بحساب Google أولاً")
    }

    fun observeCloudMessages(userId: String): Flow<List<CloudMessage>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user changed" }
        val path = "users/$uid/cloud_messages"
        emitAll(
            db.collection("users").document(uid).collection("cloud_messages")
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        CloudMessage::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeCloudDevices(userId: String): Flow<List<CloudDevice>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user changed" }
        val path = "users/$uid/devices"
        emitAll(
            db.collection("users").document(uid).collection("devices")
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        CloudDevice::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun registerDevice(userId: String, deviceName: String): Result<Unit> {
        val cleanName = deviceName.trim().ifEmpty { "Android Device" }.take(60)
        val safeDeviceId = "android_" + (Build.MODEL + "_" + Build.DEVICE)
            .replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
            .take(64)
        val docPath = "users/$userId/devices/$safeDeviceId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch" }
            val docRef = db.collection("users").document(uid)
                .collection("devices").document(safeDeviceId)
            val existing = docRef.get().await()
            if (existing.exists()) {
                docRef.update(
                    mapOf(
                        "deviceName" to cleanName,
                        "platform" to "ANDROID",
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                docRef.set(
                    mapOf(
                        "userId" to uid,
                        "deviceName" to cleanName,
                        "platform" to "ANDROID",
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun sendCloudText(
        userId: String,
        senderDevice: String,
        text: String
    ): Result<Unit> {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return Result.failure(IllegalArgumentException("الرسالة فارغة"))
        if (trimmed.length > MAX_TEXT_LENGTH) {
            return Result.failure(IllegalArgumentException("الرسالة تتجاوز الحد الأقصى ($MAX_TEXT_LENGTH حرف)"))
        }
        val cleanDevice = senderDevice.trim().ifEmpty { "Android" }.take(60)
        val path = "users/$userId/cloud_messages"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch" }
            val docRef = db.collection("users").document(uid)
                .collection("cloud_messages").document()
            val payload = mapOf(
                "userId" to uid,
                "senderDevice" to cleanDevice,
                "msgType" to CloudMsgType.TEXT.name,
                "textContent" to trimmed,
                "fileSizeBytes" to 0L,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun sendCloudAttachment(
        context: Context,
        userId: String,
        senderDevice: String,
        uri: Uri,
        caption: String = ""
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val path = "users/$userId/cloud_messages"
        try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch" }

            val resolver = context.contentResolver
            val rawName = resolveDisplayName(context, uri).take(200)
            val mime = (resolver.getType(uri) ?: ChatRepository.guessMimeType(rawName)).take(100)
            val isImage = mime.startsWith("image/")

            val rawBytes = resolver.openInputStream(uri)?.use { it.readBytes() }
                ?: return@withContext Result.failure(IllegalStateException("تعذر قراءة الملف المحدد"))

            val finalBytes: ByteArray
            val finalMime: String
            val finalName: String

            if (isImage) {
                finalBytes = compressImageToCloudLimit(rawBytes)
                finalMime = if (finalBytes !== rawBytes) "image/jpeg" else mime
                finalName = if (finalBytes !== rawBytes && !rawName.endsWith(".jpg", true)) {
                    "${rawName.substringBeforeLast('.')}.jpg".take(200)
                } else {
                    rawName
                }
            } else {
                if (rawBytes.size > MAX_CLOUD_ATTACHMENT_BYTES) {
                    return@withContext Result.failure(
                        IllegalArgumentException(
                            "حجم الملف (${ChatRepository.formatFileSize(rawBytes.size.toLong())}) يتجاوز حد المزامنة السحابية (500 KB). استخدم النقل المحلي Wi-Fi أو USB للملفات الكبيرة."
                        )
                    )
                }
                finalBytes = rawBytes
                finalMime = mime
                finalName = rawName
            }

            if (finalBytes.size > MAX_CLOUD_ATTACHMENT_BYTES) {
                return@withContext Result.failure(
                    IllegalArgumentException("الملف لا يزال أكبر من الحد المسموح (500 KB)")
                )
            }

            val encoded = Base64.encodeToString(finalBytes, Base64.NO_WRAP)
            if (encoded.length > MAX_BASE64_LENGTH) {
                return@withContext Result.failure(IllegalArgumentException("حجم البيانات المشفرة يتجاوز الحد الأقصى"))
            }

            val cleanDevice = senderDevice.trim().ifEmpty { "Android" }.take(60)
            val cleanCaption = caption.trim().take(MAX_TEXT_LENGTH)
            val msgType = if (isImage) CloudMsgType.IMAGE.name else CloudMsgType.FILE.name

            val docRef = db.collection("users").document(uid)
                .collection("cloud_messages").document()

            @Suppress("UNCHECKED_CAST")
            val payload = mapOf(
                "userId" to uid,
                "senderDevice" to cleanDevice,
                "msgType" to msgType,
                "textContent" to cleanCaption,
                "fileName" to finalName,
                "mimeType" to finalMime,
                "fileSizeBytes" to finalBytes.size.toLong(),
                "payloadBase64" to encoded,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null } as Map<String, Any>

            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteCloudMessage(userId: String, messageId: String): Result<Unit> {
        val docPath = "users/$userId/cloud_messages/$messageId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch" }
            require(messageId.isNotBlank()) { "Invalid message id" }
            db.collection("users").document(uid)
                .collection("cloud_messages").document(messageId)
                .delete()
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun saveCloudAttachmentToDownloads(context: Context, msg: CloudMessage): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val b64 = msg.payloadBase64 ?: error("لا يوجد مرفق في هذه الرسالة")
                val bytes = Base64.decode(b64, Base64.DEFAULT)
                val name = msg.fileName ?: "mirsal_cloud_${System.currentTimeMillis()}"
                val mime = msg.mimeType ?: "application/octet-stream"

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val values = ContentValues().apply {
                        put(MediaStore.Downloads.DISPLAY_NAME, name)
                        put(MediaStore.Downloads.MIME_TYPE, mime)
                        put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/MirsalCloud")
                        put(MediaStore.Downloads.IS_PENDING, 1)
                    }
                    val resolver = context.contentResolver
                    val itemUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                        ?: error("تعذر إنشاء الملف في مجلد التنزيلات")
                    resolver.openOutputStream(itemUri)?.use { it.write(bytes) }
                    values.clear()
                    values.put(MediaStore.Downloads.IS_PENDING, 0)
                    resolver.update(itemUri, values, null, null)
                    "Downloads/MirsalCloud/$name"
                } else {
                    val dir = File(
                        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                        "MirsalCloud"
                    ).apply { mkdirs() }
                    val dest = File(dir, name)
                    FileOutputStream(dest).use { it.write(bytes) }
                    dest.absolutePath
                }
            }
        }

    private fun compressImageToCloudLimit(rawBytes: ByteArray): ByteArray {
        if (rawBytes.size <= MAX_CLOUD_ATTACHMENT_BYTES) return rawBytes
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
        var sample = 1
        while ((bounds.outWidth / sample) > 1280 || (bounds.outHeight / sample) > 1280) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val bmp = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, opts) ?: return rawBytes
        var quality = 85
        var outBytes: ByteArray
        do {
            val baos = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.JPEG, quality, baos)
            outBytes = baos.toByteArray()
            quality -= 15
        } while (outBytes.size > MAX_CLOUD_ATTACHMENT_BYTES && quality >= 25)
        bmp.recycle()
        return outBytes
    }

    private fun resolveDisplayName(context: Context, uri: Uri): String {
        if (uri.scheme == "file") return uri.lastPathSegment ?: "file"
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) return c.getString(idx) ?: "file"
            }
        }
        return uri.lastPathSegment ?: "file_${System.currentTimeMillis()}"
    }
}
