package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.db.AppDatabase
import com.example.data.db.MessageSender
import com.example.data.db.MessageType
import com.example.data.repo.ChatRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `app name matches localized string`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("Fast", appName)
    }

    @Test
    fun `chat repository saves and persists text messages`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val repo = ChatRepository(context, db.chatDao())
        AppDatabase.seedDefaultWorkspaces(db.chatDao())

        repo.sendTextMessage(
            sessionId = AppDatabase.SESSION_PC_PORTAL,
            text = "مرحباً من الهاتف",
            sender = MessageSender.ME,
            senderName = "هاتفي"
        )

        val messages = repo.observeMessages(AppDatabase.SESSION_PC_PORTAL).first()
        assertEquals(1, messages.size)
        assertEquals("مرحباً من الهاتف", messages.first().textContent)

        val sessions = repo.sessions.first()
        assertTrue(sessions.any { it.id == AppDatabase.SESSION_PC_PORTAL })
        db.close()
    }

    @Test
    fun `chat repository edits messages from any sender and packages text as file`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val repo = ChatRepository(context, db.chatDao())
        AppDatabase.seedDefaultWorkspaces(db.chatDao())

        val incoming = repo.sendTextMessage(
            sessionId = AppDatabase.SESSION_PC_PORTAL,
            text = "Original incoming text",
            sender = MessageSender.PEER,
            senderName = "Other Phone"
        )
        assertTrue(repo.editMessageText(incoming, "Edited incoming text"))

        val fileRes = repo.sendTextAsFile(
            sessionId = AppDatabase.SESSION_PC_PORTAL,
            text = "{\"fast\":true}",
            fileName = "payload.json",
            mimeType = "application/json"
        )
        assertTrue(fileRes.isSuccess)
        val msgs = repo.observeMessages(AppDatabase.SESSION_PC_PORTAL).first()
        assertTrue(msgs.any { it.id == incoming.id && it.textContent == "Edited incoming text" })
        assertTrue(msgs.any { it.type == MessageType.FILE && it.fileName == "payload.json" })
        db.close()
    }

    @Test
    fun `file classification and formatting helpers work`() {
        assertEquals(MessageType.APK, ChatRepository.classifyMessageType("Fast_v1.0.apk", null))
        assertEquals(MessageType.IMAGE, ChatRepository.classifyMessageType("photo.jpg", "image/jpeg"))
        assertEquals(MessageType.FILE, ChatRepository.classifyMessageType("report.pdf", "application/pdf"))
        assertEquals("1.00 MB", ChatRepository.formatFileSize(1024L * 1024L))
        assertEquals("10.0 MB/s", ChatRepository.formatSpeed(10L * 1024L * 1024L))
    }
}
