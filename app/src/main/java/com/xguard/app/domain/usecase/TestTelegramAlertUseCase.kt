package com.xguard.app.domain.usecase

import com.xguard.app.service.telegram.TelegramBotApiClient

class TestTelegramAlertUseCase(
    private val apiClient: TelegramBotApiClient,
) {
    suspend operator fun invoke(botToken: String, chatId: String): Result<Unit> {
        val token = botToken.trim()
        val chat = chatId.trim()
        if (token.isEmpty()) {
            return Result.failure(IllegalArgumentException("Token bot Telegram wajib diisi."))
        }
        if (chat.isEmpty()) {
            return Result.failure(IllegalArgumentException("Chat ID Telegram wajib diisi."))
        }
        return apiClient.sendMessage(
            botToken = token,
            chatId = chat,
            text = TEST_CONNECTION_MESSAGE,
        )
    }

    companion object {
        const val TEST_CONNECTION_MESSAGE =
            "Uji koneksi X-Guard berhasil. Bot Telegram siap menerima peringatan keamanan perangkat."
    }
}
