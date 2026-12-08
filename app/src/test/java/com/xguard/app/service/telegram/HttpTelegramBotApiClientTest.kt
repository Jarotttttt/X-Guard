package com.xguard.app.service.telegram

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.xguard.app.core.common.DispatchersProvider
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class HttpTelegramBotApiClientTest {

    @Rule
    @JvmField
    val tempFolder = TemporaryFolder()

    private lateinit var server: LocalHttpTestServer
    private lateinit var baseUrl: String
    private lateinit var client: HttpTelegramBotApiClient

    private val dispatchers = object : DispatchersProvider {
        override val io: CoroutineDispatcher = Dispatchers.IO
        override val default: CoroutineDispatcher = Dispatchers.Default
        override val main: CoroutineDispatcher = Dispatchers.Main
    }

    @Before
    fun setUp() {
        server = LocalHttpTestServer()
        server.start()
        baseUrl = "http://127.0.0.1:${server.port}"
        client = HttpTelegramBotApiClient(
            dispatchers = dispatchers,
            baseUrl = baseUrl,
        )
    }

    @After
    fun tearDown() {
        server.stop()
    }

    @Test
    fun `sendMessage posts form-urlencoded body to bot endpoint and returns success on ok true`() = runTest {
        var capturedRequest: CapturedHttpRequest? = null

        server.register("/bot12345:SECRET_TOKEN/sendMessage") { request ->
            capturedRequest = request
            200 to """{"ok":true,"result":{"message_id":42}}"""
        }

        val result = client.sendMessage(
            botToken = "12345:SECRET_TOKEN",
            chatId = "-100123456",
            text = "Halo & Peringatan X-Guard",
        )

        assertTrue(result.isSuccess)
        val captured = requireNotNull(capturedRequest)
        assertEquals("POST", captured.method)
        assertEquals("/bot12345:SECRET_TOKEN/sendMessage", captured.path)
        assertTrue(captured.headers["content-type"]?.startsWith("application/x-www-form-urlencoded") == true)
        val params = parseFormBody(String(captured.body, Charsets.UTF_8))
        assertEquals("-100123456", params["chat_id"])
        assertEquals("Halo & Peringatan X-Guard", params["text"])
    }

    @Test
    fun `sendMessage fails on HTTP error or ok false without leaking botToken`() = runTest {
        val secretToken = "99999:DO_NOT_LEAK_TOKEN"
        server.register("/bot$secretToken/sendMessage") { _ ->
            401 to """{"ok":false,"error_code":401,"description":"Unauthorized"}"""
        }

        val result = client.sendMessage(
            botToken = secretToken,
            chatId = "12345",
            text = "Test",
        )

        assertTrue(result.isFailure)
        val errorMessage = result.exceptionOrNull()?.message.orEmpty()
        assertFalse(errorMessage.contains(secretToken))
        assertTrue(errorMessage.contains("Unauthorized") || errorMessage.contains("401"))
    }

    @Test
    fun `sendPhoto posts multipart form-data with chat_id caption and photo bytes`() = runTest {
        var capturedRequest: CapturedHttpRequest? = null

        server.register("/bot12345:TOKEN/sendPhoto") { request ->
            capturedRequest = request
            200 to """{"ok":true,"result":{"message_id":77}}"""
        }

        val jpegBytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 0x01, 0x02, 0x03)
        val photoFile = tempFolder.newFile("intruder_test.jpg").apply {
            writeBytes(jpegBytes)
        }

        val result = client.sendPhoto(
            botToken = "12345:TOKEN",
            chatId = "555111",
            photoFile = photoFile,
            caption = "X-Guard Alert Caption",
        )

        assertTrue(result.isSuccess)
        val captured = requireNotNull(capturedRequest)
        assertTrue(captured.headers["content-type"]?.startsWith("multipart/form-data; boundary=") == true)
        val payloadText = String(captured.body, Charsets.ISO_8859_1)
        assertTrue(payloadText.contains("name=\"chat_id\""))
        assertTrue(payloadText.contains("555111"))
        assertTrue(payloadText.contains("name=\"caption\""))
        assertTrue(payloadText.contains("X-Guard Alert Caption"))
        assertTrue(payloadText.contains("name=\"photo\"; filename=\"intruder_test.jpg\""))
        assertTrue(payloadText.contains("Content-Type: image/jpeg"))
        assertTrue(containsSubarray(captured.body, jpegBytes))
    }

    @Test
    fun `detectLatestChatId scans updates newest to oldest across message edited_message and channel_post`() =
        runTest {
            var capturedQuery: String? = null
            server.register("/bot12345:TOKEN/getUpdates") { request ->
                capturedQuery = request.query
                200 to """
                    {
                      "ok": true,
                      "result": [
                        {"update_id": 1, "message": {"chat": {"id": 111}}},
                        {"update_id": 2, "edited_message": {"chat": {"id": 222}}},
                        {"update_id": 3, "channel_post": {"chat": {"id": -100333444}}}
                      ]
                    }
                """.trimIndent()
            }

            val result = client.detectLatestChatId("12345:TOKEN")

            assertTrue(result.isSuccess)
            assertEquals("limit=20", capturedQuery)
            assertEquals("-100333444", result.getOrNull())
        }

    @Test
    fun `detectLatestChatId returns descriptive Indonesian IllegalStateException when no chat updates exist`() =
        runTest {
            server.register("/bot12345:TOKEN/getUpdates") { _ ->
                200 to """{"ok": true, "result": []}"""
            }

            val result = client.detectLatestChatId("12345:TOKEN")

            assertTrue(result.isFailure)
            val error = result.exceptionOrNull()
            assertTrue(error is IllegalStateException)
            assertEquals(
                "Belum ada pesan masuk ke bot. Kirim /start ke bot Telegram Anda terlebih dahulu lalu coba lagi.",
                error?.message,
            )
        }

    @Test
    fun `rejects blank token chatId or missing photoFile before network call`() = runTest {
        val blankTokenSend = client.sendMessage("   ", "123", "hi")
        assertTrue(blankTokenSend.isFailure)

        val blankChatSend = client.sendMessage("123:ABC", "   ", "hi")
        assertTrue(blankChatSend.isFailure)

        val missingFile = File(tempFolder.root, "does-not-exist.jpg")
        val missingPhotoSend = client.sendPhoto("123:ABC", "123", missingFile, "caption")
        assertTrue(missingPhotoSend.isFailure)

        val blankTokenDetect = client.detectLatestChatId(" ")
        assertTrue(blankTokenDetect.isFailure)
    }

    private fun parseFormBody(body: String): Map<String, String> =
        body.split("&").associate { pair ->
            val (key, value) = pair.split("=", limit = 2)
            URLDecoder.decode(key, "UTF-8") to URLDecoder.decode(value, "UTF-8")
        }

    private fun containsSubarray(haystack: ByteArray, needle: ByteArray): Boolean {
        if (needle.isEmpty() || haystack.size < needle.size) return false
        for (start in 0..(haystack.size - needle.size)) {
            var matched = true
            for (i in needle.indices) {
                if (haystack[start + i] != needle[i]) {
                    matched = false
                    break
                }
            }
            if (matched) return true
        }
        return false
    }

    private data class CapturedHttpRequest(
        val method: String,
        val path: String,
        val query: String?,
        val headers: Map<String, String>,
        val body: ByteArray,
    )

    private class LocalHttpTestServer {
        private val serverSocket = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
        private val executor = Executors.newCachedThreadPool()
        private val routes = ConcurrentHashMap<String, (CapturedHttpRequest) -> Pair<Int, String>>()
        @Volatile
        private var running = false

        val port: Int get() = serverSocket.localPort

        fun register(path: String, handler: (CapturedHttpRequest) -> Pair<Int, String>) {
            routes[path] = handler
        }

        fun start() {
            running = true
            executor.execute {
                while (running) {
                    val socket = try {
                        serverSocket.accept()
                    } catch (_: Exception) {
                        break
                    }
                    executor.execute { handleSocket(socket) }
                }
            }
        }

        fun stop() {
            running = false
            runCatching { serverSocket.close() }
            executor.shutdownNow()
        }

        private fun handleSocket(socket: Socket) {
            socket.use { client ->
                val input = client.getInputStream()
                val headerBytes = readUntilHeaderEnd(input) ?: return
                val headerText = String(headerBytes, Charsets.ISO_8859_1)
                val lines = headerText.split("\r\n")
                val requestLineParts = lines.firstOrNull()?.split(" ") ?: return
                if (requestLineParts.size < 2) return

                val method = requestLineParts[0]
                val target = requestLineParts[1]
                val queryIdx = target.indexOf('?')
                val path = if (queryIdx >= 0) target.substring(0, queryIdx) else target
                val query = if (queryIdx >= 0) target.substring(queryIdx + 1) else null

                val headers = linkedMapOf<String, String>()
                lines.drop(1).forEach { line ->
                    val colon = line.indexOf(':')
                    if (colon > 0) {
                        val key = line.substring(0, colon).trim().lowercase()
                        val value = line.substring(colon + 1).trim()
                        headers[key] = value
                    }
                }

                val contentLength = headers["content-length"]?.toIntOrNull() ?: 0
                val body = if (contentLength > 0) {
                    readExactBytes(input, contentLength)
                } else {
                    ByteArray(0)
                }

                val handler = routes[path]
                val (statusCode, responseText) = handler?.invoke(
                    CapturedHttpRequest(method, path, query, headers, body),
                ) ?: (404 to """{"ok":false,"description":"Not Found"}""")

                val responseBytes = responseText.toByteArray(Charsets.UTF_8)
                val out = client.getOutputStream()
                val statusHeader = buildString {
                    append("HTTP/1.1 ").append(statusCode).append(" OK\r\n")
                    append("Content-Type: application/json; charset=UTF-8\r\n")
                    append("Content-Length: ").append(responseBytes.size).append("\r\n")
                    append("Connection: close\r\n\r\n")
                }.toByteArray(Charsets.ISO_8859_1)
                out.write(statusHeader)
                out.write(responseBytes)
                out.flush()
            }
        }

        private fun readUntilHeaderEnd(input: InputStream): ByteArray? {
            val buffer = ByteArrayOutputStream()
            var matchState = 0
            while (true) {
                val b = input.read()
                if (b == -1) return null
                buffer.write(b)
                matchState = when {
                    matchState == 0 && b == '\r'.code -> 1
                    matchState == 1 && b == '\n'.code -> 2
                    matchState == 2 && b == '\r'.code -> 3
                    matchState == 3 && b == '\n'.code -> 4
                    b == '\r'.code -> 1
                    else -> 0
                }
                if (matchState == 4) {
                    return buffer.toByteArray()
                }
            }
        }

        private fun readExactBytes(input: InputStream, count: Int): ByteArray {
            val result = ByteArray(count)
            var offset = 0
            while (offset < count) {
                val read = input.read(result, offset, count - offset)
                if (read == -1) break
                offset += read
            }
            return result
        }
    }
}
