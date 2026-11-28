package com.miuix.downloader.engine

import com.miuix.downloader.model.DownloadDefaults
import com.miuix.downloader.model.DownloadSegment
import com.miuix.downloader.model.DownloadStatus
import com.miuix.downloader.model.DownloadTask
import com.miuix.downloader.model.SegmentState
import com.miuix.downloader.util.FormatUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.RandomAccessFile
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicLongArray
import java.util.concurrent.atomic.AtomicReferenceArray
import kotlin.coroutines.coroutineContext
import kotlin.math.min

class MultiThreadDownloader(
    private val client: OkHttpClient = createDefaultClient(),
    private val minSplitSizeBytes: Long = DownloadDefaults.MIN_SPLIT_SIZE_BYTES,
    private val minChunkBytes: Long = 64L * 1024L,
) {
    private val probe = HttpProbe(client)

    /**
     * Executes a full or resumed multi-threaded download for [initialTask].
     * Emits progress snapshots via [onUpdate] and returns the completed [DownloadTask].
     * Throws [CancellationException] cleanly on pause/cancel after flushing segment states.
     */
    suspend fun download(
        initialTask: DownloadTask,
        onUpdate: (DownloadTask) -> Unit,
    ): DownloadTask = withContext(Dispatchers.IO) {
        var task = initialTask
        val existingTempFile = File(task.tempFilePath)
        val canResumeExisting = task.supportsRange &&
            task.totalBytes > 0L &&
            task.segments.isNotEmpty() &&
            existingTempFile.exists()

        if (!canResumeExisting) {
            task = task.copy(
                status = DownloadStatus.PROBING,
                speedBytesPerSec = 0L,
                etaSeconds = -1L,
                errorMessage = null,
            )
            onUpdate(task)

            val probeResult = probe.probe(task.url, task.userAgent)

            val desiredName = if (task.fileName.isBlank() || task.fileName == PENDING_FILENAME) {
                probeResult.fileName
            } else {
                task.fileName
            }

            val targetDir = File(task.savePath).parentFile ?: File(task.savePath)
            val resolvedTarget = if (task.fileName == PENDING_FILENAME) {
                FormatUtils.resolveUniqueFile(targetDir, desiredName)
            } else {
                targetDir.mkdirs()
                File(task.savePath)
            }
            val tempFile = File(resolvedTarget.parentFile, "${resolvedTarget.name}.part")

            val segments = buildSegments(
                totalBytes = probeResult.totalBytes,
                supportsRange = probeResult.supportsRange,
                requestedThreads = task.threadCount,
            )

            task = task.copy(
                resolvedUrl = probeResult.resolvedUrl,
                fileName = resolvedTarget.name,
                savePath = resolvedTarget.absolutePath,
                tempFilePath = tempFile.absolutePath,
                totalBytes = probeResult.totalBytes,
                downloadedBytes = 0L,
                supportsRange = probeResult.supportsRange,
                segments = segments,
                status = DownloadStatus.DOWNLOADING,
                errorMessage = null,
            )
            onUpdate(task)
        } else {
            val adjustedSegments = rebalanceSegmentsForThreadCount(
                segments = task.segments,
                desiredThreads = task.threadCount,
            )
            task = task.copy(
                segments = adjustedSegments,
                status = DownloadStatus.DOWNLOADING,
                speedBytesPerSec = 0L,
                etaSeconds = -1L,
                errorMessage = null,
            )
            onUpdate(task)
        }

        val tempFile = File(task.tempFilePath)
        tempFile.parentFile?.mkdirs()

        val finalTask = if (task.supportsRange && task.totalBytes > 0L && task.segments.isNotEmpty()) {
            downloadSegmented(task, tempFile, onUpdate)
        } else {
            downloadSingleStream(task, tempFile, onUpdate)
        }

        finalizeFile(tempFile, File(finalTask.savePath))

        val completedTask = finalTask.copy(
            downloadedBytes = if (finalTask.totalBytes > 0L) finalTask.totalBytes else finalTask.downloadedBytes,
            totalBytes = if (finalTask.totalBytes > 0L) finalTask.totalBytes else finalTask.downloadedBytes,
            speedBytesPerSec = 0L,
            etaSeconds = 0L,
            activeThreads = 0,
            status = DownloadStatus.COMPLETED,
            completedAt = System.currentTimeMillis(),
            errorMessage = null,
            segments = finalTask.segments.map { seg ->
                seg.copy(
                    downloadedBytes = if (seg.totalBytes > 0L) seg.totalBytes else seg.downloadedBytes,
                    state = SegmentState.COMPLETED,
                )
            },
        )
        onUpdate(completedTask)
        completedTask
    }

    internal fun buildSegments(
        totalBytes: Long,
        supportsRange: Boolean,
        requestedThreads: Int,
    ): List<DownloadSegment> {
        val clampedThreads = requestedThreads.coerceIn(
            DownloadDefaults.MIN_THREAD_COUNT,
            DownloadDefaults.MAX_THREAD_COUNT,
        )
        if (!supportsRange || totalBytes <= 0L) {
            return listOf(
                DownloadSegment(
                    index = 0,
                    startByte = 0L,
                    endByte = if (totalBytes > 0L) totalBytes - 1L else -1L,
                    downloadedBytes = 0L,
                    state = SegmentState.PENDING,
                ),
            )
        }
        val effectiveThreads = if (totalBytes < minSplitSizeBytes || clampedThreads == 1) {
            1
        } else {
            val maxBySize = (totalBytes / minChunkBytes).toInt().coerceAtLeast(1)
            min(clampedThreads, maxBySize)
        }

        val chunkSize = totalBytes / effectiveThreads
        return List(effectiveThreads) { index ->
            val start = index * chunkSize
            val end = if (index == effectiveThreads - 1) totalBytes - 1L else (start + chunkSize - 1L)
            DownloadSegment(
                index = index,
                startByte = start,
                endByte = end,
                downloadedBytes = 0L,
                state = SegmentState.PENDING,
            )
        }
    }

    /**
     * When a user increases thread count on a paused task, splits the largest remaining
     * uncompleted segment(s) so additional threads participate immediately upon resume.
     */
    internal fun rebalanceSegmentsForThreadCount(
        segments: List<DownloadSegment>,
        desiredThreads: Int,
    ): List<DownloadSegment> {
        if (segments.isEmpty()) return segments
        val clampedDesired = desiredThreads.coerceIn(
            DownloadDefaults.MIN_THREAD_COUNT,
            DownloadDefaults.MAX_THREAD_COUNT,
        )
        val mutable = segments.map { seg ->
            if (seg.isDone) seg.copy(state = SegmentState.COMPLETED) else seg.copy(state = SegmentState.PENDING)
        }.toMutableList()

        while (mutable.count { !it.isDone } < clampedDesired) {
            val candidateIdx = mutable.indices
                .filter { !mutable[it].isDone }
                .maxByOrNull { mutable[it].totalBytes - mutable[it].downloadedBytes }
                ?: break

            val candidate = mutable[candidateIdx]
            val remaining = candidate.totalBytes - candidate.downloadedBytes
            if (remaining < minChunkBytes * 2L) break

            val splitPoint = candidate.currentOffset + (remaining / 2L)
            val firstHalf = candidate.copy(endByte = splitPoint - 1L)
            val secondHalf = DownloadSegment(
                index = mutable.size,
                startByte = splitPoint,
                endByte = candidate.endByte,
                downloadedBytes = 0L,
                state = SegmentState.PENDING,
            )
            mutable[candidateIdx] = firstHalf
            mutable.add(candidateIdx + 1, secondHalf)
        }

        return mutable.mapIndexed { idx, seg -> seg.copy(index = idx) }
    }

    private suspend fun downloadSegmented(
        task: DownloadTask,
        tempFile: File,
        onUpdate: (DownloadTask) -> Unit,
    ): DownloadTask {
        // Pre-allocate file size so random-access writes never race on EOF extension.
        RandomAccessFile(tempFile, "rw").use { raf ->
            if (raf.length() != task.totalBytes) {
                raf.setLength(task.totalBytes)
            }
        }

        val initialSegments = task.segments
        val segmentCount = initialSegments.size
        val segmentDownloaded = AtomicLongArray(segmentCount)
        val segmentStates = AtomicReferenceArray<SegmentState>(segmentCount)
        val activeWorkers = AtomicInteger(0)
        val totalDownloaded = AtomicLong(0L)

        initialSegments.forEachIndexed { i, seg ->
            segmentDownloaded.set(i, seg.downloadedBytes)
            totalDownloaded.addAndGet(seg.downloadedBytes)
            segmentStates.set(i, if (seg.isDone) SegmentState.COMPLETED else SegmentState.PENDING)
        }

        fun buildSnapshot(speed: Long, eta: Long, status: DownloadStatus): DownloadTask {
            val segList = List(segmentCount) { i ->
                initialSegments[i].copy(
                    downloadedBytes = segmentDownloaded.get(i),
                    state = segmentStates.get(i),
                )
            }
            return task.copy(
                downloadedBytes = totalDownloaded.get().coerceAtMost(task.totalBytes),
                speedBytesPerSec = speed,
                etaSeconds = eta,
                activeThreads = activeWorkers.get(),
                status = status,
                segments = segList,
            )
        }

        val concurrencyLimiter = Semaphore(
            task.threadCount.coerceIn(DownloadDefaults.MIN_THREAD_COUNT, DownloadDefaults.MAX_THREAD_COUNT),
        )

        return try {
            coroutineScope {
                val reporterJob = launch {
                    var lastBytes = totalDownloaded.get()
                    var lastTime = System.nanoTime()
                    var smoothedSpeed = 0.0

                    while (isActive) {
                        delay(PROGRESS_INTERVAL_MS)
                        val now = System.nanoTime()
                        val currentBytes = totalDownloaded.get()
                        val elapsedSec = (now - lastTime) / 1_000_000_000.0
                        if (elapsedSec > 0.05) {
                            val instantSpeed = (currentBytes - lastBytes).coerceAtLeast(0L) / elapsedSec
                            smoothedSpeed = if (smoothedSpeed == 0.0) {
                                instantSpeed
                            } else {
                                smoothedSpeed * 0.65 + instantSpeed * 0.35
                            }
                            lastBytes = currentBytes
                            lastTime = now
                        }
                        val speedLong = smoothedSpeed.toLong().coerceAtLeast(0L)
                        val remaining = (task.totalBytes - currentBytes).coerceAtLeast(0L)
                        val eta = if (speedLong > 0L) remaining / speedLong else -1L
                        onUpdate(buildSnapshot(speedLong, eta, DownloadStatus.DOWNLOADING))
                    }
                }

                try {
                    val jobs = initialSegments.mapIndexed { idx, segment ->
                        async(Dispatchers.IO) {
                            if (segment.isDone) {
                                segmentStates.set(idx, SegmentState.COMPLETED)
                                return@async
                            }
                            concurrencyLimiter.withPermit {
                                downloadSingleSegment(
                                    url = task.resolvedUrl,
                                    userAgent = task.userAgent,
                                    tempFile = tempFile,
                                    segment = segment,
                                    segmentDownloaded = segmentDownloaded,
                                    segmentStates = segmentStates,
                                    totalDownloaded = totalDownloaded,
                                    activeWorkers = activeWorkers,
                                )
                            }
                        }
                    }
                    jobs.awaitAll()
                } finally {
                    reporterJob.cancel()
                }
            }

            val finalBytes = totalDownloaded.get()
            if (finalBytes < task.totalBytes) {
                throw IOException("文件下载不完整 ($finalBytes / ${task.totalBytes} 字节)")
            }
            buildSnapshot(0L, 0L, DownloadStatus.DOWNLOADING)
        } catch (cancel: CancellationException) {
            for (i in 0 until segmentCount) {
                if (segmentStates.get(i) == SegmentState.RUNNING) {
                    segmentStates.set(i, SegmentState.PAUSED)
                }
            }
            onUpdate(buildSnapshot(0L, -1L, DownloadStatus.PAUSED))
            throw cancel
        }
    }

    private suspend fun downloadSingleSegment(
        url: String,
        userAgent: String,
        tempFile: File,
        segment: DownloadSegment,
        segmentDownloaded: AtomicLongArray,
        segmentStates: AtomicReferenceArray<SegmentState>,
        totalDownloaded: AtomicLong,
        activeWorkers: AtomicInteger,
    ) {
        val idx = segment.index
        var attempt = 0

        while (true) {
            coroutineContext.ensureActive()
            val alreadyDone = segmentDownloaded.get(idx)
            val rangeStart = segment.startByte + alreadyDone
            val rangeEnd = segment.endByte
            if (rangeStart > rangeEnd) {
                segmentStates.set(idx, SegmentState.COMPLETED)
                return
            }

            segmentStates.set(idx, SegmentState.RUNNING)
            activeWorkers.incrementAndGet()

            try {
                val request = Request.Builder()
                    .url(url)
                    .get()
                    .header("User-Agent", userAgent)
                    .header("Accept-Encoding", "identity")
                    .header("Range", "bytes=$rangeStart-$rangeEnd")
                    .build()

                val call = client.newCall(request)
                try {
                    call.execute().use { response ->
                        if (response.code != 206 && !(response.code == 200 && rangeStart == 0L && segment.index == 0)) {
                            throw IOException("分片 #$idx 响应异常: HTTP ${response.code}")
                        }
                        val body = response.body ?: throw IOException("分片 #$idx 响应体为空")
                        val buffer = ByteArray(IO_BUFFER_SIZE)
                        var bytesRemainingInSegment = rangeEnd - rangeStart + 1L

                        RandomAccessFile(tempFile, "rw").use { raf ->
                            raf.seek(rangeStart)
                            body.byteStream().use { input ->
                                while (bytesRemainingInSegment > 0L) {
                                    coroutineContext.ensureActive()
                                    val maxRead = min(buffer.size.toLong(), bytesRemainingInSegment).toInt()
                                    val read = input.read(buffer, 0, maxRead)
                                    if (read == -1) break
                                    raf.write(buffer, 0, read)
                                    bytesRemainingInSegment -= read
                                    segmentDownloaded.addAndGet(idx, read.toLong())
                                    totalDownloaded.addAndGet(read.toLong())
                                }
                            }
                        }

                        if (bytesRemainingInSegment > 0L) {
                            throw IOException("分片 #$idx 连接提前中断，剩余 $bytesRemainingInSegment 字节")
                        }
                    }
                } catch (cancel: CancellationException) {
                    call.cancel()
                    throw cancel
                }

                segmentStates.set(idx, SegmentState.COMPLETED)
                return
            } catch (cancel: CancellationException) {
                segmentStates.set(idx, SegmentState.PAUSED)
                throw cancel
            } catch (e: IOException) {
                attempt++
                if (attempt > MAX_SEGMENT_RETRIES) {
                    segmentStates.set(idx, SegmentState.ERROR)
                    throw e
                }
                delay(attempt * 1_000L)
            } finally {
                activeWorkers.decrementAndGet()
            }
        }
    }

    private suspend fun downloadSingleStream(
        task: DownloadTask,
        tempFile: File,
        onUpdate: (DownloadTask) -> Unit,
    ): DownloadTask {
        val totalDownloaded = AtomicLong(0L)
        val segState = AtomicReferenceArray<SegmentState>(1).apply { set(0, SegmentState.RUNNING) }

        fun buildSnapshot(speed: Long, eta: Long, status: DownloadStatus): DownloadTask {
            val done = totalDownloaded.get()
            val seg = DownloadSegment(
                index = 0,
                startByte = 0L,
                endByte = if (task.totalBytes > 0L) task.totalBytes - 1L else -1L,
                downloadedBytes = done,
                state = segState.get(0),
            )
            return task.copy(
                downloadedBytes = done,
                speedBytesPerSec = speed,
                etaSeconds = eta,
                activeThreads = if (status == DownloadStatus.DOWNLOADING) 1 else 0,
                status = status,
                segments = listOf(seg),
            )
        }

        return try {
            coroutineScope {
                val reporterJob = launch {
                    var lastBytes = 0L
                    var lastTime = System.nanoTime()
                    var smoothedSpeed = 0.0

                    while (isActive) {
                        delay(PROGRESS_INTERVAL_MS)
                        val now = System.nanoTime()
                        val currentBytes = totalDownloaded.get()
                        val elapsedSec = (now - lastTime) / 1_000_000_000.0
                        if (elapsedSec > 0.05) {
                            val instantSpeed = (currentBytes - lastBytes).coerceAtLeast(0L) / elapsedSec
                            smoothedSpeed = if (smoothedSpeed == 0.0) {
                                instantSpeed
                            } else {
                                smoothedSpeed * 0.65 + instantSpeed * 0.35
                            }
                            lastBytes = currentBytes
                            lastTime = now
                        }
                        val speedLong = smoothedSpeed.toLong().coerceAtLeast(0L)
                        val eta = if (task.totalBytes > 0L && speedLong > 0L) {
                            (task.totalBytes - currentBytes).coerceAtLeast(0L) / speedLong
                        } else {
                            -1L
                        }
                        onUpdate(buildSnapshot(speedLong, eta, DownloadStatus.DOWNLOADING))
                    }
                }

                val request = Request.Builder()
                    .url(task.resolvedUrl)
                    .get()
                    .header("User-Agent", task.userAgent)
                    .header("Accept-Encoding", "identity")
                    .build()

                val call = client.newCall(request)
                try {
                    call.execute().use { response ->
                        if (!response.isSuccessful) {
                            throw IOException("HTTP ${response.code}: ${response.message}")
                        }
                        val body = response.body ?: throw IOException("响应体为空")
                        val buffer = ByteArray(IO_BUFFER_SIZE)
                        FileOutputStream(tempFile, false).use { output ->
                            body.byteStream().use { input ->
                                while (true) {
                                    coroutineContext.ensureActive()
                                    val read = input.read(buffer)
                                    if (read == -1) break
                                    output.write(buffer, 0, read)
                                    totalDownloaded.addAndGet(read.toLong())
                                }
                            }
                        }
                    }
                    segState.set(0, SegmentState.COMPLETED)
                } catch (cancel: CancellationException) {
                    call.cancel()
                    throw cancel
                } finally {
                    reporterJob.cancel()
                }
            }
            buildSnapshot(0L, 0L, DownloadStatus.DOWNLOADING)
        } catch (cancel: CancellationException) {
            segState.set(0, SegmentState.PAUSED)
            onUpdate(buildSnapshot(0L, -1L, DownloadStatus.PAUSED))
            throw cancel
        }
    }

    private fun finalizeFile(tempFile: File, targetFile: File) {
        if (targetFile.exists()) {
            targetFile.delete()
        }
        if (!tempFile.renameTo(targetFile)) {
            tempFile.copyTo(targetFile, overwrite = true)
            tempFile.delete()
        }
    }

    companion object {
        const val PENDING_FILENAME: String = "__pending__"
        private const val IO_BUFFER_SIZE: Int = 32 * 1024
        private const val PROGRESS_INTERVAL_MS: Long = 250L
        private const val MAX_SEGMENT_RETRIES: Int = 3

        fun createDefaultClient(): OkHttpClient {
            val dispatcher = Dispatcher().apply {
                maxRequests = 128
                maxRequestsPerHost = 64
            }
            return OkHttpClient.Builder()
                .dispatcher(dispatcher)
                .connectionPool(ConnectionPool(64, 5, TimeUnit.MINUTES))
                .connectTimeout(20, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .writeTimeout(30, TimeUnit.SECONDS)
                .followRedirects(true)
                .followSslRedirects(true)
                .retryOnConnectionFailure(true)
                .build()
        }
    }
}
