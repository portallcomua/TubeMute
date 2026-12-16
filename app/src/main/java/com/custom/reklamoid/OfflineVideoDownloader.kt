package com.custom.reklamoid

import android.content.ContentValues
import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.webkit.CookieManager
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL
import java.nio.ByteBuffer
import java.util.Locale
import kotlin.math.abs

object OfflineVideoDownloader {
    private data class ResolvedVideo(
        val videoId: String,
        val title: String,
        val videoUrl: String,
        val audioUrl: String,
        val userAgent: String,
        val isProgressive: Boolean,
        val attachCookies: Boolean = false
    )

    private data class ClientSpec(
        val clientName: String,
        val clientIdHeader: String,
        val clientVersion: String,
        val osName: String,
        val osVersion: String,
        val userAgent: String,
        val androidSdkVersion: Int = 0,
        val deviceMake: String = "",
        val deviceModel: String = "",
        val isWeb: Boolean = false
    )

    private val CLIENTS = listOf(
        ClientSpec(
            clientName = "ANDROID_VR",
            clientIdHeader = "28",
            clientVersion = "1.60.19",
            osName = "Android",
            osVersion = "12L",
            androidSdkVersion = 32,
            deviceMake = "Oculus",
            deviceModel = "Quest 3",
            userAgent = "com.google.android.apps.youtube.vr.oculus/1.60.19 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip"
        ),
        ClientSpec(
            clientName = "ANDROID_VR",
            clientIdHeader = "28",
            clientVersion = "1.62.27",
            osName = "Android",
            osVersion = "12L",
            androidSdkVersion = 32,
            deviceMake = "Oculus",
            deviceModel = "Quest 3",
            userAgent = "com.google.android.apps.youtube.vr.oculus/1.62.27 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip"
        ),
        ClientSpec(
            clientName = "IOS",
            clientIdHeader = "5",
            clientVersion = "20.10.4",
            osName = "iOS",
            osVersion = "18.3.2.22D82",
            deviceMake = "Apple",
            deviceModel = "iPhone16,2",
            userAgent = "com.google.ios.youtube/20.10.4 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)"
        ),
        ClientSpec(
            clientName = "ANDROID",
            clientIdHeader = "3",
            clientVersion = "20.10.38",
            osName = "Android",
            osVersion = "14",
            androidSdkVersion = 34,
            userAgent = "com.google.android.youtube/20.10.38 (Linux; U; Android 14) gzip"
        ),
        ClientSpec(
            clientName = "ANDROID_TESTSUITE",
            clientIdHeader = "30",
            clientVersion = "1.9",
            osName = "Android",
            osVersion = "11",
            androidSdkVersion = 30,
            userAgent = "com.google.android.youtube/1.9 (Linux; U; Android 11) gzip"
        )
    )

    fun download360p(
        context: Context,
        videoId: String,
        fallbackTitle: String = "",
        fallbackVideoUrl: String = "",
        fallbackAudioUrl: String = "",
        fallbackUserAgent: String = "",
        webFetchFallback: ((url: String, outFile: File) -> Unit)? = null,
        webProgressiveFallback: ((videoId: String, title: String, outFile: File) -> Boolean)? = null
    ): Uri {
        val (candidates, resolveErr) = resolveAllCandidates(videoId)
        var lastError = resolveErr.ifBlank { "No MP4 stream" }

        for (candidate in candidates) {
            try {
                return downloadCandidate(context, candidate)
            } catch (e: Exception) {
                lastError = e.message ?: lastError
            }
        }

        val cleanTitle = fallbackTitle.ifBlank { "TubeMute_$videoId" }
        val fileName = sanitizeFileName(cleanTitle, videoId)

        if (isSafeExternalHttpsUrl(fallbackVideoUrl)) {
            try {
                return downloadCandidate(
                    context,
                    ResolvedVideo(
                        videoId = videoId,
                        title = cleanTitle,
                        videoUrl = fallbackVideoUrl,
                        audioUrl = if (isSafeExternalHttpsUrl(fallbackAudioUrl)) fallbackAudioUrl else "",
                        userAgent = fallbackUserAgent.ifBlank {
                            "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/124.0.0.0 Mobile Safari/537.36"
                        },
                        isProgressive = false,
                        attachCookies = true
                    )
                )
            } catch (e: Exception) {
                lastError = e.message ?: lastError
            }
            if (webFetchFallback != null) {
                val cache = context.cacheDir
                val tag = "${videoId}_web_${System.currentTimeMillis()}"
                val videoTemp = File(cache, "tm_wv_$tag.mp4")
                val audioTemp = File(cache, "tm_wa_$tag.m4a")
                val muxTemp = File(cache, "tm_wm_$tag.mp4")
                try {
                    webFetchFallback(fallbackVideoUrl, videoTemp)
                    if (isSafeExternalHttpsUrl(fallbackAudioUrl)) {
                        webFetchFallback(fallbackAudioUrl, audioTemp)
                        muxMp4Tracks(videoTemp, audioTemp, muxTemp)
                        return saveLocalFileToMovies(context, muxTemp, fileName)
                    } else {
                        return saveLocalFileToMovies(context, videoTemp, fileName)
                    }
                } catch (webErr: Exception) {
                    lastError = webErr.message ?: lastError
                } finally {
                    videoTemp.delete()
                    audioTemp.delete()
                    muxTemp.delete()
                }
            }
        }

        if (webProgressiveFallback != null) {
            val cache = context.cacheDir
            val progTemp = File(cache, "tm_wp_${videoId}_${System.currentTimeMillis()}.mp4")
            try {
                if (webProgressiveFallback(videoId, cleanTitle, progTemp) &&
                    progTemp.exists() && progTemp.length() >= 30_000L
                ) {
                    return saveLocalFileToMovies(context, progTemp, fileName)
                }
            } catch (progErr: Exception) {
                lastError = progErr.message ?: lastError
            } finally {
                progTemp.delete()
            }
        }

        throw Exception(lastError)
    }

    private fun downloadCandidate(context: Context, candidate: ResolvedVideo): Uri {
        val fileName = sanitizeFileName(candidate.title, candidate.videoId)
        val referer = if (candidate.attachCookies) "https://m.youtube.com/" else ""
        val origin = if (candidate.attachCookies) "https://m.youtube.com" else ""
        if (candidate.audioUrl.isBlank()) {
            val cache = context.cacheDir
            val singleTemp = File(cache, "tm_s_${candidate.videoId}_${System.currentTimeMillis()}.mp4")
            try {
                downloadStreamWithRangeFallback(
                    url = candidate.videoUrl,
                    userAgent = candidate.userAgent,
                    referer = referer,
                    origin = origin,
                    attachCookies = candidate.attachCookies,
                    outFile = singleTemp
                )
                return saveLocalFileToMovies(context, singleTemp, fileName)
            } finally {
                singleTemp.delete()
            }
        }

        val cache = context.cacheDir
        val tag = "${candidate.videoId}_${System.currentTimeMillis()}"
        val videoTemp = File(cache, "tm_v_$tag.mp4")
        val audioTemp = File(cache, "tm_a_$tag.m4a")
        val muxTemp = File(cache, "tm_m_$tag.mp4")
        try {
            downloadStreamWithRangeFallback(
                url = candidate.videoUrl,
                userAgent = candidate.userAgent,
                referer = referer,
                origin = origin,
                attachCookies = candidate.attachCookies,
                outFile = videoTemp
            )
            downloadStreamWithRangeFallback(
                url = candidate.audioUrl,
                userAgent = candidate.userAgent,
                referer = referer,
                origin = origin,
                attachCookies = candidate.attachCookies,
                outFile = audioTemp
            )
            muxMp4Tracks(videoTemp, audioTemp, muxTemp)
            return saveLocalFileToMovies(context, muxTemp, fileName)
        } finally {
            videoTemp.delete()
            audioTemp.delete()
            muxTemp.delete()
        }
    }

    fun downloadDirectMp4(
        context: Context,
        mediaUrl: String,
        pageTitle: String,
        referer: String,
        userAgent: String
    ): Uri {
        if (!isSafeExternalHttpsUrl(mediaUrl)) {
            throw Exception("Unsupported or unsafe video URL")
        }
        val tag = Integer.toHexString(mediaUrl.hashCode()).take(8)
        val fileName = sanitizeFileName(pageTitle.ifBlank { "Video" }, tag)
        val conn = openStreamWithRedirects(
            url = mediaUrl,
            userAgent = userAgent.ifBlank { "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/120.0.0.0 Mobile Safari/537.36" },
            referer = referer,
            origin = "",
            rangeHeader = "",
            attachWebCookies = true,
            strictHttpsPublic = true
        )
        val contentType = conn.contentType?.lowercase(Locale.ROOT).orEmpty()
        if (contentType.contains("text/html") ||
            contentType.contains("application/xhtml") ||
            contentType.contains("application/json") ||
            contentType.contains("text/plain")
        ) {
            conn.disconnect()
            throw Exception("Page did not return MP4 stream")
        }
        return saveConnectionStreamToMovies(context, conn, fileName)
    }

    fun isSafeHttpsSyntaxAndLiteral(rawUrl: String?): Boolean {
        if (rawUrl.isNullOrBlank()) return false
        val parsed = try {
            URL(rawUrl.trim())
        } catch (_: Exception) {
            return false
        }
        if (!parsed.protocol.equals("https", ignoreCase = true)) return false
        val host = parsed.host?.lowercase(Locale.ROOT)?.trim().orEmpty()
        if (host.isBlank() || !host.contains('.')) return false
        if (host == "localhost" || host.endsWith(".localhost") || host.endsWith(".local")) return false
        return !isPrivateOrLoopbackLiteral(host)
    }

    fun isSafeExternalHttpsUrl(rawUrl: String?): Boolean {
        if (!isSafeHttpsSyntaxAndLiteral(rawUrl)) return false
        val host = URL(rawUrl!!.trim()).host.lowercase(Locale.ROOT).trim().trim('[', ']')
        return try {
            val addrs = InetAddress.getAllByName(host)
            addrs.none { addr ->
                addr.isAnyLocalAddress ||
                    addr.isLoopbackAddress ||
                    addr.isLinkLocalAddress ||
                    addr.isSiteLocalAddress ||
                    addr.isMulticastAddress
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun isPrivateOrLoopbackLiteral(host: String): Boolean {
        val clean = host.trim('[', ']')
        if (clean == "::1" || clean == "::" || clean.startsWith("fe80:") ||
            clean.startsWith("fc") || clean.startsWith("fd")
        ) {
            return true
        }
        val ipv4Match = Regex("^(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})$").matchEntire(clean)
        if (ipv4Match != null) {
            val a = ipv4Match.groupValues[1].toIntOrNull() ?: return true
            val b = ipv4Match.groupValues[2].toIntOrNull() ?: return true
            if (a == 0 || a == 10 || a == 127) return true
            if (a == 169 && b == 254) return true
            if (a == 172 && b in 16..31) return true
            if (a == 192 && b == 168) return true
            if (a >= 224) return true
        }
        return false
    }

    private fun fetchVisitorData(client: ClientSpec): String {
        return try {
            val conn = (URL("https://www.youtube.com/youtubei/v1/visitor_id?prettyPrint=false")
                .openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 8000
                readTimeout = 8000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("User-Agent", client.userAgent)
                setRequestProperty("X-YouTube-Client-Name", client.clientIdHeader)
                setRequestProperty("X-YouTube-Client-Version", client.clientVersion)
            }
            try {
                val payload = JSONObject().apply {
                    put("context", JSONObject().apply {
                        put("client", JSONObject().apply {
                            put("clientName", client.clientName)
                            put("clientVersion", client.clientVersion)
                        })
                    })
                }
                conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
                if (conn.responseCode in 200..299) {
                    val txt = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                    JSONObject(txt).optJSONObject("responseContext")
                        ?.optString("visitorData", "")
                        .orEmpty()
                } else {
                    ""
                }
            } finally {
                conn.disconnect()
            }
        } catch (_: Exception) {
            ""
        }
    }

    private fun resolveAllCandidates(videoId: String): Pair<List<ResolvedVideo>, String> {
        var lastError = "Stream unavailable"
        val progressiveList = mutableListOf<ResolvedVideo>()
        val adaptiveList = mutableListOf<ResolvedVideo>()
        val visitorData = fetchVisitorData(CLIENTS.first())

        for (client in CLIENTS) {
            try {
                val conn = (URL("https://www.youtube.com/youtubei/v1/player?prettyPrint=false")
                    .openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 15000
                    readTimeout = 15000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                    setRequestProperty("User-Agent", client.userAgent)
                    if (client.isWeb) {
                        setRequestProperty("Origin", "https://www.youtube.com")
                    }
                    if (visitorData.isNotBlank()) {
                        setRequestProperty("X-Goog-Visitor-Id", visitorData)
                    }
                    setRequestProperty("X-YouTube-Client-Name", client.clientIdHeader)
                    setRequestProperty("X-YouTube-Client-Version", client.clientVersion)
                }
                try {
                    val clientObj = JSONObject().apply {
                        put("clientName", client.clientName)
                        put("clientVersion", client.clientVersion)
                        put("osName", client.osName)
                        put("osVersion", client.osVersion)
                        if (client.androidSdkVersion > 0) {
                            put("androidSdkVersion", client.androidSdkVersion)
                        }
                        if (client.deviceMake.isNotBlank()) {
                            put("deviceMake", client.deviceMake)
                        }
                        if (client.deviceModel.isNotBlank()) {
                            put("deviceModel", client.deviceModel)
                        }
                        if (visitorData.isNotBlank()) {
                            put("visitorData", visitorData)
                        }
                    }
                    val body = JSONObject().apply {
                        put("videoId", videoId)
                        put("contentCheckOk", true)
                        put("racyCheckOk", true)
                        put("context", JSONObject().apply { put("client", clientObj) })
                    }
                    conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
                    val code = conn.responseCode
                    if (code !in 200..299) {
                        lastError = "HTTP $code"
                        continue
                    }
                    val text = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                    val root = JSONObject(text)
                    val playability = root.optJSONObject("playabilityStatus")
                    val status = playability?.optString("status", "").orEmpty()
                    if (status != "OK") {
                        lastError = playability?.optString("reason", status).orEmpty().ifBlank { status }
                        continue
                    }
                    val title = root.optJSONObject("videoDetails")
                        ?.optString("title", "")
                        .orEmpty()
                        .ifBlank { "TubeMute_$videoId" }
                    val streamingData = root.optJSONObject("streamingData")
                    val formats = streamingData?.optJSONArray("formats")
                    val progressiveUrl = pickProgressiveMp4(formats)
                    if (progressiveUrl.isNotBlank()) {
                        progressiveList.add(
                            ResolvedVideo(
                                videoId = videoId,
                                title = title,
                                videoUrl = progressiveUrl,
                                audioUrl = "",
                                userAgent = client.userAgent,
                                isProgressive = true
                            )
                        )
                    }
                    val adaptive = streamingData?.optJSONArray("adaptiveFormats")
                    val pair = pickAdaptiveMp4Pair(adaptive)
                    if (pair != null) {
                        adaptiveList.add(
                            ResolvedVideo(
                                videoId = videoId,
                                title = title,
                                videoUrl = pair.first,
                                audioUrl = pair.second,
                                userAgent = client.userAgent,
                                isProgressive = false
                            )
                        )
                    } else if (progressiveUrl.isBlank()) {
                        lastError = "No MP4 stream"
                    }
                } finally {
                    conn.disconnect()
                }
            } catch (e: Exception) {
                lastError = e.message ?: "Network error"
            }
        }
        return (progressiveList + adaptiveList) to lastError
    }

    private fun pickProgressiveMp4(formats: JSONArray?): String {
        if (formats == null || formats.length() == 0) return ""
        var bestUrl = ""
        var bestItag = Int.MAX_VALUE
        for (i in 0 until formats.length()) {
            val fmt = formats.optJSONObject(i) ?: continue
            val mime = fmt.optString("mimeType", "").lowercase(Locale.ROOT)
            val url = fmt.optString("url", "")
            if (url.isBlank() || !mime.contains("video/mp4")) continue
            val itag = fmt.optInt("itag", 999)
            if (itag == 18) return url
            if (bestUrl.isBlank() || itag < bestItag) {
                bestUrl = url
                bestItag = itag
            }
        }
        return bestUrl
    }

    private fun pickAdaptiveMp4Pair(adaptive: JSONArray?): Pair<String, String>? {
        if (adaptive == null || adaptive.length() == 0) return null
        var bestAvcUrl = ""
        var bestAvcScore = Int.MAX_VALUE
        var fallbackVideoUrl = ""
        var fallbackVideoScore = Int.MAX_VALUE

        var bestAudioUrl = ""
        var bestAudioBitrate = -1

        for (i in 0 until adaptive.length()) {
            val fmt = adaptive.optJSONObject(i) ?: continue
            val url = fmt.optString("url", "")
            if (url.isBlank()) continue
            val mime = fmt.optString("mimeType", "").lowercase(Locale.ROOT)
            val itag = fmt.optInt("itag", 0)
            if (mime.contains("video/mp4")) {
                val height = fmt.optInt("height", 360)
                val score = abs(height - 360) + if (height > 480) 1000 else 0
                if (mime.contains("avc1")) {
                    if (bestAvcUrl.isBlank() || score < bestAvcScore) {
                        bestAvcUrl = url
                        bestAvcScore = score
                    }
                } else if (!mime.contains("av01")) {
                    if (fallbackVideoUrl.isBlank() || score < fallbackVideoScore) {
                        fallbackVideoUrl = url
                        fallbackVideoScore = score
                    }
                }
            } else if (mime.contains("audio/mp4")) {
                val bitrate = fmt.optInt("bitrate", 0)
                if (itag == 140) {
                    bestAudioUrl = url
                    bestAudioBitrate = Int.MAX_VALUE
                } else if (bestAudioUrl.isBlank() || bitrate > bestAudioBitrate) {
                    bestAudioUrl = url
                    bestAudioBitrate = bitrate
                }
            }
        }

        val chosenVideo = bestAvcUrl.ifBlank { fallbackVideoUrl }
        if (chosenVideo.isBlank() || bestAudioUrl.isBlank()) return null
        return chosenVideo to bestAudioUrl
    }

    fun downloadStreamWithRangeFallback(
        url: String,
        userAgent: String,
        referer: String,
        origin: String,
        attachCookies: Boolean,
        outFile: File
    ) {
        try {
            val conn = openStreamWithRedirects(
                url = url,
                userAgent = userAgent,
                referer = referer,
                origin = origin,
                rangeHeader = "",
                attachWebCookies = attachCookies,
                strictHttpsPublic = true
            )
            try {
                var total = 0L
                FileOutputStream(outFile).use { output ->
                    conn.inputStream.use { input ->
                        val buf = ByteArray(16384)
                        while (true) {
                            val r = input.read(buf)
                            if (r <= 0) break
                            output.write(buf, 0, r)
                            total += r
                        }
                    }
                }
                if (total < 10_000L) {
                    throw Exception("Incomplete media stream")
                }
                return
            } finally {
                conn.disconnect()
            }
        } catch (firstErr: Exception) {
            if (!firstErr.message.orEmpty().contains("403")) {
                throw firstErr
            }
        }

        // Retry with explicit Range chunks (2 MB per chunk), which avoids some CDN 403 rejections.
        val chunkSize = 2L * 1024L * 1024L
        var offset = 0L
        var total = 0L
        FileOutputStream(outFile).use { output ->
            while (true) {
                val end = offset + chunkSize - 1L
                val conn = try {
                    openStreamWithRedirects(
                        url = url,
                        userAgent = userAgent,
                        referer = referer,
                        origin = origin,
                        rangeHeader = "bytes=$offset-$end",
                        attachWebCookies = attachCookies,
                        strictHttpsPublic = true
                    )
                } catch (chunkErr: Exception) {
                    if (offset > 0L && chunkErr.message.orEmpty().contains("416")) {
                        break
                    }
                    throw chunkErr
                }
                var chunkRead = 0L
                val contentRange = conn.getHeaderField("Content-Range").orEmpty()
                try {
                    conn.inputStream.use { input ->
                        val buf = ByteArray(16384)
                        while (true) {
                            val r = input.read(buf)
                            if (r <= 0) break
                            output.write(buf, 0, r)
                            chunkRead += r
                            total += r
                        }
                    }
                } finally {
                    conn.disconnect()
                }
                if (chunkRead <= 0L) break
                val totalExpected = contentRange.substringAfter('/', "").toLongOrNull()
                offset += chunkRead
                if (totalExpected != null && offset >= totalExpected) break
                if (chunkRead < chunkSize && contentRange.isBlank()) break
            }
        }
        if (total < 10_000L) {
            throw Exception("Incomplete media stream")
        }
    }

    private fun muxMp4Tracks(videoFile: File, audioFile: File, outFile: File) {
        val videoExtractor = MediaExtractor()
        val audioExtractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        try {
            videoExtractor.setDataSource(videoFile.absolutePath)
            audioExtractor.setDataSource(audioFile.absolutePath)

            var videoTrackIdx = -1
            var videoFormat: MediaFormat? = null
            for (i in 0 until videoExtractor.trackCount) {
                val fmt = videoExtractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("video/")) {
                    videoTrackIdx = i
                    videoFormat = fmt
                    break
                }
            }

            var audioTrackIdx = -1
            var audioFormat: MediaFormat? = null
            for (i in 0 until audioExtractor.trackCount) {
                val fmt = audioExtractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) {
                    audioTrackIdx = i
                    audioFormat = fmt
                    break
                }
            }

            if (videoTrackIdx < 0 || videoFormat == null) {
                throw Exception("No video track to mux")
            }

            muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val outVideoTrack = muxer.addTrack(videoFormat)
            val outAudioTrack = if (audioTrackIdx >= 0 && audioFormat != null) {
                muxer.addTrack(audioFormat)
            } else {
                -1
            }
            muxer.start()

            val maxVideoBuf = if (videoFormat.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                videoFormat.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE).coerceAtLeast(256 * 1024)
            } else {
                1024 * 1024
            }
            val maxAudioBuf = if (audioFormat != null && audioFormat.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                audioFormat.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE).coerceAtLeast(128 * 1024)
            } else {
                256 * 1024
            }

            val buffer = ByteBuffer.allocate(maxOf(maxVideoBuf, maxAudioBuf))
            val bufferInfo = MediaCodec.BufferInfo()

            videoExtractor.selectTrack(videoTrackIdx)
            while (true) {
                buffer.clear()
                val sampleSize = videoExtractor.readSampleData(buffer, 0)
                if (sampleSize < 0) break
                val pts = videoExtractor.sampleTime
                if (pts >= 0L) {
                    bufferInfo.offset = 0
                    bufferInfo.size = sampleSize
                    bufferInfo.presentationTimeUs = pts
                    bufferInfo.flags = if ((videoExtractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
                        MediaCodec.BUFFER_FLAG_KEY_FRAME
                    } else {
                        0
                    }
                    muxer.writeSampleData(outVideoTrack, buffer, bufferInfo)
                }
                videoExtractor.advance()
            }

            if (outAudioTrack >= 0) {
                audioExtractor.selectTrack(audioTrackIdx)
                while (true) {
                    buffer.clear()
                    val sampleSize = audioExtractor.readSampleData(buffer, 0)
                    if (sampleSize < 0) break
                    val pts = audioExtractor.sampleTime
                    if (pts >= 0L) {
                        bufferInfo.offset = 0
                        bufferInfo.size = sampleSize
                        bufferInfo.presentationTimeUs = pts
                        bufferInfo.flags = if ((audioExtractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
                            MediaCodec.BUFFER_FLAG_KEY_FRAME
                        } else {
                            0
                        }
                        muxer.writeSampleData(outAudioTrack, buffer, bufferInfo)
                    }
                    audioExtractor.advance()
                }
            }
        } finally {
            try { muxer?.stop() } catch (_: Exception) {}
            try { muxer?.release() } catch (_: Exception) {}
            try { videoExtractor.release() } catch (_: Exception) {}
            try { audioExtractor.release() } catch (_: Exception) {}
        }
    }

    private fun sanitizeFileName(title: String, suffixId: String): String {
        val clean = title.replace(Regex("[^\\p{L}\\p{N}._-]+"), "_").trim('_').take(48)
        val base = clean.ifBlank { "TubeMute" }
        return "${base}_${suffixId}.mp4"
    }

    private fun openStreamWithRedirects(
        url: String,
        userAgent: String,
        referer: String,
        origin: String,
        rangeHeader: String,
        attachWebCookies: Boolean,
        strictHttpsPublic: Boolean
    ): HttpURLConnection {
        var current = url
        for (hop in 0 until 6) {
            if (strictHttpsPublic && !isSafeExternalHttpsUrl(current)) {
                throw Exception("Unsafe redirect URL")
            }
            val conn = (URL(current).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 15000
                readTimeout = 60000
                setRequestProperty("User-Agent", userAgent)
                setRequestProperty("Accept", "*/*")
                if (rangeHeader.isNotBlank()) {
                    setRequestProperty("Range", rangeHeader)
                }
                if (referer.isNotBlank() && hop == 0) {
                    setRequestProperty("Referer", referer)
                }
                if (origin.isNotBlank() && hop == 0) {
                    setRequestProperty("Origin", origin)
                }
                if (attachWebCookies) {
                    val cookie = try {
                        CookieManager.getInstance().getCookie(current)
                    } catch (_: Exception) {
                        null
                    }
                    if (!cookie.isNullOrBlank()) {
                        setRequestProperty("Cookie", cookie)
                    }
                }
            }
            val code = conn.responseCode
            if (code in listOf(301, 302, 303, 307, 308)) {
                val loc = conn.getHeaderField("Location").orEmpty()
                conn.disconnect()
                if (loc.isBlank()) throw Exception("Redirect error")
                current = URL(URL(current), loc).toString()
            } else {
                if (code !in 200..299) {
                    conn.disconnect()
                    throw Exception("HTTP $code")
                }
                return conn
            }
        }
        throw Exception("Too many redirects")
    }

    private fun saveConnectionStreamToMovies(
        context: Context,
        conn: HttpURLConnection,
        fileName: String
    ): Uri {
        try {
            return conn.inputStream.use { input ->
                copyInputStreamToMovies(context, input, fileName)
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun saveLocalFileToMovies(
        context: Context,
        sourceFile: File,
        fileName: String
    ): Uri {
        return FileInputStream(sourceFile).use { input ->
            copyInputStreamToMovies(context, input, fileName)
        }
    }

    private fun copyInputStreamToMovies(
        context: Context,
        input: InputStream,
        fileName: String
    ): Uri {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/TubeMute")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val collection = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val itemUri = resolver.insert(collection, values)
                ?: throw Exception("MediaStore insert failed")
            var totalBytes = 0L
            try {
                val out = resolver.openOutputStream(itemUri)
                    ?: throw Exception("Cannot open output stream")
                out.use { output ->
                    val buf = ByteArray(16384)
                    while (true) {
                        val r = input.read(buf)
                        if (r <= 0) break
                        output.write(buf, 0, r)
                        totalBytes += r
                    }
                }
                if (totalBytes < 30_000L) {
                    throw Exception("Empty or incomplete video stream")
                }
                val done = ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }
                resolver.update(itemUri, done, null, null)
                return itemUri
            } catch (e: Exception) {
                try { resolver.delete(itemUri, null, null) } catch (_: Exception) {}
                throw e
            }
        } else {
            val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: context.filesDir, "TubeMute")
            dir.mkdirs()
            val outFile = File(dir, fileName)
            var totalBytes = 0L
            try {
                FileOutputStream(outFile).use { output ->
                    val buf = ByteArray(16384)
                    while (true) {
                        val r = input.read(buf)
                        if (r <= 0) break
                        output.write(buf, 0, r)
                        totalBytes += r
                    }
                }
                if (totalBytes < 30_000L) {
                    throw Exception("Empty or incomplete video stream")
                }
                return Uri.fromFile(outFile)
            } catch (e: Exception) {
                outFile.delete()
                throw e
            }
        }
    }
}
