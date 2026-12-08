package com.xguard.app.domain.usecase

import com.xguard.app.service.telegram.TelegramBotApiClient
import java.io.File
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DetectTelegramChatIdUseCaseTest {

    @Test
    fun `rejects blank botToken without calling API`() = runTest {
        val apiClient = RecordingDetectApiClient()
        val useCase = DetectTelegramChatIdUseCase(apiClient)

        assertTrue(useCase("").isFailure)
        assertTrue(useCase("   ").isFailure)
        assertTrue(apiClient.calledTokens.isEmpty())
    }

    @Test
    fun `trims token delegates to detectLatestChatId and propagates result`() = runTest {
        val apiClient = RecordingDetectApiClient(result = Result.success("77889900"))
        val useCase = DetectTelegramChatIdUseCase(apiClient)

        val result = useCase("  123:ABC_TOKEN  ")

        assertTrue(result.isSuccess)
        assertEquals("77889900", result.getOrNull())
        assertEquals(listOf("123:ABC_TOKEN"), apiClient.calledTokens)

        val failureError = IllegalStateException("Belum ada pesan masuk")
        val failingUseCase = DetectTelegramChatIdUseCase(
            RecordingDetectApiClient(result = Result.failure(failureError)),
        )
        val failureResult = failingUseCase("123:ABC")
        assertTrue(failureResult.isFailure)
        assertEquals(failureError, failureResult.exceptionOrNull())
    }

    private class RecordingDetectApiClient(
        private val result: Result<String> = Result.success("12345"),
    ) : TelegramBotApiClient {
        val calledTokens = mutableListOf<String>()

        override suspend fun sendMessage(botToken: String, chatId: String, text: String): Result<Unit> =
            Result.failure(UnsupportedOperationException())

        override suspend fun sendPhoto(
            botToken: String,
            chatId: String,
            photoFile: File,
            caption: String,
        ): Result<Unit> = Result.failure(UnsupportedOperationException())

        override suspend fun detectLatestChatId(botToken: String): Result<String> {
            calledTokens.add(botToken)
            return result
        }
    }
}
