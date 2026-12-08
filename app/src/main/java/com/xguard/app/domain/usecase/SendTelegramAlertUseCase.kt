package com.xguard.app.domain.usecase

import com.xguard.app.core.common.suspendRunCatching
import com.xguard.app.domain.model.TelegramAlertStatus
import com.xguard.app.domain.repository.IntrusionRepository
import com.xguard.app.domain.repository.SettingsRepository
import com.xguard.app.service.telegram.TelegramAlertFormatter
import com.xguard.app.service.telegram.TelegramBotApiClient
import java.io.File
import kotlinx.coroutines.flow.firstOrNull

class SendTelegramAlertUseCase(
    private val intrusionRepository: IntrusionRepository,
    private val settingsRepository: SettingsRepository,
    private val apiClient: TelegramBotApiClient,
    private val formatter: TelegramAlertFormatter,
) {
    suspend operator fun invoke(eventId: String): Result<Unit> = suspendRunCatching {
        val event = intrusionRepository.observeEventById(eventId).firstOrNull()
            ?: return@suspendRunCatching
        val settings = settingsRepository.getCurrentSettings().getOrThrow()
        val token = settings.telegramBotToken?.trim()
        val chatId = settings.telegramChatId?.trim()

        if (!settings.telegramEnabled || token.isNullOrEmpty() || chatId.isNullOrEmpty()) {
            intrusionRepository.updateTelegramStatus(eventId, TelegramAlertStatus.NOT_CONFIGURED)
                .getOrThrow()
            return@suspendRunCatching
        }

        val caption = formatter.formatAlertCaption(event)
        val photoFile = event.photoPath
            ?.let(::File)
            ?.takeIf { it.exists() && it.isFile && it.length() > 0L }

        val deliveryResult = if (photoFile != null) {
            val photoResult = apiClient.sendPhoto(
                botToken = token,
                chatId = chatId,
                photoFile = photoFile,
                caption = caption,
            )
            if (photoResult.isSuccess) {
                photoResult
            } else {
                apiClient.sendMessage(
                    botToken = token,
                    chatId = chatId,
                    text = caption,
                )
            }
        } else {
            apiClient.sendMessage(
                botToken = token,
                chatId = chatId,
                text = caption,
            )
        }

        if (deliveryResult.isSuccess) {
            intrusionRepository.updateTelegramStatus(eventId, TelegramAlertStatus.SENT)
                .getOrThrow()
        } else {
            intrusionRepository.updateTelegramStatus(eventId, TelegramAlertStatus.FAILED)
            throw deliveryResult.exceptionOrNull()
                ?: IllegalStateException("Pengiriman peringatan Telegram gagal.")
        }
    }
}
