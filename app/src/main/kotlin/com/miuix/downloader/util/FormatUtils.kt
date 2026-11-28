package com.miuix.downloader.util

import java.io.File
import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.Locale

object FormatUtils {

    private val URL_REGEX = Regex("""https?://[A-Za-z0-9\-._~:/?#\[\]@!$&'()*+,;=%]+""", RegexOption.IGNORE_CASE)
    private val INVALID_FILENAME_CHARS = Regex("""[\\/:*?"<>|\u0000-\u001F]""")
    private val RFC5987_FILENAME_REGEX = Regex("""filename\*\s*=\s*(?:UTF-8''|utf-8''|[^']*''?)([^;\r\n]+)""")
    private val PLAIN_FILENAME_REGEX = Regex("""filename\s*=\s*"([^"]+)"|filename\s*=\s*([^;\r\n]+)""", RegexOption.IGNORE_CASE)

    fun formatBytes(bytes: Long): String {
        if (bytes < 0L) return "未知大小"
        if (bytes < 1024L) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024.0) return String.format(Locale.US, "%.2f MB", mb)
        val gb = mb / 1024.0
        return String.format(Locale.US, "%.2f GB", gb)
    }

    fun formatSpeed(bytesPerSec: Long): String {
        if (bytesPerSec <= 0L) return "0 B/s"
        return "${formatBytes(bytesPerSec)}/s"
    }

    fun formatEta(seconds: Long): String {
        if (seconds < 0L) return "--:--"
        val hours = seconds / 3600
        val minutes = (seconds % 3600) / 60
        val secs = seconds % 60
        return when {
            hours > 0 -> String.format(Locale.US, "%d:%02d:%02d", hours, minutes, secs)
            else -> String.format(Locale.US, "%02d:%02d", minutes, secs)
        }
    }

    fun isValidHttpUrl(raw: String): Boolean {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return false
        return try {
            val uri = URI(trimmed)
            val scheme = uri.scheme?.lowercase(Locale.US)
            (scheme == "http" || scheme == "https") && !uri.host.isNullOrBlank()
        } catch (_: Exception) {
            false
        }
    }

    fun extractHttpUrl(text: String?): String? {
        if (text.isNullOrBlank()) return null
        val match = URL_REGEX.find(text.trim()) ?: return null
        val candidate = match.value.trimEnd('.', ',', ';', ')', ']', '}')
        return candidate.takeIf { isValidHttpUrl(it) }
    }

    fun parseContentDispositionFileName(contentDisposition: String?): String? {
        if (contentDisposition.isNullOrBlank()) return null

        RFC5987_FILENAME_REGEX.find(contentDisposition)?.let { match ->
            val encoded = match.groupValues[1].trim().trim('"')
            val decoded = runCatching {
                URLDecoder.decode(encoded, StandardCharsets.UTF_8.name())
            }.getOrDefault(encoded)
            val cleaned = sanitizeFileName(decoded)
            if (cleaned.isNotBlank()) return cleaned
        }

        PLAIN_FILENAME_REGEX.find(contentDisposition)?.let { match ->
            val raw = (match.groupValues[1].ifBlank { match.groupValues[2] }).trim().trim('"')
            val decoded = runCatching {
                URLDecoder.decode(raw, StandardCharsets.UTF_8.name())
            }.getOrDefault(raw)
            val cleaned = sanitizeFileName(decoded)
            if (cleaned.isNotBlank()) return cleaned
        }

        return null
    }

    fun extractFileNameFromUrl(url: String): String {
        return try {
            val uri = URI(url.trim())
            val rawPath = uri.rawPath.orEmpty().trimEnd('/')
            val lastSegment = rawPath.substringAfterLast('/', "")
            val decoded = runCatching {
                URLDecoder.decode(lastSegment, StandardCharsets.UTF_8.name())
            }.getOrDefault(lastSegment)
            val cleaned = sanitizeFileName(decoded)
            cleaned.ifBlank { "download_${System.currentTimeMillis()}.bin" }
        } catch (_: Exception) {
            "download_${System.currentTimeMillis()}.bin"
        }
    }

    fun sanitizeFileName(raw: String): String {
        val strippedPath = raw.substringAfterLast('/').substringAfterLast('\\')
        val replaced = INVALID_FILENAME_CHARS.replace(strippedPath, "_").trim().trim('.')
        return replaced.take(180)
    }

    fun resolveUniqueFile(directory: File, desiredName: String): File {
        directory.mkdirs()
        val safeName = sanitizeFileName(desiredName).ifBlank { "download.bin" }
        var candidate = File(directory, safeName)
        if (!candidate.exists() && !File(directory, "$safeName.part").exists()) {
            return candidate
        }
        val dotIndex = safeName.lastIndexOf('.')
        val base = if (dotIndex > 0) safeName.substring(0, dotIndex) else safeName
        val ext = if (dotIndex > 0) safeName.substring(dotIndex) else ""
        var counter = 1
        while (candidate.exists() || File(directory, "${candidate.name}.part").exists()) {
            candidate = File(directory, "${base}_($counter)$ext")
            counter++
        }
        return candidate
    }
}
