package com.moneytracker.app

import com.moneytracker.app.updater.AppUpdateChecker
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.io.BufferedReader
import java.io.File
import java.io.IOException
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.nio.file.Files
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

class AppUpdateCheckerTest {

    private var server: LoopbackHttpServer? = null
    private lateinit var tempDir: File
    private lateinit var checker: AppUpdateChecker

    @Before
    fun setUp() {
        tempDir = Files.createTempDirectory("moneytracker-updater-test").toFile()
        checker = AppUpdateChecker(allowInsecureHttp = true)
    }

    @After
    fun tearDown() {
        server?.stop()
        server = null
        tempDir.deleteRecursively()
    }

    private fun startServer(configure: (LoopbackHttpServer, Int) -> Unit): Int {
        val httpServer = LoopbackHttpServer()
        val port = httpServer.port
        configure(httpServer, port)
        httpServer.start()
        server = httpServer
        return port
    }

    private fun createSyntheticApkBytes(sizeBytes: Int = 65536): ByteArray {
        val bytes = ByteArray(sizeBytes) { index -> ((index * 31) and 0xFF).toByte() }
        bytes[0] = 0x50.toByte()
        bytes[1] = 0x4B.toByte()
        bytes[2] = 0x03.toByte()
        bytes[3] = 0x04.toByte()
        return bytes
    }

    private fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { b -> String.format(Locale.ROOT, "%02x", b) }
    }

    @Test
    fun normalizeVersion_stripsWhitespaceAndLeadingV() {
        assertEquals("2.0.2", AppUpdateChecker.normalizeVersion("v2.0.2"))
        assertEquals("2.0.2", AppUpdateChecker.normalizeVersion("  V2.0.2  "))
        assertEquals("2.10.0-beta.1", AppUpdateChecker.normalizeVersion("2.10.0-beta.1"))
    }

    @Test
    fun compareSemverAndIsNewerRelease_handlesSemverBuildAndPrereleaseOrdering() {
        assertTrue(AppUpdateChecker.compareSemver("2.0.2", "2.0.1") > 0)
        assertTrue(AppUpdateChecker.compareSemver("2.10.0", "2.9.0") > 0)
        assertTrue(AppUpdateChecker.compareSemver("2.1.0", "2.1.0-beta.1") > 0)
        assertTrue(AppUpdateChecker.compareSemver("2.1.0-beta.2", "2.1.0-beta.1") > 0)
        assertTrue(AppUpdateChecker.compareSemver("2.1.0-beta.10", "2.1.0-beta.2") > 0)
        assertTrue(AppUpdateChecker.compareSemver("2.1.0-beta.1", "2.1.0") < 0)
        assertEquals(0, AppUpdateChecker.compareSemver("v2.0.1", "2.0.1"))

        // Newer semver
        assertTrue(AppUpdateChecker.isNewerRelease("2.0.2", 18, "2.0.1", 17))
        assertTrue(AppUpdateChecker.isNewerRelease("2.10.0", null, "2.9.0", 99))

        // Same semver, higher build
        assertTrue(AppUpdateChecker.isNewerRelease("2.0.1", 18, "2.0.1", 17))
        assertFalse(AppUpdateChecker.isNewerRelease("2.0.1", 17, "2.0.1", 17))
        assertFalse(AppUpdateChecker.isNewerRelease("2.0.1", 16, "2.0.1", 17))
        assertFalse(AppUpdateChecker.isNewerRelease("2.0.1", null, "2.0.1", 17))

        // Downgrade rejection even if remote build is higher
        assertFalse(AppUpdateChecker.isNewerRelease("2.0.0", 99, "2.0.1", 17))
        assertFalse(AppUpdateChecker.isNewerRelease("2.1.0-beta.1", 50, "2.1.0", 20))
    }

    @Test
    fun parseVersionJson_generatesTagPinnedUrlsAndParsesMetadata() {
        val raw = """
            {
              "version": "v2.0.2",
              "build": 18,
              "releasedAt": "2026-12-25T12:00:00Z",
              "releaseNotes": "Added in-app APK self-updater.",
              "sha256": "ABCDEF0123456789ABCDEF0123456789ABCDEF0123456789ABCDEF0123456789",
              "apkSizeBytes": 12345678
            }
        """.trimIndent()

        val release = AppUpdateChecker.parseVersionJson(
            rawJson = raw,
            githubOwner = "larxe1",
            githubRepo = "Wallet",
            apkAssetName = "Money-Tracker.apk"
        )

        assertEquals("2.0.2", release.version)
        assertEquals(18, release.build)
        assertEquals("2026-12-25T12:00:00Z", release.releasedAt)
        assertEquals("Added in-app APK self-updater.", release.releaseNotes)
        assertEquals(
            "https://github.com/larxe1/Wallet/releases/download/v2.0.2/Money-Tracker.apk",
            release.apkDownloadUrl
        )
        assertEquals(
            "https://github.com/larxe1/Wallet/releases/tag/v2.0.2",
            release.releasePageUrl
        )
        assertEquals(
            "abcdef0123456789abcdef0123456789abcdef0123456789abcdef0123456789",
            release.sha256
        )
        assertEquals(12345678L, release.expectedSizeBytes)
    }

    @Test
    fun fetchLatestRelease_usesPrimaryVersionJsonWithNoCacheAndCacheBusting() = runBlocking {
        val observedQuery = AtomicReference<String?>(null)
        val observedCacheControl = AtomicReference<String?>(null)
        val observedUserAgent = AtomicReference<String?>(null)

        val port = startServer { httpServer, _ ->
            httpServer.route("/version.json") { req, res ->
                observedQuery.set(req.query)
                observedCacheControl.set(req.header("Cache-Control"))
                observedUserAgent.set(req.header("User-Agent"))
                val payload = """
                    {
                      "version": "2.0.2",
                      "build": 18,
                      "publishedAt": "2026-12-25T12:00:00Z",
                      "releaseNotes": "Release notes from version.json"
                    }
                """.trimIndent().toByteArray(Charsets.UTF_8)
                res.send(
                    statusCode = 200,
                    body = payload,
                    headers = mapOf("Content-Type" to "application/json")
                )
            }
        }

        val release = checker.fetchLatestRelease(
            githubOwner = "larxe1",
            githubRepo = "Wallet",
            apkAssetName = "Money-Tracker.apk",
            versionJsonUrlOverride = "http://127.0.0.1:$port/version.json",
            githubApiUrlOverride = "http://127.0.0.1:$port/api/latest"
        )

        assertEquals("2.0.2", release.version)
        assertEquals(18, release.build)
        assertEquals("2026-12-25T12:00:00Z", release.releasedAt)
        assertEquals("no-cache", observedCacheControl.get())
        assertEquals("MoneyTracker-Android", observedUserAgent.get())
        assertTrue(observedQuery.get().orEmpty().startsWith("t="))
    }

    @Test
    fun fetchLatestRelease_fallsBackToGitHubApiWhenVersionJsonReturns404() = runBlocking {
        val fallbackAccept = AtomicReference<String?>(null)
        val fallbackUserAgent = AtomicReference<String?>(null)

        val port = startServer { httpServer, _ ->
            httpServer.route("/version.json") { _, res ->
                res.send(
                    statusCode = 404,
                    body = "Not Found".toByteArray(Charsets.UTF_8)
                )
            }

            httpServer.route("/api/latest") { req, res ->
                fallbackAccept.set(req.header("Accept"))
                fallbackUserAgent.set(req.header("User-Agent"))
                val payload = """
                    {
                      "tag_name": "v2.0.2",
                      "body": "Fallback release notes from GitHub API",
                      "published_at": "2026-12-25T12:15:00Z",
                      "html_url": "https://github.com/larxe1/Wallet/releases/tag/v2.0.2",
                      "assets": [
                        {
                          "name": "checksums.txt",
                          "browser_download_url": "https://github.com/larxe1/Wallet/releases/download/v2.0.2/checksums.txt",
                          "size": 128
                        },
                        {
                          "name": "money-tracker.apk",
                          "browser_download_url": "https://github.com/larxe1/Wallet/releases/download/v2.0.2/Money-Tracker.apk",
                          "size": 9876543
                        }
                      ]
                    }
                """.trimIndent().toByteArray(Charsets.UTF_8)
                res.send(
                    statusCode = 200,
                    body = payload,
                    headers = mapOf("Content-Type" to "application/json")
                )
            }
        }

        val release = checker.fetchLatestRelease(
            githubOwner = "larxe1",
            githubRepo = "Wallet",
            apkAssetName = "Money-Tracker.apk",
            versionJsonUrlOverride = "http://127.0.0.1:$port/version.json",
            githubApiUrlOverride = "http://127.0.0.1:$port/api/latest"
        )

        assertEquals("2.0.2", release.version)
        assertNull(release.build)
        assertEquals("Fallback release notes from GitHub API", release.releaseNotes)
        assertEquals("2026-12-25T12:15:00Z", release.releasedAt)
        assertEquals(
            "https://github.com/larxe1/Wallet/releases/download/v2.0.2/Money-Tracker.apk",
            release.apkDownloadUrl
        )
        assertEquals(9876543L, release.expectedSizeBytes)
        assertEquals("application/vnd.github+json", fallbackAccept.get())
        assertEquals("MoneyTracker-Android", fallbackUserAgent.get())
    }

    @Test
    fun fetchLatestRelease_mapsGitHubRateLimitToFriendlyMessage() = runBlocking {
        val port = startServer { httpServer, _ ->
            httpServer.route("/version.json") { _, res ->
                res.send(statusCode = 404)
            }
            httpServer.route("/api/latest") { _, res ->
                val body = """{"message":"API rate limit exceeded"}""".toByteArray(Charsets.UTF_8)
                res.send(statusCode = 403, body = body)
            }
        }

        try {
            checker.fetchLatestRelease(
                githubOwner = "larxe1",
                githubRepo = "Wallet",
                apkAssetName = "Money-Tracker.apk",
                versionJsonUrlOverride = "http://127.0.0.1:$port/version.json",
                githubApiUrlOverride = "http://127.0.0.1:$port/api/latest"
            )
            fail("Expected IOException for HTTP 403 rate limit")
        } catch (e: IOException) {
            assertTrue(
                "Expected rate limit message, got: ${e.message}",
                e.message.orEmpty().contains("rate limit", ignoreCase = true)
            )
        }
    }

    @Test
    fun downloadApkStreaming_follows302RedirectReportsProgressVerifiesSha256AndReusesCache() = runBlocking {
        val apkBytes = createSyntheticApkBytes(65536)
        val expectedSha = sha256Hex(apkBytes)
        val cdnHits = AtomicInteger(0)

        val port = startServer { httpServer, boundPort ->
            httpServer.route("/releases/download/v2.0.2/Money-Tracker.apk") { _, res ->
                res.send(
                    statusCode = 302,
                    headers = mapOf("Location" to "http://127.0.0.1:$boundPort/cdn/Money-Tracker.apk")
                )
            }

            httpServer.route("/cdn/Money-Tracker.apk") { _, res ->
                cdnHits.incrementAndGet()
                res.send(
                    statusCode = 200,
                    body = apkBytes,
                    headers = mapOf("Content-Type" to "application/vnd.android.package-archive")
                )
            }
        }

        val progressEvents = mutableListOf<Pair<Long, Long?>>()
        val downloadUrl = "http://127.0.0.1:$port/releases/download/v2.0.2/Money-Tracker.apk"

        val downloadedFile = checker.downloadApkStreaming(
            url = downloadUrl,
            destDir = tempDir,
            targetFileName = "money-tracker-v2.0.2.apk",
            expectedSha256 = expectedSha.uppercase(Locale.ROOT),
            expectedSizeBytes = apkBytes.size.toLong()
        ) { read, total ->
            progressEvents.add(read to total)
        }

        assertTrue(downloadedFile.exists())
        assertFalse(File(tempDir, "money-tracker-v2.0.2.apk.part").exists())
        assertTrue(AppUpdateChecker.hasValidZipMagic(downloadedFile))
        assertEquals(expectedSha, AppUpdateChecker.computeFileSha256(downloadedFile))
        assertEquals(1, cdnHits.get())
        assertTrue("Expected at least one progress callback", progressEvents.isNotEmpty())
        assertEquals(apkBytes.size.toLong(), progressEvents.last().first)
        assertEquals(apkBytes.size.toLong(), progressEvents.last().second)

        // Second call should reuse the verified cached APK without hitting the server again
        val cachedProgress = mutableListOf<Pair<Long, Long?>>()
        val cachedFile = checker.downloadApkStreaming(
            url = downloadUrl,
            destDir = tempDir,
            targetFileName = "money-tracker-v2.0.2.apk",
            expectedSha256 = expectedSha,
            expectedSizeBytes = apkBytes.size.toLong()
        ) { read, total ->
            cachedProgress.add(read to total)
        }

        assertEquals(downloadedFile.absolutePath, cachedFile.absolutePath)
        assertEquals(1, cdnHits.get())
        assertNotNull(cachedProgress.lastOrNull())
        assertEquals(apkBytes.size.toLong(), cachedProgress.last().first)
    }

    @Test
    fun downloadApkStreaming_rejectsHtmlCaptivePortalWithoutZipMagic() = runBlocking {
        val htmlBytes = "<html><body><h1>Wi-Fi Captive Portal Login</h1></body></html>".toByteArray(Charsets.UTF_8)

        val port = startServer { httpServer, _ ->
            httpServer.route("/apk") { _, res ->
                res.send(
                    statusCode = 200,
                    body = htmlBytes,
                    headers = mapOf("Content-Type" to "text/html")
                )
            }
        }

        try {
            checker.downloadApkStreaming(
                url = "http://127.0.0.1:$port/apk",
                destDir = tempDir,
                targetFileName = "captive.apk"
            )
            fail("Expected IOException for non-APK HTML payload")
        } catch (e: IOException) {
            assertTrue(
                "Expected captive portal/APK error, got: ${e.message}",
                e.message.orEmpty().contains("APK", ignoreCase = true)
            )
        }

        assertFalse(File(tempDir, "captive.apk").exists())
        assertFalse(File(tempDir, "captive.apk.part").exists())
    }

    @Test
    fun downloadApkStreaming_rejectsTruncatedContentLength() = runBlocking {
        val partialBytes = createSyntheticApkBytes(128)
        val declaredLength = 4096L

        val port = startServer { httpServer, _ ->
            httpServer.route("/truncated.apk") { _, res ->
                res.send(
                    statusCode = 200,
                    body = partialBytes,
                    declaredContentLength = declaredLength
                )
            }
        }

        try {
            checker.downloadApkStreaming(
                url = "http://127.0.0.1:$port/truncated.apk",
                destDir = tempDir,
                targetFileName = "truncated.apk"
            )
            fail("Expected IOException for truncated Content-Length response")
        } catch (_: IOException) {
            // Expected: either OkHttp detects premature EOF or length validation rejects it
        }

        assertFalse(File(tempDir, "truncated.apk").exists())
        assertFalse(File(tempDir, "truncated.apk.part").exists())
    }

    @Test
    fun downloadApkStreaming_rejectsSha256Mismatch() = runBlocking {
        val apkBytes = createSyntheticApkBytes(8192)
        val wrongSha = "0".repeat(64)

        val port = startServer { httpServer, _ ->
            httpServer.route("/bad-sha.apk") { _, res ->
                res.send(statusCode = 200, body = apkBytes)
            }
        }

        try {
            checker.downloadApkStreaming(
                url = "http://127.0.0.1:$port/bad-sha.apk",
                destDir = tempDir,
                targetFileName = "bad-sha.apk",
                expectedSha256 = wrongSha
            )
            fail("Expected IOException for SHA-256 mismatch")
        } catch (e: IOException) {
            assertTrue(
                "Expected SHA-256 mismatch error, got: ${e.message}",
                e.message.orEmpty().contains("SHA-256", ignoreCase = true)
            )
        }

        assertFalse(File(tempDir, "bad-sha.apk").exists())
        assertFalse(File(tempDir, "bad-sha.apk.part").exists())
    }

    @Test
    fun defaultChecker_rejectsInsecureHttpDownloadsAndIgnoresHttpManifestUrls() = runBlocking {
        val raw = """
            {
              "version": "2.0.2",
              "build": 18,
              "releasedAt": "2026-12-25T12:00:00Z",
              "releaseNotes": "HTTPS required in release builds.",
              "apkDownloadUrl": "http://10.0.2.2:18923/Money-Tracker.apk"
            }
        """.trimIndent()

        val releaseDefault = AppUpdateChecker.parseVersionJson(
            rawJson = raw,
            githubOwner = "larxe1",
            githubRepo = "Wallet",
            apkAssetName = "Money-Tracker.apk"
        )
        assertEquals(
            "https://github.com/larxe1/Wallet/releases/download/v2.0.2/Money-Tracker.apk",
            releaseDefault.apkDownloadUrl
        )

        val releaseDebug = AppUpdateChecker.parseVersionJson(
            rawJson = raw,
            githubOwner = "larxe1",
            githubRepo = "Wallet",
            apkAssetName = "Money-Tracker.apk",
            allowInsecureHttp = true
        )
        assertEquals(
            "http://10.0.2.2:18923/Money-Tracker.apk",
            releaseDebug.apkDownloadUrl
        )

        val strictChecker = AppUpdateChecker()
        try {
            strictChecker.downloadApkStreaming(
                url = "http://127.0.0.1:18923/Money-Tracker.apk",
                destDir = tempDir,
                targetFileName = "insecure.apk"
            )
            fail("Expected IOException when downloading over cleartext HTTP with default checker")
        } catch (e: IOException) {
            assertTrue(
                "Expected HTTPS requirement error, got: ${e.message}",
                e.message.orEmpty().contains("HTTPS", ignoreCase = true)
            )
        }
        assertFalse(File(tempDir, "insecure.apk").exists())
        assertFalse(File(tempDir, "insecure.apk.part").exists())
    }

    private class HttpRequest(
        val path: String,
        val query: String,
        private val headers: Map<String, String>
    ) {
        fun header(name: String): String? = headers[name.lowercase(Locale.ROOT)]
    }

    private class HttpResponse(private val output: OutputStream) {
        fun send(
            statusCode: Int,
            body: ByteArray = ByteArray(0),
            headers: Map<String, String> = emptyMap(),
            declaredContentLength: Long? = null
        ) {
            val sb = StringBuilder()
            sb.append("HTTP/1.1 ").append(statusCode).append(' ').append(reasonPhrase(statusCode)).append("\r\n")
            sb.append("Connection: close\r\n")
            for ((k, v) in headers) {
                sb.append(k).append(": ").append(v).append("\r\n")
            }
            if (statusCode != 204) {
                val contentLength = declaredContentLength ?: body.size.toLong()
                sb.append("Content-Length: ").append(contentLength).append("\r\n")
            }
            sb.append("\r\n")
            output.write(sb.toString().toByteArray(Charsets.US_ASCII))
            if (body.isNotEmpty()) {
                output.write(body)
            }
            output.flush()
        }

        private fun reasonPhrase(code: Int): String = when (code) {
            200 -> "OK"
            204 -> "No Content"
            302 -> "Found"
            403 -> "Forbidden"
            404 -> "Not Found"
            429 -> "Too Many Requests"
            else -> "Status"
        }
    }

    private class LoopbackHttpServer {
        private val serverSocket = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
        private val routes = ConcurrentHashMap<String, (HttpRequest, HttpResponse) -> Unit>()
        private val running = AtomicBoolean(false)
        private var acceptThread: Thread? = null

        val port: Int = serverSocket.localPort

        fun route(path: String, handler: (HttpRequest, HttpResponse) -> Unit) {
            routes[path] = handler
        }

        fun start() {
            if (!running.compareAndSet(false, true)) return
            acceptThread = Thread({
                while (running.get()) {
                    val socket = try {
                        serverSocket.accept()
                    } catch (_: IOException) {
                        break
                    }
                    try {
                        socket.use { client ->
                            client.soTimeout = 5000
                            val reader = BufferedReader(InputStreamReader(client.getInputStream(), Charsets.US_ASCII))
                            val requestLine = reader.readLine() ?: return@use
                            val parts = requestLine.split(' ')
                            if (parts.size < 2) return@use
                            val rawTarget = parts[1]
                            val path = rawTarget.substringBefore('?')
                            val query = rawTarget.substringAfter('?', "")

                            val headers = mutableMapOf<String, String>()
                            while (true) {
                                val line = reader.readLine() ?: break
                                if (line.isEmpty()) break
                                val colon = line.indexOf(':')
                                if (colon > 0) {
                                    val key = line.substring(0, colon).trim().lowercase(Locale.ROOT)
                                    val value = line.substring(colon + 1).trim()
                                    headers[key] = value
                                }
                            }

                            val response = HttpResponse(client.getOutputStream())
                            val handler = routes[path]
                            if (handler != null) {
                                handler(HttpRequest(path, query, headers), response)
                            } else {
                                response.send(404, "Not Found".toByteArray(Charsets.UTF_8))
                            }
                        }
                    } catch (_: IOException) {
                        // Ignore client disconnect during test teardown
                    }
                }
            }, "loopback-http-test-server").apply {
                isDaemon = true
                start()
            }
        }

        fun stop() {
            running.set(false)
            runCatching { serverSocket.close() }
            runCatching { acceptThread?.join(1000) }
        }
    }
}
