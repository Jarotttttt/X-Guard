package com.xguard.app.service.email

import android.content.Intent
import androidx.core.net.toUri

class EmailComposerIntentFactory {

    fun createComposerIntent(
        draft: EmailReportDraft,
        chooserTitle: CharSequence,
    ): Intent = Intent.createChooser(createDirectEmailIntent(draft), chooserTitle)

    fun createDirectEmailIntent(draft: EmailReportDraft): Intent =
        Intent(Intent.ACTION_SENDTO).apply {
            data = MAILTO_URI.toUri()
            val recipient = draft.recipient?.trim()?.takeIf { it.isNotEmpty() }
            if (recipient != null) {
                putExtra(Intent.EXTRA_EMAIL, arrayOf(recipient))
            }
            putExtra(Intent.EXTRA_SUBJECT, draft.subject)
            putExtra(Intent.EXTRA_TEXT, draft.body)
        }

    private companion object {
        const val MAILTO_URI = "mailto:"
    }
}

object EmailAddressValidator {
    private const val MAX_EMAIL_LENGTH = 254
    private const val MAX_LOCAL_LENGTH = 64
    private const val MAX_DOMAIN_LENGTH = 253
    private val LOCAL_PART_REGEX = Regex("^[A-Za-z0-9!#$%&'*+/=?^_`{|}~.-]+$")
    private val DOMAIN_LABEL_REGEX = Regex("^[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?$")
    private val TLD_REGEX = Regex("^(?:[A-Za-z]{2,63}|xn--[A-Za-z0-9-]{2,59})$")

    fun isValid(email: String): Boolean {
        if (email.isEmpty() || email.length > MAX_EMAIL_LENGTH) return false
        if (email.any { it.isWhitespace() }) return false

        val atIndex = email.indexOf('@')
        if (atIndex <= 0 || atIndex != email.lastIndexOf('@')) return false

        val local = email.substring(0, atIndex)
        val domain = email.substring(atIndex + 1)
        return isValidLocalPart(local) && isValidDomainPart(domain)
    }

    private fun isValidLocalPart(local: String): Boolean {
        if (local.length > MAX_LOCAL_LENGTH) return false
        if (local.startsWith('.') || local.endsWith('.') || local.contains("..")) return false
        return LOCAL_PART_REGEX.matches(local)
    }

    private fun isValidDomainPart(domain: String): Boolean {
        if (domain.isEmpty() || domain.length > MAX_DOMAIN_LENGTH) return false
        if (domain.startsWith('.') || domain.endsWith('.') || !domain.contains('.')) return false

        val labels = domain.split('.')
        if (labels.any { it.isEmpty() || !DOMAIN_LABEL_REGEX.matches(it) }) return false
        return TLD_REGEX.matches(labels.last())
    }
}
