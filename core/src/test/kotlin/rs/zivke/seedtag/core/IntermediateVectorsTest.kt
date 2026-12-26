// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 zivke

package rs.zivke.seedtag.core

import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.params.Argon2Parameters
import org.junit.Assert.assertEquals
import org.junit.Test
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Board C35: intermediate-vectors.tsv, made by seedtag.py, holds every step of FORMAT.md section 2 for someone
 * writing a decoder from scratch. The app's code must give each value, and the full Argon2id and HMAC outputs are
 * worked out here straight from the description, not through SeedBox.
 */
class IntermediateVectorsTest {

    private fun hex(s: String) = ByteArray(s.length / 2) { s.substring(2 * it, 2 * it + 2).toInt(16).toByte() }
    private fun ByteArray.hex() = joinToString("") { "%02x".format(it) }

    private fun argon2id(pw: ByteArray, salt: ByteArray): ByteArray {
        val params = Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
            .withVersion(Argon2Parameters.ARGON2_VERSION_13)
            .withIterations(3).withMemoryAsKB(65536).withParallelism(1).withSalt(salt).build()
        return ByteArray(32).also { Argon2BytesGenerator().apply { init(params) }.generateBytes(pw, it) }
    }

    private fun hmac(key: ByteArray, message: String): ByteArray = Mac.getInstance("HmacSHA256").run {
        init(SecretKeySpec(key, "HmacSHA256"))
        doFinal(message.toByteArray(Charsets.US_ASCII))
    }

    @Test
    fun everyStepMatchesPython() {
        val rows =
            javaClass.getResource("/intermediate-vectors.tsv")!!.readText().lines().filter {
                it.isNotBlank()
            }.map { it.split("\t") }
        assertEquals(5, rows.size)
        for (r in rows) {
            val (pwHex, nfkd, entHex, words, saltOut, key, nonceOut) = r
            val (ct, blob, text, message, seedId, secret) = r.drop(7)
            val pw = String(hex(pwHex), Charsets.UTF_8).toCharArray()
            val entropy = hex(entHex)
            assertEquals(nfkd, SeedBox.passwordBytes(pw).hex())
            assertEquals(words, Bip39.entropyToWords(entropy).joinToString(" "))
            assertEquals(saltOut, argon2id(entropy, "seedtag-v1-salt".toByteArray(Charsets.US_ASCII)).hex())
            assertEquals(saltOut.substring(0, 32), SeedBox.derivedSalt(entropy).hex())
            assertEquals(key, argon2id(hex(nfkd), hex(saltOut.substring(0, 32))).hex())
            assertEquals(key, SeedBox.deriveKey(pw, hex(saltOut.substring(0, 32))).hex())
            assertEquals(nonceOut, hmac(hex(key), "seedtag-v1-nonce").hex())
            assertEquals(nonceOut.substring(0, 24), SeedBox.derivedNonce(hex(key)).hex())
            assertEquals(blob, "01" + saltOut.substring(0, 32) + nonceOut.substring(0, 24) + ct)
            assertEquals(blob, SeedBox.seal(entropy, pw).hex())
            assertEquals(text, SeedBox.toBase64(hex(blob)))
            val payload = byteArrayOf(2, 'e'.code.toByte(), 'n'.code.toByte()) + text.toByteArray(Charsets.US_ASCII)
            assertEquals(
                message,
                (byteArrayOf(0xD1.toByte(), 1, payload.size.toByte(), 'T'.code.toByte()) + payload).hex(),
            )
            assertEquals(seedId, SeedBox.fingerprint(entropy))
            assertEquals(secret, TagKey.secret(hex(key)).hex())
        }
    }

    private operator fun <T> List<T>.component6() = this[5]
    private operator fun <T> List<T>.component7() = this[6]
}
