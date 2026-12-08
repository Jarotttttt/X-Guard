package com.xguard.app.service.email

import android.content.Intent
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class EmailComposerIntentFactoryTest {

    private val factory = EmailComposerIntentFactory()

    @Test
    fun `createDirectEmailIntent builds ACTION_SENDTO intent with mailto uri, recipient, subject, and body`() {
        val draft = EmailReportDraft(
            recipient = "  owner@example.com  ",
            subject = "[X-Guard] Laporan Aktivitas Autentikasi Gagal",
            body = "Isi laporan lokal",
        )

        val intent = factory.createDirectEmailIntent(draft)

        assertEquals(Intent.ACTION_SENDTO, intent.action)
        assertEquals(Uri.parse("mailto:"), intent.data)
        assertArrayEquals(
            arrayOf("owner@example.com"),
            intent.getStringArrayExtra(Intent.EXTRA_EMAIL),
        )
        assertEquals("[X-Guard] Laporan Aktivitas Autentikasi Gagal", intent.getStringExtra(Intent.EXTRA_SUBJECT))
        assertEquals("Isi laporan lokal", intent.getStringExtra(Intent.EXTRA_TEXT))
    }

    @Test
    fun `createDirectEmailIntent omits EXTRA_EMAIL when recipient is null or blank`() {
        val nullRecipientIntent = factory.createDirectEmailIntent(
            EmailReportDraft(recipient = null, subject = "Subjek", body = "Isi"),
        )
        assertFalse(nullRecipientIntent.hasExtra(Intent.EXTRA_EMAIL))

        val blankRecipientIntent = factory.createDirectEmailIntent(
            EmailReportDraft(recipient = "   ", subject = "Subjek", body = "Isi"),
        )
        assertFalse(blankRecipientIntent.hasExtra(Intent.EXTRA_EMAIL))
    }

    @Test
    fun `createComposerIntent wraps ACTION_SENDTO intent inside ACTION_CHOOSER with title`() {
        val draft = EmailReportDraft(
            recipient = "security@example.com",
            subject = "[X-Guard] Laporan Aktivitas Autentikasi Gagal",
            body = "Laporan detail",
        )

        val chooserIntent = factory.createComposerIntent(
            draft = draft,
            chooserTitle = "Pilih aplikasi email",
        )

        assertEquals(Intent.ACTION_CHOOSER, chooserIntent.action)
        assertEquals("Pilih aplikasi email", chooserIntent.getCharSequenceExtra(Intent.EXTRA_TITLE))

        @Suppress("DEPRECATION")
        val targetIntent = chooserIntent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
        assertNotNull(targetIntent)
        assertEquals(Intent.ACTION_SENDTO, targetIntent?.action)
        assertEquals(Uri.parse("mailto:"), targetIntent?.data)
        assertArrayEquals(
            arrayOf("security@example.com"),
            targetIntent?.getStringArrayExtra(Intent.EXTRA_EMAIL),
        )
        assertEquals(draft.subject, targetIntent?.getStringExtra(Intent.EXTRA_SUBJECT))
        assertEquals(draft.body, targetIntent?.getStringExtra(Intent.EXTRA_TEXT))
    }

    @Test
    fun `EmailAddressValidator validates standard emails and rejects malformed ones on Android`() {
        assertTrue(EmailAddressValidator.isValid("owner@example.com"))
        assertTrue(EmailAddressValidator.isValid("first.last+xguard@sub.domain.co.id"))
        assertFalse(EmailAddressValidator.isValid(""))
        assertFalse(EmailAddressValidator.isValid("invalid-email"))
        assertFalse(EmailAddressValidator.isValid("owner@domain"))
    }
}
