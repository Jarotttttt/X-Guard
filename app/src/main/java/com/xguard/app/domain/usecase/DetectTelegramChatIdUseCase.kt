package com.xguard.app.domain.usecase

import com.xguard.app.service.telegram.TelegramBotApiClient

class DetectTelegramChatIdUseCase(
    private val apiClient: TelegramBotApiClient,
) {
    suspend operator fun invoke(botToken: String): Result<String> {
        val token = botToken.trim()
        if (token.isEmpty()) {
            return Result.failure(IllegalArgumentException("Token bot Telegram wajib diisi."))
        }
        return apiClient.detectLatestChatId(token)
    }
}
