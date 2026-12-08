package com.xguard.app.domain.usecase

import com.xguard.app.service.telegram.TelegramBotApiClient
import java.io.File
import java.io.IOException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TestTelegramAlertUseCaseTest {

    @Test
    fun `rejects blank botToken or blank chatId without calling API`() = runTest {
        val apiClient = RecordingTelegramApiClient()
        val useCase = TestTelegramAlertUseCase(apiClient)

        assertTrue(useCase("", "123").isFailure)
        assertTrue(useCase("   ", "123").isFailure)
        assertTrue(useCase("123:ABC", "").isFailure)
        assertTrue(useCase("123:ABC", "   ").isFailure)
        assertTrue(apiClient.calls.isEmpty())
    }

    @Test
    fun `trims credentials and sends Indonesian test message via sendMessage`() = runTest {
        val apiClient = RecordingTelegramApiClient()
        val useCase = TestTelegramAlertUseCase(apiClient)

        val result = useCase("  123:ABC  ", "  -100999  ")

        assertTrue(result.isSuccess)
        assertEquals(1, apiClient.calls.size)
        val (token, chatId, text) = apiClient.calls.single()
        assertEquals("123:ABC", token)
        assertEquals("-100999", chatId)
        assertEquals(
            "Uji koneksi X-Guard berhasil. Bot Telegram siap menerima peringatan keamanan perangkat.",
            text,
        )
    }

    @Test
    fun `propagates failure when sendMessage fails`() = runTest {
        val error = IOException("timeout")
        val apiClient = RecordingTelegramApiClient(result = Result.failure(error))
        val useCase = TestTelegramAlertUseCase(apiClient)

        val result = useCase("123:ABC", "999")

        assertTrue(result.isFailure)
        assertEquals(error, result.exceptionOrNull())
    }

    private class RecordingTelegramApiClient(
        private val result: Result<Unit> = Result.success(Unit),
    ) : TelegramBotApiClient {
        val calls = mutableListOf<Triple<String, String, String>>()

        override suspend fun sendMessage(botToken: String, chatId: String, text: String): Result<Unit> {
            calls.add(Triple(botToken, chatId, text))
            return result
        }

        override suspend fun sendPhoto(
            botToken: String,
            chatId: String,
            photoFile: File,
            caption: String,
        ): Result<Unit> = Result.failure(UnsupportedOperationException())

        override suspend fun detectLatestChatId(botToken: String): Result<String> =
            Result.failure(UnsupportedOperationException())
    }
}
