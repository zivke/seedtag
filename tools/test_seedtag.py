#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 zivke
"""Tests for seedtag.py against the same vectors the Kotlin core uses.

    python3 tools/test_seedtag.py      (or: make test-py)

Standard library only, plus whatever seedtag.py itself needs. SEEDTAG_SLOW_TESTS=1 also decrypts a
vector with the built-in Argon2id at the real parameters (about a minute).
"""

import ast
import base64
import contextlib
import hashlib
import io
import os
import pathlib
import sys
import tempfile
import unittest
from unittest import mock

HERE = pathlib.Path(__file__).resolve().parent
VECTORS = HERE.parent / "core" / "src" / "test" / "resources"
sys.path.insert(0, str(HERE))

import seedtag  # noqa: E402


def rows(name):
    text = (VECTORS / name).read_text(encoding="utf-8")
    return [line.split("\t") for line in text.splitlines() if line.strip()]


class Bip39(unittest.TestCase):
    def test_trezor_vectors(self):
        vecs = rows("bip39-vectors.tsv")
        self.assertEqual(24, len(vecs))
        for ent, words in vecs:
            self.assertEqual(words, " ".join(seedtag.entropy_to_words(bytes.fromhex(ent))))
            self.assertEqual(bytes.fromhex(ent), seedtag.words_to_entropy(words.split()))

    def test_bad_checksum(self):
        with self.assertRaises(ValueError):
            seedtag.words_to_entropy(["abandon"] * 24)

    def test_unknown_word_and_count(self):
        with self.assertRaises(ValueError) as cm:
            seedtag.words_to_entropy(["abandon"] * 11 + ["bitcoinz"])
        self.assertIn("#12", str(cm.exception))
        self.assertNotIn("bitcoinz", str(cm.exception))  # never echo a seed word
        with self.assertRaises(ValueError):
            seedtag.words_to_entropy(["abandon"] * 13)

    def test_wordlist_matches_app(self):
        app = HERE.parent / "core/src/main/resources/rs/zivke/seedtag/core/bip39-english.txt"
        self.assertEqual(app.read_text(encoding="utf-8").split(), seedtag.WORDLIST)

    def test_wordlist_is_the_official_file(self):
        # bitcoin/bips, bip-0039/english.txt: 2048 lines, each ending in a newline.
        official = "2f5eed53a4727b4bf8880d8f3f199efc90e58503646d9ff8eff3a2ed3b24dbda"
        self.assertEqual(official, hashlib.sha256(("\n".join(seedtag.WORDLIST) + "\n").encode()).hexdigest())


class SeedBoxV1(unittest.TestCase):
    """Same file SeedBoxTest.kt reads: the two implementations must agree byte for byte."""

    def setUp(self):
        self.vecs = [
            (bytes.fromhex(pw).decode("utf-8"), bytes.fromhex(ent), bytes.fromhex(salt), bytes.fromhex(nonce), b64, fp)
            for pw, ent, salt, nonce, b64, fp in rows("seedtag-v1-vectors.tsv")
        ]
        self.assertGreaterEqual(len(self.vecs), 5)

    def test_vectors_cover_long_and_non_bmp_passwords(self):
        self.assertTrue(any(len(pw) == 128 for pw, *_ in self.vecs))
        # Outside the BMP, and one that NFKD changes (fraktur U to U).
        self.assertTrue(any("\U0001d518" in pw and any(ord(c) > 0xFFFF for c in pw) for pw, *_ in self.vecs))

    def test_seal_matches_vectors(self):
        for pw, ent, salt, nonce, b64, _ in self.vecs:
            blob = seedtag.seal(ent, pw, salt, nonce)
            self.assertEqual(b64, base64.b64encode(blob).decode())

    def test_open_and_fingerprint(self):
        for pw, ent, _, _, b64, fp in self.vecs:
            got = seedtag.open_blob(base64.b64decode(b64), pw)
            self.assertEqual(ent, got)
            self.assertEqual(fp, seedtag.fingerprint(got))

    def test_check_codes_match_app(self):
        codes = rows("check-codes.tsv")
        self.assertGreaterEqual(len(codes), 5)
        for text, code in codes:
            self.assertEqual(code, seedtag.check_code(seedtag.blob_from_text(text)))
            variant = "en" + text.replace("+", "-").replace("/", "_").rstrip("=")
            self.assertEqual(code, seedtag.check_code(seedtag.blob_from_text(variant)))
            typo = text[:10] + ("B" if text[10] == "A" else "A") + text[11:]
            self.assertNotEqual(code, seedtag.check_code(seedtag.blob_from_text(typo)))

    def test_wrong_password(self):
        _, _, _, _, b64, _ = self.vecs[0]
        with self.assertRaises(ValueError):
            seedtag.open_blob(base64.b64decode(b64), "nope")

    def test_tampering(self):
        pw, _, _, _, b64, _ = self.vecs[0]
        for pos in (0, 5, 20, 40, 76):
            blob = bytearray(base64.b64decode(b64))
            blob[pos] ^= 1
            with self.assertRaises(ValueError, msg=f"pos {pos}"):
                seedtag.open_blob(bytes(blob), pw)

    def test_newer_format_says_so(self):
        pw, _, _, _, b64, _ = self.vecs[0]
        blob = bytearray(base64.b64decode(b64))
        blob[0] = 0x02
        with self.assertRaisesRegex(ValueError, "newer version of SeedTag"):
            seedtag.open_blob(bytes(blob), pw)
        blob[0] = 0x80
        with self.assertRaisesRegex(ValueError, "not a SeedTag backup"):
            seedtag.open_blob(bytes(blob), pw)

    def test_random_round_trip_fits_tag(self):
        ent = bytes(range(32))
        blob = seedtag.seal(ent, "pw")
        self.assertEqual(77, len(blob))
        self.assertEqual(104, len(base64.b64encode(blob)))
        self.assertEqual(ent, seedtag.open_blob(blob, "pw"))
        # Board B5: derived salt and nonce, so the same backup comes out the same; another password changes the
        # nonce (and the key), not the salt.
        self.assertEqual(blob, seedtag.seal(ent, "pw"))
        other = seedtag.seal(ent, "pw2")
        self.assertEqual(blob[1:17], other[1:17])
        self.assertNotEqual(blob[17:29], other[17:29])

    def test_intermediate_values(self):
        """Board C35: every step of FORMAT.md section 2 for a decoder written from scratch, the same file the app's
        IntermediateVectorsTest reads."""
        import hmac
        import unicodedata

        inter = rows("intermediate-vectors.tsv")
        self.assertEqual(rows("derived-vectors.tsv"), [[r[0], r[2], r[9]] for r in inter])
        for pw_hex, nfkd, ent_hex, words, salt_out, key, nonce_out, ct, blob, text, message, seed_id, secret in inter:
            pw, ent = bytes.fromhex(pw_hex).decode(), bytes.fromhex(ent_hex)
            self.assertEqual(nfkd, unicodedata.normalize("NFKD", pw).encode("utf-8").hex())
            self.assertEqual(words, " ".join(seedtag.entropy_to_words(ent)))
            self.assertEqual(salt_out, seedtag._argon2(ent, b"seedtag-v1-salt").hex())
            k = seedtag.derive_key(pw, bytes.fromhex(salt_out)[:16])
            self.assertEqual(key, k.hex())
            self.assertEqual(nonce_out, hmac.new(k, b"seedtag-v1-nonce", hashlib.sha256).hexdigest())
            self.assertEqual(blob, ("01" + salt_out[:32] + nonce_out[:24] + ct))
            self.assertEqual(blob, seedtag.seal(ent, pw).hex())
            self.assertEqual(text, base64.b64encode(bytes.fromhex(blob)).decode())
            self.assertEqual(message, seedtag.seedtag_message(text).hex())
            self.assertEqual(seed_id, seedtag.fingerprint(ent))
            self.assertEqual(secret, seedtag.tag_secret(k).hex())

    def test_derived_salt_and_nonce_match_app(self):
        derived = rows("derived-vectors.tsv")
        self.assertEqual(5, len(derived))
        for pw_hex, ent_hex, text in derived:
            pw, ent = bytes.fromhex(pw_hex).decode(), bytes.fromhex(ent_hex)
            self.assertEqual(text, base64.b64encode(seedtag.seal(ent, pw)).decode())
            got, key = seedtag._open_with_key(base64.b64decode(text), pw)
            self.assertEqual(ent, got)
            self.assertEqual("derived", seedtag.salt_and_nonce(base64.b64decode(text), ent, key))
        # An older tag: random salt and nonce.
        pw, ent, _, _, b64, _ = self.vecs[0]
        blob = base64.b64decode(b64)
        self.assertEqual("random", seedtag.salt_and_nonce(blob, ent, seedtag._open_with_key(blob, pw)[1]))
        # The derived nonce with another salt: what no honest writer makes.
        pw, ent = bytes.fromhex(derived[1][0]).decode(), bytes.fromhex(derived[1][1])
        salt = bytes([0x5A]) * 16
        odd = seedtag.seal(ent, pw, salt, seedtag.derived_nonce(seedtag.derive_key(pw, salt)))
        self.assertEqual("mismatch", seedtag.salt_and_nonce(odd, ent, seedtag._open_with_key(odd, pw)[1]))

    def test_self_test_catches_a_wrong_backend(self):
        # Board C33: a backend that computes something else is caught, in decrypt after a wrong password.
        if fast_argon2():  # the real answer: a minute with the built-in Argon2id
            self.assertTrue(seedtag.self_test())
        with mock.patch.object(seedtag, "derive_key", side_effect=lambda pw, salt: bytes(32)):
            self.assertFalse(seedtag.self_test())
            err = io.StringIO()
            with mock.patch.object(seedtag.getpass, "getpass", return_value="hunter2"), contextlib.redirect_stderr(
                err
            ), contextlib.redirect_stdout(io.StringIO()):
                self.assertEqual(1, seedtag.main(["decrypt", seedtag._KAT_TEXT]))
            self.assertIn("doesn't give the known answer either", err.getvalue())

    def test_wrong_password_help(self):
        # Board C38: words not on the list are named by position, and the check code decides text or password.
        self.assertEqual([3], seedtag.non_word_positions("abandon ability xbility able"))
        self.assertEqual([], seedtag.non_word_positions("Abandon ability able"))
        self.assertIsNone(seedtag.non_word_positions("hunter2"))
        self.assertIsNone(seedtag.non_word_positions("a b c d"))  # mostly not words: not a word password
        if not fast_argon2():
            self.skipTest("no Argon2id package installed: a wrong password takes the built-in Argon2id minutes")
        err = io.StringIO()
        with mock.patch.object(
            seedtag.getpass, "getpass", return_value="abandon ability xbility able"
        ), contextlib.redirect_stderr(err), contextlib.redirect_stdout(io.StringIO()):
            self.assertEqual(1, seedtag.main(["decrypt", seedtag._KAT_TEXT]))
        self.assertIn("Word 3 of the password isn't on the word list", err.getvalue())
        self.assertIn("the text is right and it's the password", err.getvalue())
        self.assertNotIn("corrupted blob", err.getvalue())

    def test_newer_format_is_said_before_the_password(self):
        # Board RT-9: nobody types the password for a tag this version can't open.
        blob = bytes([2]) + bytes(16 + 12 + 16 + 16)
        err = io.StringIO()
        with mock.patch.object(seedtag.getpass, "getpass") as asked, contextlib.redirect_stderr(
            err
        ), contextlib.redirect_stdout(io.StringIO()):
            self.assertEqual(1, seedtag.main(["verify", base64.b64encode(blob).decode()]))
        asked.assert_not_called()
        self.assertIn("newer version of SeedTag", err.getvalue())

    def test_salt_and_nonce_come_together(self):
        # Board C36: a fixed salt alone would give every seed sealed with that password the same key and nonce.
        with self.assertRaises(ValueError):
            seedtag.seal(bytes(16), "pw", salt=bytes(16))
        with self.assertRaises(ValueError):
            seedtag.seal(bytes(16), "pw", nonce=bytes(12))

    def test_verify_reports_salt_and_nonce(self):
        def verify(text, pw, *flags):
            err, out = io.StringIO(), io.StringIO()
            with mock.patch.object(seedtag.getpass, "getpass", return_value=pw), contextlib.redirect_stderr(
                err
            ), contextlib.redirect_stdout(out):
                code = seedtag.main(["verify", text, *flags])
            return code, err.getvalue(), out.getvalue()

        pw_hex, ent_hex, text = rows("derived-vectors.tsv")[1]
        pw = bytes.fromhex(pw_hex).decode()
        code, err, out = verify(text, pw)
        self.assertEqual(0, code)
        self.assertTrue(out.startswith("OK (derived)"), out)
        self.assertIn("salt and nonce: worked out from the seed and password", err)
        # Board C9: random salt and nonce, what a malicious writer would use, aren't OK without --old-tag.
        code, err, out = verify(self.vecs[0][4], self.vecs[0][0])
        self.assertEqual(3, code)
        self.assertTrue(out.startswith("NOT VERIFIED: salt and nonce are random"), out)
        self.assertIn("salt and nonce: random", err)
        self.assertIn("--old-tag", err)
        code, err, out = verify(self.vecs[0][4], self.vecs[0][0], "--old-tag")
        self.assertEqual(0, code)
        self.assertTrue(out.startswith("OPENS (old tag: salt and nonce can't be checked)"), out)
        with contextlib.redirect_stderr(io.StringIO()):
            self.assertEqual(2, seedtag.main(["decrypt", "--old-tag"]))
        salt = bytes([0x5A]) * 16
        odd = seedtag.seal(bytes.fromhex(ent_hex), pw, salt, seedtag.derived_nonce(seedtag.derive_key(pw, salt)))
        code, err, _ = verify(base64.b64encode(odd).decode(), pw)
        self.assertEqual(1, code)
        self.assertIn("its salt isn't the one worked out from the seed", err)


# Backends that must be installed (comma-separated), e.g. in CI: a skip is then a failure.
REQUIRED_BACKENDS = set(filter(None, os.environ.get("SEEDTAG_REQUIRE_BACKENDS", "").split(",")))


class Argon2Backends(unittest.TestCase):
    """Each Argon2id backend that's installed must reproduce the vectors on its own."""

    def test_each_backend_matches_vectors(self):
        vecs = rows("seedtag-v1-vectors.tsv")
        for name, kdf in seedtag.KDF_BACKENDS:
            if name == "built-in":
                continue  # a minute per vector: BuiltinCrypto checks it
            with self.subTest(backend=name):
                with mock.patch.object(seedtag, "KDF_BACKENDS", ((name, kdf),)):
                    try:
                        seedtag.derive_key("x", bytes(16))
                    except seedtag.NoArgon2 as e:
                        if name in REQUIRED_BACKENDS:
                            self.fail(f"{name} is required (SEEDTAG_REQUIRE_BACKENDS) but not available: {e}")
                        self.skipTest(f"{name} not available: {e}")
                    for pw, ent, salt, nonce, b64, _ in vecs:
                        pw = bytes.fromhex(pw).decode("utf-8")
                        blob = seedtag.seal(bytes.fromhex(ent), pw, bytes.fromhex(salt), bytes.fromhex(nonce))
                        self.assertEqual(b64, base64.b64encode(blob).decode())
                    self.assertEqual(name, seedtag.kdf_used)

    def test_unavailable_backend_falls_through(self):
        def unsupported(pw, salt):
            raise seedtag._Unavailable("this cryptography build has no Argon2id")

        real = [b for b in seedtag.KDF_BACKENDS if b[0] != "built-in" and self._works(b)]
        if not real:
            self.skipTest("no Argon2id backend installed")
        with mock.patch.object(seedtag, "KDF_BACKENDS", (("cryptography", unsupported), real[0])):
            seedtag.derive_key("x", bytes(16))
            self.assertEqual(real[0][0], seedtag.kdf_used)

    def test_none_available_is_a_clear_error(self):
        def missing(pw, salt):
            raise seedtag._Unavailable("not installed")

        with mock.patch.object(seedtag, "KDF_BACKENDS", (("a", missing), ("b", missing))):
            with self.assertRaises(seedtag.NoArgon2) as cm:
                seedtag.derive_key("x", bytes(16))
        self.assertIsInstance(cm.exception, ValueError)  # main() prints it as FAIL, no traceback
        self.assertIn("pip install", str(cm.exception))

    def test_no_aes_gcm_is_a_clear_error(self):
        with without("cryptography"), mock.patch.object(
            seedtag, "derive_key", side_effect=AssertionError("Argon2 ran first")
        ):
            with self.assertRaises(seedtag.NoAesGcm) as cm:
                seedtag.seal(bytes(16), "x")
        self.assertIsInstance(cm.exception, ValueError)  # main() prints it as FAIL, no traceback
        self.assertIn("pip install cryptography", str(cm.exception))

    @staticmethod
    def _works(backend):
        try:
            backend[1](b"x", bytes(16))
            return True
        except seedtag._Unavailable:
            return False


def fast_argon2() -> bool:
    """Whether an Argon2id package is installed. Without one, every derive_key() takes the built-in code about a
    minute, so tests that need many runs skip before the first (board C37), not after it."""
    fast = tuple(b for b in seedtag.KDF_BACKENDS if b[0] != "built-in")
    try:
        with mock.patch.object(seedtag, "KDF_BACKENDS", fast):
            seedtag.derive_key("x", bytes(16))
    except seedtag.NoArgon2:
        return False
    return True


def without(*packages):
    """Imports of these packages fail, as if they weren't installed."""
    real_import = __import__

    def fake(name, *args, **kwargs):
        if name.split(".")[0] in packages:
            raise ImportError(name)
        return real_import(name, *args, **kwargs)

    return mock.patch("builtins.__import__", fake)


class BuiltinCrypto(unittest.TestCase):
    """The plain-Python Argon2id and AES-GCM decryption, for when neither package can be installed."""

    # t, m (KiB), password, salt, tag: made with both cryptography 50 and argon2-cffi (lanes 1).
    ARGON2ID = [
        (1, 8, "", "0000000000000000", "9f147c5923c505e876f831c165fbd5a261670c60f85bea5d8fed76941c60a24e"),
        (
            3,
            64,
            "70617373776f7264",
            "736f6d6573616c743132333435363738",
            "bfbd88e639fa991331f6e10953221dbd873896e754050e45d3871dfbb08b75f3",
        ),
        (
            2,
            260,
            "70c3a4737377c3b67264",
            "000102030405060708090a0b0c0d0e0f",
            "e3904cc043f838338ca0150ffeb8ee8419739ca6dee3902c0a1966e33a997b62",
        ),
        (
            3,
            1024,
            "78" * 70,
            "ff" * 16,
            "c989fb9d9661ab2ec2009c4a7e081ab4084e0aba6c7360d8ab9312b64d1cab1470b9b97bf963833f67e0c8216c796f39"
            "2ea3a8168b3e6d11ff27248fb730ba33b90aab48f26b2530ed57d810b6f61f7f203e49b53acbdc03b84524aa10a9945a"
            "78684ac8",
        ),
        (
            4,
            37,
            "61",
            "00" * 16,
            "fa7ab79d8f8b6307ef430fb343d2b3dd47d8d793efd34448929e94deb78a67ce1b125c3975ecca449999dcc22c223a2d"
            "9d1b431f3087ef7ca039786bc006c428",
        ),
    ]

    def test_argon2id_known_answers(self):
        for t, m, pw, salt, tag in self.ARGON2ID:
            got = seedtag.argon2id_builtin(bytes.fromhex(pw), bytes.fromhex(salt), t, m, len(tag) // 2)
            self.assertEqual(tag, got.hex(), msg=f"t={t} m={m}")

    def test_aes_gcm_nist(self):
        # The GCM specification's test case 16 (AES-256, 96-bit IV, with AAD).
        key = bytes.fromhex("feffe9928665731c6d6a8f9467308308feffe9928665731c6d6a8f9467308308")
        iv = bytes.fromhex("cafebabefacedbaddecaf888")
        aad = bytes.fromhex("feedfacedeadbeeffeedfacedeadbeefabaddad2")
        pt = bytes.fromhex(
            "d9313225f88406e5a55909c5aff5269a86a7a9531534f7da2e4c303d8a318a72"
            "1c3c0c95956809532fcf0e2449a6b525b16aedf5aa0de657ba637b39"
        )
        ct = bytes.fromhex(
            "522dc1f099567d07f47f37a32a84427d643a8cdcbfe5c0c97598a2bd2555d1aa"
            "8cb08e48590dbb3da7b08b1056828838c5f61e6393ba7a0abcc9f662"
            "76fc6ece0f4e1768cddf8853bb2d551b"
        )
        gcm = seedtag.AesGcmBuiltin(key)
        self.assertEqual(pt, gcm.decrypt(iv, ct, aad))
        for pos in (0, 59, 60, 75):
            bad = bytearray(ct)
            bad[pos] ^= 0x80
            with self.assertRaises(seedtag.InvalidTagBuiltin):
                gcm.decrypt(iv, bytes(bad), aad)
        with self.assertRaises(seedtag.InvalidTagBuiltin):
            gcm.decrypt(iv, ct, aad[:-1])

    def test_open_without_cryptography(self):
        """Every vector decrypts with the built-in AES-GCM (the key from a fast Argon2id, if any)."""
        if not fast_argon2():
            self.skipTest("no Argon2id package installed")
        try:
            keys = {
                (pw, salt): seedtag.derive_key(bytes.fromhex(pw).decode("utf-8"), bytes.fromhex(salt))
                for pw, _, salt, _, _, _ in rows("seedtag-v1-vectors.tsv")
            }
        except seedtag.NoArgon2:
            self.skipTest("no Argon2id package installed")
        if seedtag.kdf_used == "built-in":
            self.skipTest("no Argon2id package installed")
        with without("cryptography"), mock.patch.object(
            seedtag, "derive_key", lambda pw, salt: keys[(pw.encode().hex(), salt.hex())]
        ):
            for pw, ent, _, _, b64, _ in rows("seedtag-v1-vectors.tsv"):
                pw = bytes.fromhex(pw).decode("utf-8")
                self.assertEqual(bytes.fromhex(ent), seedtag.open_blob(base64.b64decode(b64), pw))
            pw, _, _, _, b64, _ = rows("seedtag-v1-vectors.tsv")[0]
            blob = bytearray(base64.b64decode(b64))
            blob[-1] ^= 1
            with self.assertRaises(seedtag.WrongPassword):
                seedtag.open_blob(bytes(blob), bytes.fromhex(pw).decode("utf-8"))

    @unittest.skipUnless(os.environ.get("SEEDTAG_SLOW_TESTS") == "1", "set SEEDTAG_SLOW_TESTS=1 (about a minute)")
    def test_open_without_any_package(self):
        pw, ent, _, _, b64, _ = rows("seedtag-v1-vectors.tsv")[0]
        with without("cryptography", "argon2"):
            got = seedtag.open_blob(base64.b64decode(b64), bytes.fromhex(pw).decode("utf-8"))
        self.assertEqual(bytes.fromhex(ent), got)
        self.assertEqual("built-in", seedtag.kdf_used)


class PasswordVariants(unittest.TestCase):
    """Same file PasswordVariantsTest.kt reads: both tools must retry the same passwords."""

    def test_variants_match_vectors(self):
        vecs = rows("password-variants.tsv")
        self.assertEqual(14, len(vecs))
        for cols in vecs:
            pw = bytes.fromhex(cols[0]).decode("utf-8")
            expected = [(cols[i], bytes.fromhex(cols[i + 1]).decode("utf-8")) for i in range(1, len(cols), 2)]
            self.assertEqual(expected, seedtag.password_variants(pw), msg=repr(pw))

    def test_forgiving_open(self):
        pw, ent, _, _, b64, _ = rows("seedtag-v1-vectors.tsv")[0]
        self.assertEqual("correct horse battery staple", bytes.fromhex(pw).decode())
        blob = base64.b64decode(b64)
        self.assertEqual((bytes.fromhex(ent), None), seedtag.open_forgiving(blob, "correct horse battery staple"))
        self.assertEqual("Spaces", seedtag.open_forgiving(blob, " correct  horse battery staple ")[1])
        self.assertEqual("Case", seedtag.open_forgiving(blob, "Correct Horse Battery Staple")[1])
        self.assertEqual("SpacesAndCase", seedtag.open_forgiving(blob, "  Correct horse\tbattery  staple")[1])
        for wrong in ("correct horse battery", "Correct  horse battery stapler"):
            with self.assertRaises(seedtag.WrongPassword):
                seedtag.open_forgiving(blob, wrong)

    def test_stray_spaces(self):
        for ok in ("", "x", "correct horse battery staple", "a b"):
            self.assertFalse(seedtag.has_stray_spaces(ok), repr(ok))
        for bad in (" x", "x ", "a  b", "a\tb", " ", "a\u00a0b"):
            self.assertTrue(seedtag.has_stray_spaces(bad), repr(bad))
        # exactly the passwords password_variants() would offer a spaces fix for
        for pw in ("a b", " a", "a  b", "a\tb", "Ab"):
            spaces = any(fix in ("Spaces", "SpacesAndCase") for fix, _ in seedtag.password_variants(pw))
            self.assertEqual(spaces, seedtag.has_stray_spaces(pw), repr(pw))

    def test_bad_blob_is_not_retried(self):
        with self.assertRaises(ValueError) as cm:
            seedtag.open_forgiving(b"\x02" + bytes(76), " Pw ")
        self.assertNotIsInstance(cm.exception, seedtag.WrongPassword)


class Robustness(unittest.TestCase):
    """A broken or changed package must not stop a recovery the built-in code can do."""

    def setUp(self):
        for patcher in (
            mock.patch.object(seedtag, "_broken", set()),
            mock.patch.object(seedtag, "builtin_only", False),
        ):
            patcher.start()
            self.addCleanup(patcher.stop)

    def test_python_38_syntax_without_future_import(self):
        tree = ast.parse((HERE / "seedtag.py").read_text(encoding="utf-8"), feature_version=(3, 8))
        future = [n for n in ast.walk(tree) if isinstance(n, ast.ImportFrom) and n.module == "__future__"]
        self.assertEqual([], future)

    def test_failing_backend_falls_through(self):
        def broken(pw, salt):
            raise TypeError("unexpected keyword argument 'lanes'")

        stderr = io.StringIO()
        with mock.patch.object(
            seedtag, "KDF_BACKENDS", (("cryptography", broken), ("built-in", lambda pw, s: b"k"))
        ), contextlib.redirect_stderr(stderr):
            self.assertEqual(b"k", seedtag.derive_key("x", bytes(16)))
            self.assertEqual("built-in", seedtag.kdf_used)
            self.assertIn("cryptography's Argon2id failed (TypeError)", stderr.getvalue())
            self.assertNotIn("lanes", stderr.getvalue())  # the type only, never the message
            seedtag.derive_key("x", bytes(16))
        self.assertEqual(1, stderr.getvalue().count("failed"))  # not tried again

    def test_builtin_only_skips_packages(self):
        def package(pw, salt):
            raise AssertionError("a package was used")

        with mock.patch.object(
            seedtag, "KDF_BACKENDS", (("cryptography", package), ("built-in", lambda pw, s: b"k"))
        ), mock.patch.object(seedtag, "builtin_only", True):
            self.assertEqual(b"k", seedtag.derive_key("x", bytes(16)))
            self.assertIs(seedtag.AesGcmBuiltin, seedtag._aesgcm(decrypt_only=True)[0])

    def test_failing_aes_gcm_falls_back_to_builtin(self):
        class Broken:
            def __init__(self, key):
                pass

            def decrypt(self, nonce, data, aad):
                raise AttributeError("renamed")

        pw, ent, salt, _, b64, _ = rows("seedtag-v1-vectors.tsv")[0]
        pw = bytes.fromhex(pw).decode("utf-8")
        if not fast_argon2():
            self.skipTest("no Argon2id package installed")
        try:
            key = seedtag.derive_key(pw, bytes.fromhex(salt))
        except seedtag.NoArgon2:
            self.skipTest("no Argon2id package installed")
        if seedtag.kdf_used == "built-in":
            self.skipTest("no Argon2id package installed")

        class NeverRaised(Exception):
            pass

        with mock.patch.object(seedtag, "_aesgcm", lambda decrypt_only=False: (Broken, NeverRaised)), mock.patch.object(
            seedtag, "derive_key", lambda p, s: key
        ), contextlib.redirect_stderr(io.StringIO()) as stderr:
            self.assertEqual(bytes.fromhex(ent), seedtag.open_blob(base64.b64decode(b64), pw))
            with self.assertRaises(seedtag.WrongPassword):
                seedtag.open_blob(base64.b64decode(b64)[:-1] + b"\0", pw)
        self.assertIn("cryptography's AES-GCM failed (AttributeError)", stderr.getvalue())

    def test_unexpected_error_suggests_standard_library_only(self):
        stderr = io.StringIO()
        with mock.patch.object(seedtag, "open_forgiving", side_effect=TypeError("secret")), mock.patch.object(
            seedtag, "check_format"
        ), mock.patch.object(seedtag.getpass, "getpass", return_value="pw"), contextlib.redirect_stderr(stderr):
            self.assertEqual(1, seedtag.main(["decrypt", "AAAA"]))
        self.assertIn("FAIL: unexpected error (TypeError)", stderr.getvalue())
        self.assertIn("python3 -I -S seedtag.py decrypt --builtin", stderr.getvalue())
        self.assertNotIn("secret", stderr.getvalue())

    def test_decrypt_says_to_close_the_terminal(self):
        stdout, stderr = io.StringIO(), io.StringIO()
        with mock.patch.object(seedtag, "open_forgiving", return_value=(bytes(16), None)), mock.patch.object(
            seedtag, "check_format"
        ), mock.patch.object(seedtag.getpass, "getpass", return_value="pw"), contextlib.redirect_stdout(
            stdout
        ), contextlib.redirect_stderr(stderr):
            self.assertEqual(0, seedtag.main(["decrypt", "AAAA"]))
        self.assertEqual("abandon " * 11 + "about\n", stdout.getvalue())  # the words alone, on stdout
        self.assertIn("close this terminal window", stderr.getvalue())

    def test_builtin_flag_is_for_decrypt_and_verify(self):
        with contextlib.redirect_stderr(io.StringIO()):
            self.assertEqual(2, seedtag.main(["encrypt", "--builtin"]))


class AppKeyboard(unittest.TestCase):
    """encrypt warns about a password the app can't type (board I4): such a backup opens only on a computer."""

    MNEMONIC = "abandon " * 11 + "about"  # Trezor's first vector

    def test_keyboard_matches_the_app(self):
        table = rows("keyboard-chars.tsv")
        for hex_, c in table:
            self.assertEqual(int(hex_, 16), ord(c))
        self.assertEqual({c for _, c in table}, set(seedtag.APP_KEYBOARD))
        self.assertEqual(len(table), len(seedtag.APP_KEYBOARD))

    def test_what_the_app_cant_type(self):
        self.assertEqual((0, 28), seedtag.app_cant_type("correct horse battery staple"))
        self.assertEqual((0, 10), seedtag.app_cant_type("Pässwörd €5"[:10]))
        self.assertEqual((0, 1), seedtag.app_cant_type("e\u0301"))  # e + combining acute: the é key
        self.assertEqual((0, 2), seedtag.app_cant_type("\ufb01"))  # the "fi" ligature: f, then i
        self.assertEqual((0, 1), seedtag.app_cant_type("ß"))
        self.assertEqual((6, 6), seedtag.app_cant_type("пароль"))
        self.assertEqual((1, 3), seedtag.app_cant_type("a\tb"))
        self.assertEqual((1, 1), seedtag.app_cant_type("ő"))  # Hungarian: not on the accent layer
        self.assertEqual((2, 3), seedtag.app_cant_type("q\u0301😀"))  # no q with an acute; no emoji
        self.assertEqual((0, 129), seedtag.app_cant_type("x" * 129))

    def _encrypt(self, password, answer):
        stdout, stderr = io.StringIO(), io.StringIO()
        with mock.patch.object(seedtag.getpass, "getpass", side_effect=[self.MNEMONIC, password, password]), mock.patch(
            "builtins.input", side_effect=answer
        ) as asked, mock.patch.object(seedtag, "seal", return_value=b"\x01blob"), mock.patch.object(
            seedtag, "open_blob", return_value=bytes(16)
        ), mock.patch.object(seedtag, "self_test", return_value=True), contextlib.redirect_stdout(
            stdout
        ), contextlib.redirect_stderr(stderr):
            code = seedtag.main(["encrypt"])
        return code, stdout.getvalue(), stderr.getvalue(), asked.call_count

    def test_encrypt_asks_before_a_password_the_app_cant_type(self):
        code, out, err, asked = self._encrypt("пароль horse", ["no"])
        self.assertEqual((1, "", 1), (code, out, asked))
        self.assertIn("6 of its characters aren't on the app's keyboard", err)
        self.assertIn("opens only with seedtag.py", err)
        self.assertIn("Nothing was encrypted.", err)
        self.assertNotIn("пароль", err)  # never the password, not even part of it
        code, out, err, asked = self._encrypt("пароль horse", ["yes"])
        self.assertEqual((0, 1), (code, asked))
        self.assertIn(base64.b64encode(b"\x01blob").decode(), out)
        code, out, err, asked = self._encrypt("x" * 129, EOFError())
        self.assertEqual((1, "", 1), (code, out, asked))
        self.assertIn("129 characters long, and the app takes 128 at most", err)

    def test_encrypt_refuses_a_backend_without_the_known_answer(self):
        # Board C33.
        stderr = io.StringIO()
        with mock.patch.object(seedtag.getpass, "getpass", side_effect=[self.MNEMONIC, "pw", "pw"]), mock.patch.object(
            seedtag, "self_test", return_value=False
        ), mock.patch.object(seedtag, "seal") as sealed, contextlib.redirect_stdout(
            io.StringIO()
        ), contextlib.redirect_stderr(stderr):
            self.assertEqual(1, seedtag.main(["encrypt"]))
        sealed.assert_not_called()
        self.assertIn("doesn't give the known answer", stderr.getvalue())
        self.assertIn("Nothing was encrypted.", stderr.getvalue())

    def test_encrypt_doesnt_ask_for_a_typeable_password(self):
        code, out, err, asked = self._encrypt("Pässwörd mit Ümlaut ß €", [])
        self.assertEqual((0, 0), (code, asked))
        self.assertNotIn("warning", err)


class BlobText(unittest.TestCase):
    """Same file BlobTextTest.kt reads: the tool and the app accept the same tag text."""

    def test_matches_vectors(self):
        vecs = rows("blob-text.tsv")
        self.assertGreaterEqual(len(vecs), 20)
        for what, inp, expected, exact in vecs:
            text = bytes.fromhex(inp).decode("utf-8")
            with self.subTest(what):
                self.assertEqual(exact == "yes", seedtag.text_is_exact(text))
                if expected == "error":
                    with self.assertRaises(ValueError):
                        seedtag.blob_from_text(text)
                else:
                    self.assertEqual(expected, seedtag.blob_from_text(text).hex())

    def test_messages_say_what_to_check(self):
        v12 = rows("seedtag-v1-vectors.tsv")[1][4]
        with self.assertRaisesRegex(ValueError, "missing or one too many.*84, 88, 92, 100 or 104"):
            seedtag.blob_from_text(v12[:30] + v12[31:])
        with self.assertRaisesRegex(ValueError, "contains '\\*'"):
            seedtag.blob_from_text("*" + v12)
        with self.assertRaisesRegex(ValueError, "missing or one too many"):
            seedtag.open_blob(seedtag.blob_from_text(v12[:-6]), "x")  # a whole group short
        with self.assertRaisesRegex(ValueError, "starts with A"):
            seedtag.open_blob(seedtag.blob_from_text("B" + v12[1:]), "x")

    def test_read_from_a_file(self):
        v24 = rows("seedtag-v1-vectors.tsv")[0][4]
        with tempfile.TemporaryDirectory() as d:
            path = pathlib.Path(d) / "tag.txt"
            path.write_text("en" + v24[:50] + "\n" + v24[50:] + "\n", encoding="utf-8")
            self.assertEqual(base64.b64decode(v24), seedtag._read_blob([str(path)]))

    def test_changes_are_named(self):
        v24 = rows("seedtag-v1-vectors.tsv")[0][4]
        self.assertEqual([], seedtag.text_changes(v24))
        self.assertEqual(
            ["spaces or line breaks", "the letters en in front"],
            seedtag.text_changes("en " + v24[:40] + "\n" + v24[40:]),
        )
        self.assertEqual(["- or _ in place of + or /"], seedtag.text_changes(v24.replace("+", "-")))
        self.assertEqual(["too few or too many = at the end"], seedtag.text_changes(v24.rstrip("=")))
        self.assertEqual(
            ["a last character SeedTag wouldn't write (it decodes to the same bytes)"],
            seedtag.text_changes(v24[:-2] + "1="),
        )

    def run_verify(self, text):
        pw, _, _, _, _, _ = rows("seedtag-v1-vectors.tsv")[0]
        stderr = io.StringIO()
        with mock.patch.object(seedtag.getpass, "getpass", return_value=pw), mock.patch.object(
            seedtag, "_open_forgiving_key", return_value=(bytes(32), None, bytes(32))
        ), contextlib.redirect_stderr(stderr), contextlib.redirect_stdout(io.StringIO()):
            self.assertEqual(0, seedtag.main(["verify", text, "--old-tag"]))
        return stderr.getvalue()

    def test_verify_says_whether_the_text_is_exact(self):
        v24 = rows("seedtag-v1-vectors.tsv")[0][4]
        self.assertIn("exactly what SeedTag writes.", self.run_verify(v24))
        out = self.run_verify(v24.rstrip("="))
        self.assertIn("isn't exactly what SeedTag writes: it has too few or too many = at the end", out)
        self.assertIn("may have hidden data", out)

    def test_a_files_last_line_break_is_not_a_change(self):
        v24 = rows("seedtag-v1-vectors.tsv")[0][4]
        with tempfile.TemporaryDirectory() as d:
            path = pathlib.Path(d) / "tag.txt"
            for ending in ("", "\n", "\r\n"):
                path.write_bytes((v24 + ending).encode())
                self.assertIn("exactly what SeedTag writes.", self.run_verify(str(path)))
            path.write_bytes((v24 + "\n\n").encode())
            self.assertIn("it has spaces or line breaks", self.run_verify(str(path)))

    def test_wrong_password_mentions_the_text(self):
        pw, _, _, _, b64, _ = rows("seedtag-v1-vectors.tsv")[0]
        stderr = io.StringIO()
        with mock.patch.object(
            seedtag, "_open_forgiving_key", side_effect=seedtag.WrongPassword("wrong password")
        ), mock.patch.object(seedtag.getpass, "getpass", return_value="pw"), contextlib.redirect_stderr(stderr):
            self.assertEqual(1, seedtag.main(["verify", b64]))
        # Board C38: the check code just printed tells a typo in the text from a wrong password.
        self.assertIn("the text is right and it's the password; if it doesn't, the text has a typo", stderr.getvalue())


def ntag213_pages(
    message: bytes,
    rest: bytes = b"",
    cfg0="04 00 00 FF",
    cfg1="00 05 00 00",
    lock="00 00",
    uid="04 11 22 33 44 55 66",
    dyn="00 00 00",
    cc3=0x00,
) -> "list[bytes]":
    """The 45 pages of an NTAG213 (made-up serial number) holding [message], then [rest]."""
    uid = bytes.fromhex(uid)
    pages = [
        uid[:3] + bytes([0x88 ^ uid[0] ^ uid[1] ^ uid[2]]),
        uid[3:7],
        bytes([uid[3] ^ uid[4] ^ uid[5] ^ uid[6], 0x48]) + bytes.fromhex(lock),
        bytes.fromhex("E1 10 12") + bytes([cc3]),
    ]
    data = bytes.fromhex("01 03 A0 0C 34") + bytes([0x03, len(message)]) + message + b"\xfe" + rest
    data += bytes(144 - len(data))
    pages += [data[i : i + 4] for i in range(0, 144, 4)]
    pages += [bytes.fromhex(dyn) + b"\xbd", bytes.fromhex(cfg0), bytes.fromhex(cfg1), bytes(4), bytes(4)]
    return pages


class ApkCert(unittest.TestCase):
    """seedtag.py apk-cert (boards C32, F1, F27), with the standard library alone: OK only for the one layout SeedTag's
    releases have, with signatures that hold. Every other layout here is one Android reads differently, or may."""

    V2, V3, V31, V32, PADDING = 0x7109871A, 0xF05368C0, 0x1B93AD61, 0x70E1C89F, 0x42726577

    # A test-only RSA-2048 key, no secret at all: both primes are published (RFC 2409's 1024-bit group, and the largest
    # prime below 2^1024), so nobody can take it for a real one.
    P = int(
        "FFFFFFFFFFFFFFFFC90FDAA22168C234C4C6628B80DC1CD129024E088A67CC74020BBEA63B139B22514A08798E3404DDEF9519B3CD3A431B"
        "302B0A6DF25F14374FE1356D6D51C245E485B576625E7EC6F44C42E9A637ED6B0BFF5CB6F406B7EDEE386BFB5A899FA5AE9F24117C4B1FE6"
        "49286651ECE65381FFFFFFFFFFFFFFFF",
        16,
    )
    Q = 2**1024 - 105
    N = P * Q

    @classmethod
    def setUpClass(cls):
        # pow(e, -1, m) needs Python 3.8, as seedtag.py does.
        cls.D = pow(65537, -1, (cls.P - 1) * (cls.Q - 1))
        cls.CERT = (
            b"a certificate with the key "
            + bytes.fromhex("30820122300d06092a864886f70d01010105000382010f003082010a02820101")
            + cls.N.to_bytes(257, "big")
            + bytes.fromhex("0203010001")
            + b" and more"
        )
        cls.OTHER = cls.CERT.replace(b"and more", b"and else")  # another certificate for the same key
        cls.GOOD = hashlib.sha256(cls.CERT).hexdigest()

    @staticmethod
    def le(n, size=4):
        return n.to_bytes(size, "little")

    @classmethod
    def lp(cls, b):
        return cls.le(len(b)) + b

    @staticmethod
    def zip_parts(content=b"manifest", comment=b""):
        """A small ZIP as (entries, directory, end record); [comment] is the directory entry's own."""
        import zipfile

        buf = io.BytesIO()
        with zipfile.ZipFile(buf, "w") as z:
            info = zipfile.ZipInfo("AndroidManifest.xml")
            info.comment = comment
            z.writestr(info, content)
        data = buf.getvalue()
        cd = int.from_bytes(data[-6:-2], "little")
        return data[:cd], data[cd:-22], data[-22:]

    @classmethod
    def content_digest(cls, parts):
        entries, directory, end = parts  # each under 1 MiB here, so each is one chunk
        end = end[:16] + cls.le(len(entries)) + end[20:]
        chunks = b"".join(hashlib.sha256(b"\xa5" + cls.le(len(p)) + p).digest() for p in (entries, directory, end))
        return hashlib.sha256(b"\x5a" + cls.le(3) + chunks).digest()

    @classmethod
    def signer(cls, scheme, cert, digest):
        """One signer as the scheme lays it out, really signed with the test key."""
        algorithm = bytes.fromhex("03010000")
        android = b"" if scheme == cls.V2 else cls.le(28) + cls.le(0x7FFFFFFF)
        signed = cls.lp(cls.lp(algorithm + cls.lp(digest))) + cls.lp(cls.lp(cert)) + android + cls.lp(b"")
        info = bytes.fromhex("3031300d060960864801650304020105000420") + hashlib.sha256(signed).digest()
        em = b"\x00\x01" + b"\xff" * (253 - len(info)) + b"\x00" + info
        signature = pow(int.from_bytes(em, "big"), cls.D, cls.N).to_bytes(256, "big")
        return cls.lp(signed) + android + cls.lp(cls.lp(algorithm + cls.lp(signature))) + cls.lp(b"public key")

    def block(self, scheme, certs=None, parts=None):
        digest = self.content_digest(parts or self.zip_parts())
        return scheme, self.lp(b"".join(self.lp(self.signer(scheme, c, digest)) for c in (certs or [self.CERT])))

    def genuine(self, parts=None):
        return [self.block(self.V2, parts=parts), self.block(self.V3, parts=parts)]

    def apk(self, blocks, parts=None, gap=b"", directory_size=None):
        """An APK with a signing block of [blocks] (ID, value), and [gap] between its directory and its end record."""
        entries, directory, end = parts or self.zip_parts()
        pairs = b"".join(self.le(len(v) + 4, 8) + self.le(i) + v for i, v in blocks)
        size = self.le(len(pairs) + 24, 8)
        signed = entries + size + pairs + size + b"APK Sig Block 42"
        size = len(directory) if directory_size is None else directory_size
        return signed + directory + gap + end[:12] + self.le(size) + self.le(len(signed)) + end[20:]

    def run_cert(self, data):
        with tempfile.TemporaryDirectory() as d, mock.patch.object(seedtag, "RELEASE_CERT_SHA256", self.GOOD):
            path = os.path.join(d, "seedtag.apk")
            with open(path, "wb") as fh:
                fh.write(data)
            out, err = io.StringIO(), io.StringIO()
            with contextlib.redirect_stdout(out), contextlib.redirect_stderr(err):
                code = seedtag.main(["apk-cert", path])
            return code, out.getvalue() + err.getvalue()

    def refused(self, data, why):
        code, out = self.run_cert(data)
        self.assertEqual(1, code, out)
        self.assertIn(why, out)
        self.assertIn("Don't install it", out)
        self.assertNotIn("OK", out)

    def test_release_cert_matches_the_file_sign_release_uses(self):
        with open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "release-cert.sha256")) as fh:
            self.assertEqual(fh.read().strip(), seedtag.RELEASE_CERT_SHA256)

    def test_genuine(self):
        for blocks in (self.genuine(), self.genuine() + [(self.PADDING, bytes(100))]):
            code, out = self.run_cert(self.apk(blocks))
            self.assertEqual(0, code, out)
            self.assertIn("OK: this is a SeedTag release", out)
            self.assertIn(f"certificate SHA-256: {self.GOOD}  (v2, v3)", out)

    def test_content_over_one_chunk(self):
        """The chunked digest against an independent one, with entries of more than 1 MiB."""
        parts = self.zip_parts(bytes(range(256)) * 5000)
        entries, directory, end = parts
        chunks = [entries[: 1 << 20], entries[1 << 20 :], directory, end[:16] + self.le(len(entries)) + end[20:]]
        want = hashlib.sha256(
            b"\x5a" + self.le(4) + b"".join(hashlib.sha256(b"\xa5" + self.le(len(c)) + c).digest() for c in chunks)
        ).digest()
        with mock.patch.object(self, "content_digest", lambda parts: want):
            code, out = self.run_cert(self.apk(self.genuine(parts), parts))
        self.assertEqual(0, code, out)

    def test_another_key(self):
        other = "isn't SeedTag's release certificate"
        self.refused(self.apk([self.block(self.V2, [self.OTHER]), self.block(self.V3, [self.OTHER])]), other)
        # Android 9 and later go by v3: a genuine v2 next to another key's v3 isn't genuine.
        self.refused(self.apk([self.block(self.V2), self.block(self.V3, [self.OTHER])]), other)
        two = [self.block(self.V2, [self.CERT, self.OTHER]), self.block(self.V3)]
        self.refused(self.apk(two), "more than one key")

    def test_blocks_android_would_not_go_by(self):
        """Genuine blocks next to others: Android takes the first of an ID, and a scheme newer than v3 before v3."""
        attacker = [self.block(self.V2, [self.OTHER]), self.block(self.V3, [self.OTHER])]
        self.refused(self.apk(attacker + self.genuine()), "twice")
        self.refused(self.apk(self.genuine() + attacker), "twice")
        self.refused(self.apk(self.genuine() + [(self.PADDING, b"")] * 2), "twice")
        for scheme in (self.V31, self.V32, 0x12345678):
            self.refused(self.apk(self.genuine() + [self.block(scheme, [self.OTHER])]), f"doesn't know ({scheme:08x})")

    def test_one_scheme_missing(self):
        """Without v2, Android 8 goes by the old JAR signature, whoever made it."""
        self.refused(self.apk([self.block(self.V3)]), "both scheme v2 and v3")
        self.refused(self.apk([self.block(self.V2)]), "both scheme v2 and v3")
        self.refused(self.apk([(self.PADDING, b"")]), "no signature of scheme v2 or later")

    def test_blocks_android_would_not_find(self):
        """Genuine blocks Android doesn't find, so that it goes by the old JAR signature, on every version."""
        layout, after = "directory isn't laid out", "something after its end"
        locator = b"PK\x06\x07" + bytes(16)
        self.refused(self.apk(self.genuine(), gap=bytes(4)), layout)
        self.refused(self.apk(self.genuine(), gap=locator), layout)
        self.refused(self.apk(self.genuine(), directory_size=5), layout)
        inside = self.zip_parts(comment=locator)  # nothing to see but the locator itself
        self.assertEqual(locator, inside[1][-20:])
        self.refused(self.apk(self.genuine(inside), inside), layout)
        self.refused(self.apk(self.genuine()) + b"xx", after)
        # An end record inside the comment of the one Android uses.
        outer, inner = (
            self.apk([self.block(self.V2, [self.OTHER]), self.block(self.V3, [self.OTHER])]),
            self.apk(self.genuine()),
        )
        inner = inner[:-6] + self.le(int.from_bytes(inner[-6:-2], "little") + len(outer)) + inner[-2:]
        # The layout alone looks right; only the signature check catches it.
        self.refused(outer[:-2] + self.le(len(inner), 2) + inner, "isn't what SeedTag's key signed")

    def test_changed_after_signing(self):
        """The genuine certificate is public: a block that has it proves nothing until its signature holds."""
        changed = "isn't what SeedTag's key signed"
        good = self.apk(self.genuine())
        self.assertEqual(0, self.run_cert(good)[0])
        at = good.index(b"manifest")
        self.refused(good[:at] + b"M" + good[at + 1 :], changed)
        other = self.zip_parts(b"another app")
        self.refused(self.apk(self.genuine(), other), changed)
        # The right digest, but not signed: the signed data changed under an old signature.
        blocks = [
            (i, v.replace(self.content_digest(self.zip_parts()), self.content_digest(other))) for i, v in self.genuine()
        ]
        self.refused(self.apk(blocks, other), changed)
        # Only one of the two holds.
        for mixed in (
            [self.block(self.V2), self.block(self.V3, parts=other)],
            [self.block(self.V2, parts=other), self.block(self.V3)],
        ):
            self.refused(self.apk(mixed), changed)

    def test_unsigned_or_not_an_apk(self):
        self.refused(b"".join(self.zip_parts()), "no signature of scheme v2 or later")
        self.refused(b"not a zip at all", "isn't an APK")
        self.refused(b"", "isn't an APK")
        damaged = bytearray(self.apk(self.genuine()))
        damaged[damaged.find(b"APK Sig Block 42") - 8] ^= 0x40  # the size at the end no longer matches
        self.refused(bytes(damaged), "damaged")

    def test_damage_never_crashes_or_passes(self):
        """Every byte of the signing block's headers and lengths flipped: refused, or only padding; never a traceback."""
        good = self.apk(self.genuine())
        start = len(self.zip_parts()[0])
        for i in list(range(start, start + 120)) + list(range(len(good) - 22, len(good))):
            damaged = bytearray(good)
            damaged[i] ^= 0x01
            code, out = self.run_cert(bytes(damaged))
            self.assertEqual(1, code, f"byte {i}: {out}")


class TagKey(unittest.TestCase):
    """Same file TagKeyTest.kt reads: both must derive the same write password for a tag."""

    def test_tag_keys_match_vectors(self):
        vecs = rows("tag-key-vectors.tsv")
        self.assertGreaterEqual(len(vecs), 5)
        for pw, b64, ulc_key, ulc_pages, pwd, pack in vecs:
            _, fix, key = seedtag._open_forgiving_key(base64.b64decode(b64), bytes.fromhex(pw).decode("utf-8"))
            self.assertIsNone(fix)
            k = seedtag.tag_keys(seedtag.tag_secret(key))
            self.assertEqual(
                [ulc_key, ulc_pages, pwd, pack], [k[n].hex() for n in ("ulc_key", "ulc_pages", "ntag_pwd", "ntag_pack")]
            )

    def test_ultralight_c_page_order(self):
        # MF0ICU2 datasheet, section 7.5.7: Key1 00..07 and Key2 08..0F as stored in pages 2Ch..2Fh.
        k = seedtag.tag_keys(bytes.fromhex("000102030405060708090a0b0c0d0e0f") + bytes(16))
        self.assertEqual("07060504030201000f0e0d0c0b0a0908", k["ulc_pages"].hex())

    def test_cli_prints_the_password_for_the_backup(self):
        pw, b64, _, _, pwd, pack = rows("tag-key-vectors.tsv")[0]
        with mock.patch("getpass.getpass", return_value=bytes.fromhex(pw).decode("utf-8")), contextlib.redirect_stdout(
            io.StringIO()
        ) as out, contextlib.redirect_stderr(io.StringIO()):
            self.assertEqual(0, seedtag.main(["tag-key", b64]))
        self.assertIn(f"PWD: {pwd}  PACK: {pack}", out.getvalue())


def make_dump(message: bytes, rest: bytes = b"", drop=None, **kw) -> str:
    """A Flipper .nfc dump of ntag213_pages(message, rest, ...)."""
    pages = ntag213_pages(message, rest, **kw)
    lines = [
        "Filetype: Flipper NFC device",
        "Version: 4",
        "Device type: NTAG/Ultralight",
        "NTAG/Ultralight type: NTAG213",
        "Mifare version: 00 04 04 02 01 00 0F 03",
        "Pages total: 45",
        f"Pages read: {45 - (drop is not None)}",
    ]
    lines += [f"Page {n}: {p.hex(' ').upper()}" for n, p in enumerate(pages) if n != drop]
    return "\n".join(lines) + "\n"


def lookalike_pages(
    message: bytes, cfg0="00 00 00 FF", counter="00 00 00 00", uid="1D 11 22 33 44 55 66"
) -> "list[bytes]":
    """The 46 pages of an NTAG213 lookalike (made-up serial number), like the one tested (a Shanghai Fudan
    FM11NT021): an NTAG213's layout, its NTAG-only settings bytes unused, and a read counter at 2Dh."""
    return ntag213_pages(message, cfg0=cfg0, cfg1="00 00 00 00", uid=uid) + [bytes.fromhex(counter)]


def make_text_dump(message: bytes, rest: bytes = b"", unread=None, pages=None, **kw) -> str:
    """The same pages as NFC Tools' text export of Read memory; page [unread] as one it couldn't read."""
    lines = []
    for n, p in enumerate(pages or ntag213_pages(message, rest, **kw)):
        label = "DATA" if n != unread else "READ ERROR"
        lines.append(f"[ {p.hex(':').upper()} ] Addr. {n:02X} : {label}")
    return "\n".join(lines) + "\n"


class TagDump(unittest.TestCase):
    """seedtag.py check: a tag's whole memory, from a Flipper .nfc dump."""

    def setUp(self):
        self.text = rows("seedtag-v1-vectors.tsv")[0][4]
        self.message = seedtag.seedtag_message(self.text)

    def levels(self, dump):
        lines, backup = seedtag.check_dump(dump)
        return [level for level, _ in lines], lines, backup

    def test_a_clean_backup(self):
        levels, lines, backup = self.levels(make_dump(self.message))
        self.assertNotIn("FAIL", levels)
        self.assertNotIn("WARN", levels)
        self.assertEqual(self.text, backup)
        self.assertIn("exactly a SeedTag backup (24 words)", " ".join(m for _, m in lines))

    def test_an_empty_tag(self):
        for empty in (b"", bytes([0xD8, 0, 0, 0])):
            levels, _, backup = self.levels(make_dump(empty))
            self.assertNotIn("FAIL", levels)
            self.assertIsNone(backup)

    def test_a_dump_put_together_by_hand(self):
        """Board F30: a page past the end, or one given twice, isn't skipped."""
        dump = make_dump(self.message)
        levels, lines, _ = self.levels(dump + "Page 45: 73 65 65 64\n")
        self.assertIn("FAIL", levels)
        self.assertIn("1 more page than the 45", " ".join(m for _, m in lines))
        with self.assertRaisesRegex(ValueError, "page 20 is in this dump twice"):
            seedtag.check_dump(dump + "Page 20: 00 00 00 00\n")
        text = make_text_dump(self.message)
        with self.assertRaisesRegex(ValueError, "page 14 is in this dump twice"):
            seedtag.check_dump(text + text.splitlines()[20] + "\n")
        fields, _ = seedtag.parse_dump(dump + "Ke\x1b[2Jy: v\n")
        self.assertIn("Ke?[2Jy", fields)

    def test_the_file_with_the_text(self):
        """Board F10: a missing file is called that, and what Windows' editors put first isn't the tag's text."""
        for name in ("tag.txt", "copy of tag.txt.txt"):
            with self.assertRaisesRegex(ValueError, f"no file named {name} in this folder"):
                seedtag._read_text([name])
        self.assertEqual(self.text[:-1] + ".", seedtag._read_text([self.text[:-1] + "."]))  # a typing error, not a file
        with tempfile.TemporaryDirectory() as d:
            f = pathlib.Path(d) / "tag.txt"
            for encoding in ("utf-8", "utf-8-sig", "utf-16"):
                f.write_bytes((self.text + "\r\n").encode(encoding))
                self.assertEqual(self.text, seedtag._read_text([str(f)]), encoding)

    def test_what_isnt_clean(self):
        def fails(dump, words):
            _, lines, _ = self.levels(dump)
            found = [m for level, m in lines if level == "FAIL"]
            self.assertTrue(any(words in m for m in found), (words, found))

        fails(make_dump(self.message, rest=b"\x00old text"), "bytes after the message aren't zero")
        fails(make_dump(self.message, cfg0="04 00 00 10"), "behind a password for writing")
        fails(make_dump(self.message, cfg0="04 00 00 03", cfg1="80 05 00 00"), "for reading and writing")
        fails(make_dump(seedtag.seedtag_message(self.text[:50] + " " + self.text[50:])), "isn't exactly")
        two = bytes([0x91]) + self.message[1:] + bytes([0x51, 1, 1]) + b"T\x00"  # a second record
        fails(make_dump(two), "isn't exactly")
        fails(make_dump(self.message, drop=20), "pages weren't read")
        fails(make_dump(self.message) + "Counter 2: 1234\n", "counter isn't zero")

    def test_seedtags_write_password_is_clean(self):
        # As SeedTag's protection against changes leaves an NTAG213: AUTH0 02, PROT 0, AUTHLIM 0.
        levels, lines, backup = self.levels(make_dump(self.message, cfg0="04 00 00 02"))
        self.assertNotIn("FAIL", levels)
        self.assertIsNotNone(backup)
        text = " ".join(m for _, m in lines)
        self.assertIn("A write password is on", text)
        self.assertIn("tag-key", text)
        # From page 3, as test builds before board C17 set it: a warning (the lock bits open to anyone), not a failure.
        levels, lines, backup = self.levels(make_dump(self.message, cfg0="04 00 00 03"))
        self.assertNotIn("FAIL", levels)
        self.assertIn("WARN", levels)
        self.assertIsNotNone(backup)
        text = " ".join(m for _, m in lines)
        self.assertIn("from page 3 (AUTH0 03)", text)
        self.assertIn("Test the protection", text)
        # Another page is still someone else's password.
        levels, lines, _ = self.levels(make_dump(self.message, cfg0="04 00 00 04"))
        self.assertIn("FAIL", levels)

    def test_a_lookalikes_version_is_a_warning(self):
        # Shanghai Feiju's NTAG213 puts its own maker code (53) in GET_VERSION.
        dump = make_dump(self.message, uid="53 11 22 33 44 55 66").replace(
            "Mifare version: 00 04 04", "Mifare version: 00 53 04"
        )
        levels, lines, _ = self.levels(dump)
        self.assertNotIn("FAIL", levels)
        self.assertIn("maker code 53", " ".join(m for _, m in lines))

    def test_a_lookalike_with_an_extra_page(self):
        def check(**kw):
            return self.levels(make_text_dump(self.message, pages=lookalike_pages(self.message, **kw)))

        levels, lines, backup = check()
        text = " ".join(m for _, m in lines)
        self.assertNotIn("FAIL", levels)
        self.assertIn("NTAG213 lookalike: all 46 pages read", text)
        self.assertIn("one page more than an NXP NTAG213", text)
        self.assertIn("doesn't officially support", text)
        self.assertIn("factory defaults", text)
        self.assertEqual(self.text, backup)
        # SeedTag's write password on it: AUTH0 02, the unused bytes as they were.
        levels, lines, _ = check(cfg0="00 00 00 02")
        self.assertNotIn("FAIL", levels)
        self.assertIn("A write password is on", " ".join(m for _, m in lines))

        def fails(words, **kw):
            found = [m for level, m in check(**kw)[1] if level == "FAIL"]
            self.assertTrue(any(words in m for m in found), (words, found))

        fails("read counter", counter="00 00 07 00")

        # The PACK reads back on this lookalike (fudan_pwd_pack_stored.txt): a NOTE. Its password never may.
        def with_page(n, value, pages):
            pages[n] = bytes.fromhex(value)
            return self.levels(make_text_dump(self.message, pages=pages))

        levels, lines, _ = with_page(0x2C, "AA A8 00 00", lookalike_pages(self.message))
        self.assertNotIn("FAIL", levels)
        self.assertIn("PACK AA A8", " ".join(m for _, m in lines))
        levels, _, _ = with_page(0x2B, "12 34 56 78", lookalike_pages(self.message))
        self.assertIn("FAIL", levels)
        # On an NXP chip, a PACK that reads back is a FAIL.
        levels, _, _ = with_page(0x2C, "AA A8 00 00", ntag213_pages(self.message))
        self.assertIn("FAIL", levels)
        fails("aren't the factory defaults", cfg0="00 00 07 FF")
        # Any maker: the layout decides, not the serial number.
        levels, _, _ = check(uid="04 11 22 33 44 55 66")
        self.assertNotIn("FAIL", levels)

    def test_lock_bits_are_a_warning(self):
        levels, lines, _ = self.levels(make_dump(self.message, lock="FF FF"))
        self.assertIn("WARN", levels)
        self.assertNotIn("FAIL", levels)
        self.assertIn("missing the dynamic lock bytes", " ".join(m for _, m in lines))

    def test_seedtags_read_only_is_clean(self):
        # Make tag read-only: static FF FF, the datasheet's dynamic lock bytes, CC 0F, CFGLCK with AUTH0 FF.
        dump = make_dump(self.message, lock="FF FF", dyn="FF 0F 3F", cc3=0x0F, cfg1="40 05 00 00")
        levels, lines, backup = self.levels(dump)
        self.assertNotIn("WARN", levels)
        self.assertNotIn("FAIL", levels)
        self.assertIn("Read-only for good", " ".join(m for _, m in lines))
        self.assertEqual(self.text, backup)
        # Cut short after the CC (Android's lock, board B3): a warning that names what's missing.
        levels, lines, _ = self.levels(make_dump(self.message, cc3=0x0F))
        self.assertIn("WARN", levels)
        self.assertNotIn("FAIL", levels)
        text = " ".join(m for _, m in lines)
        self.assertIn("the static lock bytes", text)
        self.assertIn("the settings (CFGLCK", text)
        # A reserved bit set in the dynamic lock bytes: a warning, even with everything else locked.
        levels, _, _ = self.levels(make_dump(self.message, lock="FF FF", dyn="FF FF 3F", cc3=0x0F, cfg1="40 05 00 00"))
        self.assertIn("WARN", levels)
        # Only the settings frozen: the first step of a lock cut short, a warning that doesn't claim a lock bit.
        levels, lines, _ = self.levels(make_dump(self.message, cfg1="40 05 00 00"))
        self.assertEqual(["OK", "WARN"], sorted(set(levels) - {"NOTE"}))
        warned = " ".join(m for level, m in lines if level == "WARN")
        self.assertIn("no lock bit is set (page 2: 00 00, page 40: 00 00 00, capability container 00)", warned)
        self.assertNotIn("Lock bits are set", warned)
        # The bytes read are shown as the expected ones are, in capitals.
        levels, lines, _ = self.levels(make_dump(self.message, dyn="FF 0F 3F", cfg1="40 05 00 00"))
        warned = " ".join(m for level, m in lines if level == "WARN")
        self.assertIn("Lock bits are set (page 2: 00 00, page 40: FF 0F 3F, capability container 00)", warned)
        # CFGLCK with a password behind it isn't SeedTag's.
        levels, _, _ = self.levels(make_dump(self.message, cfg0="04 00 00 10", cfg1="40 05 00 00"))
        self.assertIn("FAIL", levels)

    def test_only_ntag21x(self):
        with self.assertRaisesRegex(ValueError, "only NTAG213, NTAG215 and NTAG216, and lookalikes"):
            seedtag.check_dump(make_dump(self.message).replace("Pages total: 45", "Pages total: 48"))
        with self.assertRaisesRegex(ValueError, "isn't a memory dump"):
            seedtag.check_dump(self.text)

    def test_cli_and_verify_read_the_dump(self):
        with tempfile.TemporaryDirectory() as d:
            clean, dirty = pathlib.Path(d) / "clean.nfc", pathlib.Path(d) / "dirty.nfc"
            clean.write_text(make_dump(self.message), encoding="utf-8")
            dirty.write_text(make_dump(self.message, rest=b"\x00secret"), encoding="utf-8")
            with contextlib.redirect_stdout(io.StringIO()) as out:
                self.assertEqual(0, seedtag.main(["check", str(clean)]))
                self.assertEqual(1, seedtag.main(["check", str(dirty)]))
            self.assertIn("Clean:", out.getvalue())
            self.assertIn("NOT CLEAN", out.getvalue())
            self.assertEqual(self.text, seedtag._read_text([str(clean)]))

    def test_nfc_tools_text_export(self):
        # The same checks as for a .nfc dump, from the pages alone.
        levels, lines, backup = self.levels(make_text_dump(self.message))
        self.assertNotIn("FAIL", levels)
        self.assertEqual(self.text, backup)
        said = " ".join(m for _, m in lines)
        self.assertIn("exactly a SeedTag backup (24 words)", said)
        self.assertIn("can't show whether this is a genuine NXP NTAG213", said)

        def fails(dump, words):
            _, lines, _ = self.levels(dump)
            found = [m for level, m in lines if level == "FAIL"]
            self.assertTrue(any(words in m for m in found), (words, found))

        fails(make_text_dump(self.message, rest=b"\x00old text"), "bytes after the message aren't zero")
        fails(make_text_dump(self.message, cfg0="04 00 00 10"), "behind a password")
        fails(make_text_dump(self.message, unread=20), "pages weren't read")
        self.assertTrue(seedtag.is_dump(make_text_dump(self.message)))
        self.assertFalse(seedtag.is_dump(self.text))
        with self.assertRaisesRegex(ValueError, "isn't one of NFC Tools' memory lines"):
            seedtag.check_dump(make_text_dump(self.message) + "something else\n")
        with tempfile.TemporaryDirectory() as d:
            f = pathlib.Path(d) / "dump.txt"
            f.write_text(make_text_dump(self.message), encoding="utf-8")
            self.assertEqual(self.text, seedtag._read_text([str(f)]))
            with contextlib.redirect_stdout(io.StringIO()) as out:
                self.assertEqual(0, seedtag.main(["check", str(f)]))
            self.assertIn("Clean:", out.getvalue())

    def test_another_makers_chip(self):
        # NXP's serial numbers start with 04; another maker's chip with the same layout is a warning, in both formats.
        for dump in (
            make_dump(self.message, uid="53 11 22 33 44 55 66"),
            make_text_dump(self.message, uid="53 11 22 33 44 55 66"),
        ):
            levels, lines, _ = self.levels(dump)
            self.assertTrue(any(level == "WARN" and "not 04 (NXP's maker code)" in m for level, m in lines))
            self.assertNotIn("FAIL", levels)


if __name__ == "__main__":
    unittest.main(verbosity=2)
