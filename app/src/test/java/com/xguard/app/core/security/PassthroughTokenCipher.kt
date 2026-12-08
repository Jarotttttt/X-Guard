package com.xguard.app.core.security

object PassthroughTokenCipher : TokenCipher {
    override fun encrypt(plainText: String): String = plainText
    override fun decrypt(cipherText: String): String = cipherText
}
