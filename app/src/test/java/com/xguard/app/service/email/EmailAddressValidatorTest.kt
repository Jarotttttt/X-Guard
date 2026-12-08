package com.xguard.app.service.email

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EmailAddressValidatorTest {

    @Test
    fun `accepts valid email addresses on pure JVM`() {
        val validAddresses = listOf(
            "owner@example.com",
            "first.last@example.co.id",
            "user+xguard@sub.domain.org",
            "user_1-2@x-guard.id",
            "USER123@EXAMPLE.COM",
        )

        validAddresses.forEach { address ->
            assertTrue("Expected valid email: $address", EmailAddressValidator.isValid(address))
        }
    }

    @Test
    fun `rejects empty, whitespace, missing parts, bad dots, bad hyphens, and short TLDs on pure JVM`() {
        val invalidAddresses = listOf(
            "",
            "   ",
            "plainaddress",
            "@example.com",
            "owner@",
            "owner@domain",
            "owner@.com",
            "owner@com.",
            "owner@domain..com",
            "owner..name@example.com",
            ".owner@example.com",
            "owner.@example.com",
            "owner@-domain.com",
            "owner@domain-.com",
            "owner name@example.com",
            "owner@exam ple.com",
            "owner@@example.com",
            "owner@example.c",
            " owner@example.com",
            "owner@example.com ",
        )

        invalidAddresses.forEach { address ->
            assertFalse("Expected invalid email: '$address'", EmailAddressValidator.isValid(address))
        }
    }
}
