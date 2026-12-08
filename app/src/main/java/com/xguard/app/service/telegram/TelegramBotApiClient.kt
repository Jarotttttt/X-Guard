package com.xguard.app.service.telegram

import com.xguard.app.core.common.DispatchersProvider
import java.io.BufferedOutputStream
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

interface TelegramBotApiClient {
    suspend fun sendMessage(botToken: String, chatId: String, text: String): Result<Unit>
    suspend fun sendPhoto(botToken: String, chatId: String, photoFile: File, caption: String): Result<Unit>
    suspend fun sendMediaGroup(
        botToken: String,
        chatId: String,
        photoFiles: List<File>,
        caption: String,
    ): Result<Unit> = photoFiles.firstOrNull()?.let { first ->
        sendPhoto(botToken = botToken, chatId = chatId, photoFile = first, caption = caption)
    } ?: sendMessage(botToken = botToken, chatId = chatId, text = caption)
    suspend fun detectLatestChatId(botToken: String): Result<String>
}

class HttpTelegramBotApiClient(
    private val dispatchers: DispatchersProvider,
    private val baseUrl: String = DEFAULT_BASE_URL,
) : TelegramBotApiClient {

    private val normalizedBaseUrl: String = baseUrl.trimEnd('/')

    override suspend fun sendMessage(
        botToken: String,
        chatId: String,
        text: String,
    ): Result<Unit> = withContext(dispatchers.io) {
        val token = botToken.trim()
        val targetChatId = chatId.trim()
        if (token.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Token bot Telegram wajib diisi."))
        }
        if (targetChatId.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Chat ID Telegram wajib diisi."))
        }
        if (text.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Pesan Telegram tidak boleh kosong."))
        }

        executeRequest(token) {
            val connection = openConnection("$normalizedBaseUrl/bot$token/sendMessage", method = "POST")
            try {
                connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
                connection.doOutput = true
                val formBody = buildString {
                    append("chat_id=")
                    append(URLEncoder.encode(targetChatId, UTF_8))
                    append("&text=")
                    append(URLEncoder.encode(text, UTF_8))
                }
                connection.outputStream.use { output ->
                    output.write(formBody.toByteArray(Charsets.UTF_8))
                }
                parseTelegramOkResponse(connection, token)
                Unit
            } finally {
                connection.disconnect()
            }
        }
    }

    override suspend fun sendPhoto(
        botToken: String,
        chatId: String,
        photoFile: File,
        caption: String,
    ): Result<Unit> = withContext(dispatchers.io) {
        val token = botToken.trim()
        val targetChatId = chatId.trim()
        if (token.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Token bot Telegram wajib diisi."))
        }
        if (targetChatId.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Chat ID Telegram wajib diisi."))
        }
        if (!photoFile.exists() || !photoFile.isFile || photoFile.length() <= 0L) {
            return@withContext Result.failure(IllegalArgumentException("File foto bukti tidak ditemukan atau kosong."))
        }

        executeRequest(token) {
            val boundary = "----XGuardBoundary${UUID.randomUUID().toString().replace("-", "")}"
            val connection = openConnection("$normalizedBaseUrl/bot$token/sendPhoto", method = "POST")
            try {
                connection.setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
                connection.doOutput = true
                BufferedOutputStream(connection.outputStream).use { out ->
                    writeTextPart(out, boundary, name = "chat_id", value = targetChatId)
                    writeTextPart(
                        out,
                        boundary,
                        name = "caption",
                        value = caption.take(TelegramAlertFormatter.MAX_CAPTION_LENGTH),
                    )
                    writeFilePart(out, boundary, name = "photo", file = photoFile)
                    out.write("--$boundary--\r\n".toByteArray(Charsets.UTF_8))
                    out.flush()
                }
                parseTelegramOkResponse(connection, token)
                Unit
            } finally {
                connection.disconnect()
            }
        }
    }

    override suspend fun sendMediaGroup(
        botToken: String,
        chatId: String,
        photoFiles: List<File>,
        caption: String,
    ): Result<Unit> = withContext(dispatchers.io) {
        val token = botToken.trim()
        val targetChatId = chatId.trim()
        if (token.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Token bot Telegram wajib diisi."))
        }
        if (targetChatId.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Chat ID Telegram wajib diisi."))
        }
        val validFiles = photoFiles.filter { it.exists() && it.isFile && it.length() > 0L }
        if (validFiles.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("File foto bukti tidak ditemukan atau kosong."))
        }
        if (validFiles.size == 1) {
            return@withContext sendPhoto(
                botToken = token,
                chatId = targetChatId,
                photoFile = validFiles.first(),
                caption = caption,
            )
        }

        val mediaArray = JSONArray().apply {
            validFiles.forEachIndexed { index, _ ->
                val item = JSONObject().apply {
                    put("type", "photo")
                    put("media", "attach://photo$index")
                    if (index == 0 && caption.isNotBlank()) {
                        put("caption", caption.take(TelegramAlertFormatter.MAX_CAPTION_LENGTH))
                    }
                }
                put(item)
            }
        }

        executeRequest(token) {
            val boundary = "----XGuardBoundary${UUID.randomUUID().toString().replace("-", "")}"
            val connection = openConnection("$normalizedBaseUrl/bot$token/sendMediaGroup", method = "POST")
            try {
                connection.setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
                connection.doOutput = true
                BufferedOutputStream(connection.outputStream).use { out ->
                    writeTextPart(out, boundary, name = "chat_id", value = targetChatId)
                    writeTextPart(out, boundary, name = "media", value = mediaArray.toString())
                    validFiles.forEachIndexed { index, file ->
                        writeFilePart(out, boundary, name = "photo$index", file = file)
                    }
                    out.write("--$boundary--\r\n".toByteArray(Charsets.UTF_8))
                    out.flush()
                }
                parseTelegramOkResponse(connection, token)
                Unit
            } finally {
                connection.disconnect()
            }
        }
    }

    override suspend fun detectLatestChatId(botToken: String): Result<String> = withContext(dispatchers.io) {
        val token = botToken.trim()
        if (token.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Token bot Telegram wajib diisi."))
        }

        executeRequest(token) {
            val connection = openConnection("$normalizedBaseUrl/bot$token/getUpdates?limit=$UPDATES_LIMIT", method = "GET")
            try {
                val json = parseTelegramOkResponse(connection, token)
                val updates = json.optJSONArray("result")
                if (updates != null) {
                    for (index in (updates.length() - 1) downTo 0) {
                        val update = updates.optJSONObject(index) ?: continue
                        val chat = update.optJSONObject("message")?.optJSONObject("chat")
                            ?: update.optJSONObject("edited_message")?.optJSONObject("chat")
                            ?: update.optJSONObject("channel_post")?.optJSONObject("chat")
                        val rawId = chat?.opt("id")
                        val chatId = when (rawId) {
                            is Number -> rawId.toLong().toString()
                            is String -> rawId.trim().takeIf { it.isNotEmpty() }
                            else -> null
                        }
                        if (chatId != null) {
                            return@executeRequest chatId
                        }
                    }
                }
                throw IllegalStateException(NO_UPDATES_MESSAGE)
            } finally {
                connection.disconnect()
            }
        }
    }

    private inline fun <T> executeRequest(
        token: String,
        block: () -> T,
    ): Result<T> = try {
        Result.success(block())
    } catch (cancellationException: CancellationException) {
        throw cancellationException
    } catch (illegalState: IllegalStateException) {
        Result.failure(IllegalStateException(sanitizeMessage(illegalState.message, token), illegalState))
    } catch (ioException: IOException) {
        Result.failure(IOException(sanitizeMessage(ioException.message, token), ioException))
    } catch (throwable: Throwable) {
        Result.failure(IOException(sanitizeMessage(throwable.message, token), throwable))
    }

    private fun openConnection(url: String, method: String): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = CONNECT_TIMEOUT_MILLIS
            readTimeout = READ_TIMEOUT_MILLIS
            useCaches = false
        }

    private fun parseTelegramOkResponse(connection: HttpURLConnection, token: String): JSONObject {
        val statusCode = connection.responseCode
        val stream = if (statusCode in 200..299) connection.inputStream else connection.errorStream
        val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
        val json = try {
            if (body.isBlank()) null else JSONObject(body)
        } catch (_: JSONException) {
            null
        }
        val ok = json?.optBoolean("ok", false) == true
        if (statusCode in 200..299 && ok) {
            return json!!
        }
        val description = json?.optString("description")
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?.let { sanitizeMessage(it, token) }
        val detail = description ?: "respons HTTP $statusCode"
        throw IOException("Permintaan Telegram gagal ($statusCode): $detail")
    }

    private fun writeTextPart(
        out: BufferedOutputStream,
        boundary: String,
        name: String,
        value: String,
    ) {
        val header = buildString {
            append("--").append(boundary).append("\r\n")
            append("Content-Disposition: form-data; name=\"").append(name).append("\"\r\n")
            append("Content-Type: text/plain; charset=UTF-8\r\n\r\n")
        }
        out.write(header.toByteArray(Charsets.UTF_8))
        out.write(value.toByteArray(Charsets.UTF_8))
        out.write("\r\n".toByteArray(Charsets.UTF_8))
    }

    private fun writeFilePart(
        out: BufferedOutputStream,
        boundary: String,
        name: String,
        file: File,
    ) {
        val safeFileName = file.name
            .replace("\"", "")
            .replace("\r", "")
            .replace("\n", "")
            .ifBlank { "intruder.jpg" }
        val header = buildString {
            append("--").append(boundary).append("\r\n")
            append("Content-Disposition: form-data; name=\"")
            append(name)
            append("\"; filename=\"")
            append(safeFileName)
            append("\"\r\n")
            append("Content-Type: image/jpeg\r\n\r\n")
        }
        out.write(header.toByteArray(Charsets.UTF_8))
        file.inputStream().use { input ->
            input.copyTo(out)
        }
        out.write("\r\n".toByteArray(Charsets.UTF_8))
    }

    private fun sanitizeMessage(message: String?, token: String): String {
        val raw = message?.takeIf { it.isNotBlank() } ?: "Koneksi ke Telegram gagal."
        return if (token.isNotEmpty()) raw.replace(token, "[REDACTED]") else raw
    }

    companion object {
        const val DEFAULT_BASE_URL = "https://api.telegram.org"
        private const val CONNECT_TIMEOUT_MILLIS = 10_000
        private const val READ_TIMEOUT_MILLIS = 15_000
        private const val UPDATES_LIMIT = 20
        private const val UTF_8 = "UTF-8"
        private const val NO_UPDATES_MESSAGE =
            "Belum ada pesan masuk ke bot. Kirim /start ke bot Telegram Anda terlebih dahulu lalu coba lagi."
    }
}
