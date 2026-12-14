package com.example

import com.example.data.db.MessageType
import com.example.data.repo.ChatRepository
import com.example.network.WebPortalHtml
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {
    @Test
    fun file_classification_and_formatting_are_correct() {
        assertEquals(MessageType.APK, ChatRepository.classifyMessageType("Mirsal_v1.0.apk", null))
        assertEquals(MessageType.IMAGE, ChatRepository.classifyMessageType("photo.jpg", "image/jpeg"))
        assertEquals(MessageType.FILE, ChatRepository.classifyMessageType("archive.zip", "application/zip"))
        assertEquals("1.00 MB", ChatRepository.formatFileSize(1024L * 1024L))
        assertEquals("10.0 MB/s", ChatRepository.formatSpeed(10L * 1024L * 1024L))
    }

    @Test
    fun web_portal_html_includes_device_and_apk_endpoint() {
        val html = WebPortalHtml.render("Pixel_Test", 8080)
        assertTrue(html.contains("Pixel_Test"))
        assertTrue(html.contains("/download/mirsal.apk"))
        assertTrue(html.contains("/download/Mirsal-VPN-Bypass.bat"))
        assertTrue(html.contains("/api/upload"))
        assertTrue(html.contains("/api/messages"))
    }

    @Test
    fun vpn_bypass_scripts_contain_adb_forward_and_localhost_url() {
        val bat = com.example.network.VpnBypassScriptGenerator.generateWindowsBatch(9090)
        assertTrue(bat.contains("forward tcp:9090 tcp:9090"))
        assertTrue(bat.contains("http://127.0.0.1:9090"))
        assertTrue(bat.contains("chrome"))

        val sh = com.example.network.VpnBypassScriptGenerator.generateUnixShell(9090)
        assertTrue(sh.contains("adb forward tcp:9090 tcp:9090"))
        assertTrue(sh.contains("http://127.0.0.1:9090"))
    }
}
