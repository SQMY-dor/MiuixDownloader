package com.miuix.downloader.engine

import com.miuix.downloader.util.FormatUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

data class ProbeResult(
    val resolvedUrl: String,
    val fileName: String,
    val totalBytes: Long,
    val supportsRange: Boolean,
    val mimeType: String? = null,
)

class HttpProbe(
    private val client: OkHttpClient,
) {
    private val contentRangeTotalRegex = Regex("""bytes\s+\d+-\d+/(\d+|\*)""", RegexOption.IGNORE_CASE)
    private val contentRangeUnsatisfiableRegex = Regex("""bytes\s+\*/(\d+)""", RegexOption.IGNORE_CASE)

    /**
     * Probes the target URL using a 1-byte Range GET request (`bytes=0-0`) first,
     * which reliably reveals both `Content-Length` and true byte-range support even on
     * servers or presigned CDNs that disallow `HEAD` requests.
     */
    suspend fun probe(
        url: String,
        userAgent: String,
    ): ProbeResult = withContext(Dispatchers.IO) {
        val rangeRequest = Request.Builder()
            .url(url)
            .get()
            .header("User-Agent", userAgent)
            .header("Accept-Encoding", "identity")
            .header("Range", "bytes=0-0")
            .build()

        client.newCall(rangeRequest).execute().use { response ->
            val resolvedUrl = response.request.url.toString()
            val contentDisposition = response.header("Content-Disposition")
            val mimeType = response.header("Content-Type")?.substringBefore(';')?.trim()
            val fileName = FormatUtils.parseContentDispositionFileName(contentDisposition)
                ?: FormatUtils.extractFileNameFromUrl(resolvedUrl)

            when (response.code) {
                206 -> {
                    val contentRange = response.header("Content-Range")
                    val totalFromRange = parseTotalFromContentRange(contentRange)
                    val totalBytes = totalFromRange ?: -1L
                    ProbeResult(
                        resolvedUrl = resolvedUrl,
                        fileName = fileName,
                        totalBytes = totalBytes,
                        supportsRange = totalBytes > 0L,
                        mimeType = mimeType,
                    )
                }

                in 200..299 -> {
                    val contentLength = response.header("Content-Length")?.toLongOrNull() ?: -1L
                    // Server ignored `Range: bytes=0-0` and returned full 200 OK.
                    // Do not treat it as multi-range capable so we don't risk duplicate full downloads.
                    ProbeResult(
                        resolvedUrl = resolvedUrl,
                        fileName = fileName,
                        totalBytes = contentLength,
                        supportsRange = false,
                        mimeType = mimeType,
                    )
                }

                416 -> {
                    // Range Not Satisfiable (often means an empty 0-byte file).
                    val totalBytes = parseUnsatisfiableTotal(response.header("Content-Range")) ?: 0L
                    ProbeResult(
                        resolvedUrl = resolvedUrl,
                        fileName = fileName,
                        totalBytes = totalBytes,
                        supportsRange = false,
                        mimeType = mimeType,
                    )
                }

                405, 501 -> probeWithHead(url, userAgent)

                else -> throw IOException("HTTP ${response.code}: ${response.message.ifBlank { "请求失败" }}")
            }
        }
    }

    private fun probeWithHead(url: String, userAgent: String): ProbeResult {
        val headRequest = Request.Builder()
            .url(url)
            .head()
            .header("User-Agent", userAgent)
            .header("Accept-Encoding", "identity")
            .build()

        client.newCall(headRequest).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("HTTP ${response.code}: ${response.message.ifBlank { "探测文件失败" }}")
            }
            val resolvedUrl = response.request.url.toString()
            val totalBytes = response.header("Content-Length")?.toLongOrNull() ?: -1L
            val acceptRanges = response.header("Accept-Ranges")
            val supportsRange = totalBytes > 0L && acceptRanges.equals("bytes", ignoreCase = true)
            val fileName = FormatUtils.parseContentDispositionFileName(response.header("Content-Disposition"))
                ?: FormatUtils.extractFileNameFromUrl(resolvedUrl)

            return ProbeResult(
                resolvedUrl = resolvedUrl,
                fileName = fileName,
                totalBytes = totalBytes,
                supportsRange = supportsRange,
                mimeType = response.header("Content-Type")?.substringBefore(';')?.trim(),
            )
        }
    }

    private fun parseTotalFromContentRange(header: String?): Long? {
        if (header.isNullOrBlank()) return null
        val match = contentRangeTotalRegex.find(header) ?: return null
        val totalToken = match.groupValues[1]
        return if (totalToken == "*") null else totalToken.toLongOrNull()
    }

    private fun parseUnsatisfiableTotal(header: String?): Long? {
        if (header.isNullOrBlank()) return null
        val match = contentRangeUnsatisfiableRegex.find(header) ?: return null
        return match.groupValues[1].toLongOrNull()
    }
}
