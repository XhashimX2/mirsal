package com.example

import com.example.data.cloud.CloudCallStatus
import com.example.data.cloud.CloudMsgType
import com.example.data.cloud.CloudSyncRepository
import com.example.data.db.MessageType
import com.example.data.prefs.OptionalNavTab
import com.example.data.repo.ChatRepository
import com.example.network.FolderSyncManager
import com.example.ui.components.BidiTextHelper
import com.example.ui.components.MarkdownBlock
import com.example.ui.components.MarkdownLine
import com.example.ui.components.MarkdownParser
import com.example.ui.components.TextFileHelper
import com.example.ui.components.defaultChatVisuals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {
    @Test
    fun file_classification_and_formatting_are_correct() {
        assertEquals(MessageType.APK, ChatRepository.classifyMessageType("Fast_v1.0.apk", null))
        assertEquals(MessageType.IMAGE, ChatRepository.classifyMessageType("photo.jpg", "image/jpeg"))
        assertEquals(MessageType.FILE, ChatRepository.classifyMessageType("archive.zip", "application/zip"))
        assertEquals("1.00 MB", ChatRepository.formatFileSize(1024L * 1024L))
        assertEquals("10.0 MB/s", ChatRepository.formatSpeed(10L * 1024L * 1024L))
    }

    @Test
    fun cloud_enums_and_default_chat_ids_are_safe() {
        assertEquals("general", CloudSyncRepository.CHAT_GENERAL)
        assertEquals("saved_notes", CloudSyncRepository.CHAT_SAVED)
        assertEquals(CloudMsgType.IMAGE, CloudMsgType.safeParse("IMAGE"))
        assertEquals(CloudMsgType.TEXT, CloudMsgType.safeParse("UNKNOWN"))
        assertEquals(CloudCallStatus.RINGING, CloudCallStatus.safeParse("RINGING"))
        assertEquals(CloudCallStatus.ENDED, CloudCallStatus.safeParse("INVALID"))
    }

    @Test
    fun optional_navigation_tabs_cover_calls_devices_and_local() {
        val keys = OptionalNavTab.entries.map { it.key }
        assertTrue(keys.containsAll(listOf("CALLS", "DEVICES", "LOCAL")))
    }

    @Test
    fun vpn_bypass_scripts_contain_adb_forward_and_localhost_url() {
        val bat = com.example.network.VpnBypassScriptGenerator.generateWindowsBatch(9090)
        assertTrue(bat.contains("forward tcp:9090 tcp:9090"))
        assertTrue(bat.contains("http://127.0.0.1:9090"))

        val sh = com.example.network.VpnBypassScriptGenerator.generateUnixShell(9090)
        assertTrue(sh.contains("adb forward tcp:9090 tcp:9090"))
        assertTrue(sh.contains("http://127.0.0.1:9090"))
    }

    @Test
    fun bidi_text_helper_detects_direction_isolates_and_strips_cleanly() {
        assertTrue(BidiTextHelper.isRtlParagraph("مرحبا بكم في Fast Sync اليوم"))
        assertFalse(BidiTextHelper.isRtlParagraph("Open Fast Sync or copy الرابط التالي"))

        val mixed = "مرحبا Hello World! تجربة"
        val formatted = BidiTextHelper.formatBidiDisplay(mixed)
        assertTrue(formatted.contains("\u2066") && formatted.contains("\u2069"))
        assertEquals(mixed, BidiTextHelper.stripBidiControls(formatted))
    }

    @Test
    fun long_message_splitter_allows_long_messages_and_splits_above_ceiling() {
        val tenThousandChars = ("كلمة اختبار طويلة ومفيدة للتأكد من دعم الرسائل الطويلة. ").repeat(200)
        assertTrue(tenThousandChars.length > 4000)
        val singleDoc = CloudSyncRepository.splitMessageIntoChunks(tenThousandChars)
        assertEquals(1, singleDoc.size)

        val hugeChunked = CloudSyncRepository.splitMessageIntoChunks(tenThousandChars, maxLen = 4000)
        assertTrue(hugeChunked.size >= 3)
        assertTrue(hugeChunked.all { it.length <= 4000 })
    }

    @Test
    fun text_file_helper_identifies_previewable_files_and_auto_detects_extension() {
        assertTrue(TextFileHelper.isPreviewableTextFile("notes.md", null))
        assertTrue(TextFileHelper.isPreviewableTextFile("data.json", null))
        assertTrue(TextFileHelper.isPreviewableTextFile("readme.txt", "text/plain"))
        assertFalse(TextFileHelper.isPreviewableTextFile("video.mp4", "video/mp4"))

        assertTrue(TextFileHelper.isMarkdownFile("guide.md", null))
        assertTrue(TextFileHelper.isJsonFile("config.json", "application/json"))

        assertEquals("md", TextFileHelper.detectSuggestedExtension("# Heading\n- bullet"))
        assertEquals("txt", TextFileHelper.detectSuggestedExtension("Just a plain quick note"))
    }

    @Test
    fun markdown_parser_extracts_code_blocks_headings_and_lists() {
        val md = """
            # Release Notes
            - Fast **local** sync
            ```kotlin
            fun hello() = println("Hi")
            ```
            > Done
        """.trimIndent()
        val blocks = MarkdownParser.parse(md)
        val textLines = blocks.filterIsInstance<MarkdownBlock.TextSection>().flatMap { it.lines }
        assertTrue(textLines.any { it is MarkdownLine.Heading && it.level == 1 })
        assertTrue(textLines.any { it is MarkdownLine.Bullet })
        val code = blocks.filterIsInstance<MarkdownBlock.CodeBlock>().firstOrNull()
        assertEquals("kotlin", code?.language)
        assertTrue(code?.code?.contains("println") == true)
        assertTrue(textLines.any { it is MarkdownLine.Quote })
    }

    @Test
    fun folder_sync_path_sanitizer_blocks_traversal_attacks() {
        assertEquals("docs/notes/file.txt", FolderSyncManager.sanitizeRelativePath("docs\\notes\\file.txt"))
        assertEquals("readme.md", FolderSyncManager.sanitizeRelativePath("/readme.md"))
        assertNull(FolderSyncManager.sanitizeRelativePath("../secret.txt"))
        assertNull(FolderSyncManager.sanitizeRelativePath("docs/../../etc/passwd"))
        assertNull(FolderSyncManager.sanitizeRelativePath("bad\u0000name.txt"))
        assertNull(FolderSyncManager.sanitizeRelativePath(""))
    }

    @Test
    fun default_chat_visuals_are_deterministic_and_distinct() {
        val gen1 = defaultChatVisuals(CloudSyncRepository.CHAT_GENERAL)
        val gen2 = defaultChatVisuals(CloudSyncRepository.CHAT_GENERAL)
        assertEquals(gen1, gen2)
        assertEquals("💬", gen1.emoji)

        val saved = defaultChatVisuals(CloudSyncRepository.CHAT_SAVED)
        assertEquals("🔖", saved.emoji)
        assertNotEquals(gen1, saved)
    }
}
