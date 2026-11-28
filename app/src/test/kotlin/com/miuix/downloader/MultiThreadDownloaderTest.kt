package com.miuix.downloader

import com.miuix.downloader.engine.MultiThreadDownloader
import com.miuix.downloader.model.DownloadDefaults
import com.miuix.downloader.model.DownloadStatus
import com.miuix.downloader.model.DownloadTask
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.net.InetSocketAddress
import java.security.MessageDigest
import java.util.Random
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

class MultiThreadDownloaderTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var server: HttpServer
    private lateinit var payload: ByteArray
    private lateinit var payloadSha256: ByteArray
    private val receivedUserAgents = CopyOnWriteArrayList<String>()
    private val receivedRanges = CopyOnWriteArrayList<String>()
    private val allowRange = AtomicBoolean(true)
    private val slowChunkDelayMs = java.util.concurrent.atomic.AtomicLong(0L)

    @Before
    fun setUp() {
        payload = ByteArray(1024 * 1024) // 1 MiB deterministic random payload
        Random(42L).nextBytes(payload)
        payloadSha256 = sha256(payload)

        receivedUserAgents.clear()
        receivedRanges.clear()
        allowRange.set(true)
        slowChunkDelayMs.set(0L)

        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.executor = Executors.newFixedThreadPool(16)
        server.createContext("/archive.bin") { exchange ->
            exchange.requestHeaders.getFirst("User-Agent")?.let { receivedUserAgents.add(it) }
            val rangeHeader = exchange.requestHeaders.getFirst("Range")
            if (rangeHeader != null) {
                receivedRanges.add(rangeHeader)
            }

            exchange.responseHeaders.add("Content-Disposition", """attachment; filename="payload-test.bin"""")

            if (allowRange.get() && rangeHeader != null && rangeHeader.startsWith("bytes=")) {
                val rangeSpec = rangeHeader.removePrefix("bytes=").split("-")
                val start = rangeSpec[0].toLong().coerceIn(0L, payload.size.toLong() - 1L)
                val end = rangeSpec.getOrNull(1)?.toLongOrNull()
                    ?.coerceIn(start, payload.size.toLong() - 1L)
                    ?: (payload.size.toLong() - 1L)
                val length = (end - start + 1L).toInt()

                exchange.responseHeaders.add("Accept-Ranges", "bytes")
                exchange.responseHeaders.add("Content-Range", "bytes $start-$end/${payload.size}")
                exchange.sendResponseHeaders(206, length.toLong())

                exchange.responseBody.use { out ->
                    val delayMs = slowChunkDelayMs.get()
                    if (delayMs <= 0L) {
                        out.write(payload, start.toInt(), length)
                    } else {
                        var written = 0
                        val step = 16 * 1024
                        while (written < length) {
                            val chunk = minOf(step, length - written)
                            out.write(payload, start.toInt() + written, chunk)
                            out.flush()
                            written += chunk
                            Thread.sleep(delayMs)
                        }
                    }
                }
            } else {
                exchange.sendResponseHeaders(200, payload.size.toLong())
                exchange.responseBody.use { out ->
                    out.write(payload)
                }
            }
        }
        server.start()
    }

    @After
    fun tearDown() {
        server.stop(0)
    }

    @Test
    fun multiThreadDownload_usesDefaultAria2UaAndSplitsInto8Segments() = runBlocking {
        val downloader = MultiThreadDownloader(
            minSplitSizeBytes = 128L * 1024L,
            minChunkBytes = 32L * 1024L,
        )
        val outDir = tempFolder.newFolder("out8")
        val targetFile = File(outDir, "archive.bin")
        val task = DownloadTask(
            id = "task-8",
            url = "http://127.0.0.1:${server.address.port}/archive.bin",
            fileName = MultiThreadDownloader.PENDING_FILENAME,
            savePath = targetFile.absolutePath,
            tempFilePath = File(outDir, "archive.bin.part").absolutePath,
            threadCount = 8,
            // Verify default UA is aria2
        )

        val result = downloader.download(task) {}

        assertEquals(DownloadStatus.COMPLETED, result.status)
        assertEquals("payload-test.bin", result.fileName)
        assertEquals(payload.size.toLong(), result.totalBytes)
        assertEquals(8, result.segments.size)
        assertTrue(result.supportsRange)

        // Every HTTP request must carry the default aria2 User-Agent
        assertTrue(receivedUserAgents.isNotEmpty())
        assertTrue(
            "Expected all requests to use ${DownloadDefaults.ARIA2_USER_AGENT}, got: $receivedUserAgents",
            receivedUserAgents.all { it == DownloadDefaults.ARIA2_USER_AGENT },
        )

        // Probe (bytes=0-0) + 8 distinct chunk ranges
        assertTrue(receivedRanges.contains("bytes=0-0"))
        assertEquals(9, receivedRanges.size)

        val downloadedFile = File(result.savePath)
        assertTrue(downloadedFile.exists())
        assertArrayEquals(payloadSha256, sha256(downloadedFile.readBytes()))
    }

    @Test
    fun pauseAndResume_resumesFromByteOffsetAndSupportsDynamicThreadIncrease() = runBlocking {
        slowChunkDelayMs.set(25L)

        val downloader = MultiThreadDownloader(
            minSplitSizeBytes = 128L * 1024L,
            minChunkBytes = 32L * 1024L,
        )
        val outDir = tempFolder.newFolder("resume")
        val targetFile = File(outDir, "resume.bin")
        val initial = DownloadTask(
            id = "task-resume",
            url = "http://127.0.0.1:${server.address.port}/archive.bin",
            fileName = "resume.bin",
            savePath = targetFile.absolutePath,
            tempFilePath = File(outDir, "resume.bin.part").absolutePath,
            threadCount = 2,
            userAgent = "aria2/1.37.0",
        )

        var latestPausedSnapshot = initial
        val job = launch {
            try {
                downloader.download(initial) { snap ->
                    latestPausedSnapshot = snap
                }
            } catch (_: CancellationException) {
                // Expected on pause
            }
        }

        // Wait until some bytes have been downloaded, then cancel (pause)
        val deadline = System.currentTimeMillis() + 5_000L
        while (latestPausedSnapshot.downloadedBytes < 64 * 1024L && System.currentTimeMillis() < deadline) {
            kotlinx.coroutines.delay(40L)
        }
        job.cancel()
        job.join()

        assertTrue("Expected partial progress before pause", latestPausedSnapshot.downloadedBytes > 0L)
        assertTrue("Expected partial progress < total", latestPausedSnapshot.downloadedBytes < payload.size.toLong())

        // Remove delay and resume with increased thread count (2 -> 6 threads)
        slowChunkDelayMs.set(0L)
        val resumedInput = latestPausedSnapshot.copy(threadCount = 6)
        val completed = downloader.download(resumedInput) {}

        assertEquals(DownloadStatus.COMPLETED, completed.status)
        assertTrue("Expected segment rebalance > 2 segments", completed.segments.size > 2)
        assertArrayEquals(payloadSha256, sha256(File(completed.savePath).readBytes()))
    }

    @Test
    fun singleStreamFallback_succeedsWhenServerIgnoresRange() = runBlocking {
        allowRange.set(false)
        val downloader = MultiThreadDownloader()
        val outDir = tempFolder.newFolder("fallback")
        val targetFile = File(outDir, "single.bin")
        val task = DownloadTask(
            id = "task-single",
            url = "http://127.0.0.1:${server.address.port}/archive.bin",
            fileName = "single.bin",
            savePath = targetFile.absolutePath,
            tempFilePath = File(outDir, "single.bin.part").absolutePath,
            threadCount = 16,
        )

        val result = downloader.download(task) {}

        assertEquals(DownloadStatus.COMPLETED, result.status)
        assertFalse(result.supportsRange)
        assertArrayEquals(payloadSha256, sha256(File(result.savePath).readBytes()))
        assertTrue(receivedUserAgents.all { it == DownloadDefaults.ARIA2_USER_AGENT })
    }

    private fun sha256(bytes: ByteArray): ByteArray =
        MessageDigest.getInstance("SHA-256").digest(bytes)
}
