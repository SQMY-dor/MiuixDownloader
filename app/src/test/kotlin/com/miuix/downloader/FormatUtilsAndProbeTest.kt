package com.miuix.downloader

import com.miuix.downloader.util.FormatUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FormatUtilsAndProbeTest {

    @Test
    fun parseContentDisposition_rfc5987Utf8() {
        val header = """attachment; filename="fallback.zip"; filename*=UTF-8''%E6%B5%8B%E8%AF%95%E6%96%87%E4%BB%B6.zip"""
        assertEquals("测试文件.zip", FormatUtils.parseContentDispositionFileName(header))
    }

    @Test
    fun parseContentDisposition_quotedFilename() {
        val header = """attachment; filename="release-v1.0.0.apk""""
        assertEquals("release-v1.0.0.apk", FormatUtils.parseContentDispositionFileName(header))
    }

    @Test
    fun extractFileNameFromUrl_handlesQueryAndEncoding() {
        val url = "https://cdn.example.com/files/HyperOS%20ROM%202.0.zip?token=abc123"
        assertEquals("HyperOS ROM 2.0.zip", FormatUtils.extractFileNameFromUrl(url))
    }

    @Test
    fun isValidHttpUrl_validatesCorrectly() {
        assertTrue(FormatUtils.isValidHttpUrl("https://example.com/test.bin"))
        assertTrue(FormatUtils.isValidHttpUrl("http://127.0.0.1:8080/file"))
        assertFalse(FormatUtils.isValidHttpUrl("ftp://example.com/file"))
        assertFalse(FormatUtils.isValidHttpUrl("not a url"))
        assertFalse(FormatUtils.isValidHttpUrl(""))
    }

    @Test
    fun extractHttpUrl_findsLinkInSharedText() {
        val shared = "分享给你一个文件：https://downloads.example.org/app-release.apk，快来下载！"
        assertEquals("https://downloads.example.org/app-release.apk", FormatUtils.extractHttpUrl(shared))
    }

    @Test
    fun formatHelpers_formatCleanly() {
        assertEquals("512 B", FormatUtils.formatBytes(512))
        assertEquals("2.0 KB", FormatUtils.formatBytes(2048))
        assertEquals("1.50 MB", FormatUtils.formatBytes((1.5 * 1024 * 1024).toLong()))
        assertEquals("10.00 MB/s", FormatUtils.formatSpeed(10L * 1024 * 1024))
        assertEquals("01:05", FormatUtils.formatEta(65))
        assertEquals("1:01:05", FormatUtils.formatEta(3665))
    }
}
