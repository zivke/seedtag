// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 zivke

package rs.zivke.seedtag.core

/**
 * All recoverable errors the core can raise. Messages are safe to show to the user (never contain secrets) and plain
 * (board C21: `check-plain.py` scans core too); the expert side goes in [detail], shown only with technical details.
 */
sealed class SeedTagException(message: String, val detail: String? = null) : Exception(message) {
    class BadWordCount(count: Int) : SeedTagException("Expected 12, 15, 18, 21 or 24 words, but got $count.")

    class UnknownWord(val position: Int) :
        SeedTagException(
            "Word #$position isn't one of the seed phrase words.",
            "Not in the BIP39 English wordlist", // technical
        )

    class BadChecksum :
        SeedTagException(
            "These words don't make a valid seed phrase – one or more words are wrong or in the wrong order. If " +
                "every word is right, the words are another kind of seed phrase (an Electrum phrase, for example), " +
                "which SeedTag can't store.",
            "BIP39 checksum mismatch", // technical
        )

    class UnsupportedVersion(version: Int) :
        SeedTagException(
            if (version in SeedBox.VERSION + 1..SeedBox.MAX_FUTURE_VERSION) {
                "This tag was written by a newer version of SeedTag. Update the app, or use the current SeedTag " +
                    "computer tool. If you've never used a newer SeedTag, someone may have changed this tag – don't " +
                    "trust the tag."
            } else {
                "The tag data isn't a SeedTag backup."
            },
            "Format byte %02Xh".format(version), // technical
        )

    class Malformed(detail: String) : SeedTagException("The tag data isn't a valid SeedTag backup.", detail)

    class BadPassword :
        SeedTagException("The password contains a character that can't be encoded. Retype it on the app's keyboard.")

    class WrongPassword : SeedTagException("Wrong password, or the tag data is corrupted.")

    /** [SeedBox.selfTest] failed: this phone's Argon2id or AES doesn't give the known answer. */
    class SelfTestFailed :
        SeedTagException(
            "This phone's encryption doesn't give the known answer to SeedTag's self-test, so a backup made here " +
                "might open nowhere else. Nothing was written to a tag. Don't make backups on this phone – use " +
                "another phone, or SeedTag's computer tool.",
            "SeedBox.selfTest: Argon2id or AES-GCM known-answer test failed", // technical
        )

    /** The platform's AES failed, not the password. [type] is the exception's class, never its message. */
    class CryptoFailure(type: String) :
        SeedTagException(
            "This phone's encryption failed, so SeedTag couldn't encrypt or decrypt here. Nothing was written to a " +
                "tag. If encryption keeps failing, use another phone, or SeedTag's computer tool.",
            type,
        )
}
