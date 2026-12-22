<!--
SPDX-License-Identifier: 0BSD
Copyright (C) 2026 zivke
-->

# SeedTag tag format

This file describes what SeedTag writes to an NFC tag, precisely enough to write an independent decoder. With
the test vectors in `core/src/test/resources/`, it's all you need to read a SeedTag backup without SeedTag.

Like `tools/seedtag.py`, this file and SeedTag's own vector files are under the BSD Zero Clause license (`0BSD`,
see [License](#license)), unlike the rest of the repository (GPL-3.0-or-later). Anyone can implement the format,
in any program and under any license.

## 1. On the tag

An NDEF message with exactly one record:

| Field | Value |
|---|---|
| Record header | `D1`: message begin and end, short record, TNF 1 (well-known) |
| Type length, payload length | `01`, 3 + the text's length |
| Type | `54` (`T`, a Text record) |
| Payload | `02 65 6E` (UTF-8, language code `en`), then the text |
| Text | the blob in standard Base64 (RFC 4648 §4: `A-Z a-z 0-9 + /`), with its `=` padding, nothing else |

On an NFC Forum Type 2 tag (NTAG213/215/216), the message sits in an NDEF TLV (`03`, length) followed by a
terminator TLV (`FE`). SeedTag zeroes the rest of the data area after the terminator's page. The README's
*What a clean NTAG213 looks like* shows every page.

## 2. Blob, format v1

```
blob    = 0x01 | salt[16] | nonce[12] | ciphertext[len(entropy)] | gcm_tag[16]
key     = Argon2id(password = UTF-8(NFKD(password)), salt = salt,
                   t = 3, m = 65536 KiB, p = 1, version 0x13, output 32 bytes, no secret, no associated data)
ct, tag = AES-256-GCM(key, nonce, plaintext = entropy, AAD = 0x01)
entropy = the BIP39 entropy, 16/20/24/28/32 bytes for 12/15/18/21/24 words
```

- Every parameter is fixed by the version byte; none is stored in the blob.
- The words are the entropy's BIP39 English words. Their checksum isn't stored: a decoder recomputes it from the
  entropy.
- **Salt and nonce.** Decoders read them from the blob and must not depend on how they were made. SeedTag
  0.4.2 and earlier, and `seedtag.py` from then, drew them from a secure random generator. Later versions work
  them out from the secrets, so that `seedtag.py verify` can check that nothing is hidden in them (README,
  *Using it safely*, point 5):

  ```
  salt  = first 16 bytes of Argon2id(password = entropy, salt = ASCII "seedtag-v1-salt",
                                     t = 3, m = 65536 KiB, p = 1, version 0x13, output 32 bytes)
  key   = as above, from the password and this salt
  nonce = first 12 bytes of HMAC-SHA256(key = key, message = ASCII "seedtag-v1-nonce")
  ```

  The salt uses Argon2id rather than a fast hash so that it's no quicker a test of guessed seed words than
  deriving the wallet's addresses. A key comes only from one seed and one password, so a key never meets one
  nonce with two different messages. Both are a rule for writing v1, not a new format: the version byte stays
  `01`, and every v1 reader opens such a blob. Two backups of one seed with one password are byte-identical.
  `verify` reports *derived* (both match), *random* (the nonce doesn't: an older writer) or fails when the nonce
  matches and the salt doesn't, which no honest writer makes.
- Sizes: the blob is 61 to 77 bytes; the text 84 to 104 characters; the NDEF message 91 to 111 bytes.

The **seed ID** shown by the app's **Check a tag** and `seedtag.py verify` is the first 4 bytes of
`SHA-256("seedtag-fp" ‖ entropy)`, as 8 lower-case hex digits. It's computed from the entropy alone, so the same
seed always has the same seed ID, whatever the password or tag.

## 3. Reading: what decoders accept

A writer writes exactly section 1. A reader may be more forgiving, so that a text that was copied, typed or
written by another app still opens. SeedTag and `seedtag.py` accept the same, checked against `blob-text.tsv`
(v0.4.2 and earlier only drop whitespace, see section 4):

- whitespace anywhere in the text, from this set: U+0009–000D, U+001C–001F, U+0020, U+0085, U+00A0, U+1680,
  U+2000–200A, U+2028, U+2029, U+202F, U+205F, U+3000;
- the language code `en` in front of the text, when it's followed by `A`;
- URL-safe Base64 (`-` and `_` for `+` and `/`), and missing or extra `=` at the end.

Both also say when the text isn't exactly what SeedTag writes (the `yes`/`no` column of `blob-text.tsv`), since a
different text means something other than SeedTag wrote it.

**Password retries.** If the password as typed doesn't open the blob, SeedTag and `seedtag.py` try up to two
variants, in this order, and say which one worked:

1. *Spaces*: whitespace (the set above) trimmed at both ends and collapsed to single U+0020 spaces;
2. *SpacesAndCase*: that, lower-cased code point by code point (simple lower case); U+0130 `İ` is left as it is.
   If the first variant changed nothing, so only the case differs, this one is called *Case*.

A variant equal to an earlier one isn't tried. `password-variants.tsv` holds the exact results. Only the typed
password changes, never the format: the key is always derived as in section 2.

**Tag check code.** So that a mistyped text can be told from a wrong password before decrypting, SeedTag and
`seedtag.py` show a tag check code of the blob (not of the text, so every accepted way of writing it gives the same
code): the first 4 bytes of SHA-256(ASCII `seedtag-check` || blob), as 8 lower-case hex digits with a `-` after the
fourth, for example `a2f6-c3c6`. It isn't secret and isn't stored on the tag. `check-codes.tsv` holds the code of
each v1 vector's text.

## 4. The envelope every future format keeps

SeedTag v0.4.2 and later, and `seedtag.py` of the same versions, recognise a backup by the following, without
decrypting it. A future format that keeps to all of it is reported by them as *a backup written by a newer
version of SeedTag* (update the app), and they warn before overwriting it as a backup. Anything else they call
*other data*:

1. The NDEF message's first record with TNF 1 and type `T` holds the text. (Write it as section 1: one record,
   UTF-8, `en`.)
2. The text is standard Base64 with `=` padding. v0.4.2 drops whitespace and decodes with Java's basic decoder,
   so it doesn't accept URL-safe characters.
3. The blob is 61 to 200 bytes. v1 blobs are 61 to 77 bytes; the upper limit leaves room for a later format with
   more fields, and rules out longer data that only happens to start with a version byte. (On an NTAG213 a blob
   can't exceed 96 bytes.)
4. Its first byte is the format version: `01` is v1, `02` to `0F` are reserved for later SeedTag formats, and
   any other value isn't a SeedTag backup. `seedtag.py` looks at this byte only.

Versions before v0.4.2 know only v1, and call any other first byte other data.

A new format gets the next version byte; parameters and layout never change under an existing one. Readers keep
accepting every earlier version: tags in the field depend on it.

### For a v2, not yet decided

Points raised by the expert review (board finding B22), to settle when a v2 is designed:

- Authenticate the whole header (everything before the ciphertext) as AAD, not only the version byte.
- Put a context string with the version into the key derivation, so that no v2 key can equal a v1 key for the
  same password and salt.
- Pad the entropy to 32 bytes, with its length inside the ciphertext, so that every blob has one size and the
  word count doesn't show. 78 bytes, 104 characters: it still fits an NTAG213.
- Derive salt and nonce from the secrets instead of drawing them at random, so that a checker can tell they
  hide nothing (board finding B5, `reports/2026-11-18-salt-nonce-channel.md`). Done as a rule for writing v1
  (section 2); a v2 keeps it.
- Work the salt out from the seed *and* the password (board finding C34). Today it comes from the seed alone, so
  two copies of one seed under different passwords share it: anyone holding both sees, without a password, that
  they hold the same seed, and one Argon2id guess tests a password against both.

## 5. Test vectors

Tab-separated, UTF-8, one case per line, in `core/src/test/resources/`. Text is given as hex of its UTF-8 bytes
where it might hold whitespace or non-ASCII characters. Both SeedTag's tests and `tools/test_seedtag.py` check
them.

- **`seedtag-v1-vectors.tsv`**: password (hex), entropy (hex), salt (hex), nonce (hex), the tag's text, fingerprint.
  Sealing the entropy with that password, salt and nonce gives exactly the text, and opening the text gives the
  entropy back. It covers every word count, non-ASCII and NFKD-changed passwords, a 128-character password and
  characters outside the BMP.
- **`blob-text.tsv`**: what the row is, the text (hex), the blob it decodes to (hex) or `error`, and `yes`/`no`
  for whether the text is exactly what SeedTag writes (`-` for errors).
- **`password-variants.tsv`**: the typed password (hex), then the variants tried, in order, as pairs of the
  variant's name and the password (hex). A row with only a password has no variants.
- **`check-codes.tsv`**: the tag's text, its tag check code (section 3).
- **`derived-vectors.tsv`**: password (hex), entropy (hex), the tag's text, with the salt and nonce worked out
  (section 2): sealing the entropy with that password, and no fixed salt or nonce, gives exactly the text. One
  row per word count, non-ASCII and non-BMP passwords included.
- **`tag-key-vectors.tsv`**: password (hex), the tag's text, then the write password derived from them
  (section 6): the Ultralight C 3DES key, the same as stored in its pages 2Ch-2Fh, the NTAG PWD and PACK, all hex.
- **`keyboard-chars.tsv`**: every character SeedTag's password keyboard can type, one per line: its code point
  (hex), then the character. Not part of the format: a password may hold any character, but one with a character
  outside this list, or longer than 128 characters, can't be typed in the app, so its backup opens only with
  `seedtag.py`, whose `encrypt` warns about it.
- **`intermediate-vectors.tsv`**: every step of section 2, for the rows of `derived-vectors.tsv`, in this order:
  password (hex), the password after NFKD in UTF-8 (hex), entropy (hex), the words (space-separated), the full
  32-byte Argon2id output for the salt, the key, the full 32-byte HMAC output for the nonce, ciphertext and GCM
  tag, the blob, the tag's text, the NDEF message (section 1), the seed ID, and the tag's 32-byte secret
  (section 6), all hex. Section 7 walks through its third row.
- `bip39-vectors.tsv` (entropy, words) is Trezor's BIP39 reference set, from python-mnemonic (MIT), not part of
  this license.

## 6. The tag's write password

SeedTag can give a tag a write password of its own, so a stranger can't change or erase it, make it read-only or
put a password of their own on it: reading stays open. The password isn't stored anywhere and isn't part of the blob, which it leaves unchanged: it comes from the
blob's AES key (section 2), so the backup's password is all anyone needs to remove it again, and knowing it reveals
nothing about that key, the password or the seed.

```
secret          = HMAC-SHA256(key = the blob's AES key, message = ASCII "seedtag tag key v1")   (32 bytes)
NTAG213/215/216 = PWD  = secret[16..20)   (the 4 bytes PWD_AUTH sends, in that order)
                  PACK = secret[20..22)
Ultralight C    = 2-key 3DES key K1 | K2 = secret[0..16), as AUTHENTICATE uses it;
                  stored in pages 2Ch-2Fh with each 8-byte half reversed (MF0ICU2, section 7.5.7)
```

Tags protected in the field depend on this: a change is a new label, with the old one still recognised.
`seedtag.py tag-key` prints both for a backup and its password.

**On an NTAG213/215/216** (settings from page 29h, 83h or E3h: CFG0, CFG1, PWD, PACK; NTAG213/215/216 datasheet,
section 8.5), SeedTag switches it on in one tap and tests it in the next. The chips tested, an NXP one included, apply a
new AUTH0 only once they have left the reader's field.

1. Write PWD and PACK. In a new session, `PWD_AUTH` with PWD must return PACK. Then CFG1, if it differs, with PROT 0
   (writes only: reading stays open), CFGLCK 0 and AUTHLIM 0 (wrong tries are never counted), the NFC counter bits as
   they were; then CFG0 with AUTH0 = `02` (from page 2, so the static lock bytes need the password too; pages 0-1 are
   read-only anyway), the mirror off (MIRROR_CONF and MIRROR_BYTE 0, MIRROR_PAGE `00`), its other bits as they were. Both
   are read back.
2. On a later tap, without the password: the last free data page, page 2 and CFG0 must each refuse a write of the bytes
   they already hold. Then, after `PWD_AUTH`, the data page must take that same write. If a write goes through without
   the password, the tag may not have been away since step 1, so the test is repeated on another tap. The third time,
   SeedTag sets AUTH0 back to `FF` and reports that the chip doesn't enforce the password (or, if only page 2 or CFG0
   took it, leaves it on and says that the tag is only partly protected). On a phone that doesn't pass the chip's
   replies on, the test writes `53 54 41 47` to the free data page instead, reads it back and clears it again.

A tag has it on when AUTH0 is at or below its last page. To remove it: `PWD_AUTH` with PWD, then CFG0 with AUTH0 =
`FF`. PWD and PACK stay stored; an NXP chip reads both as `00`. Some lookalikes from other makers (same layout,
possibly one more page after PACK, NTAG-only settings bytes read as `00`) read PACK back as stored; SeedTag then
writes `00 00 00 00` to it once AUTH0 is `FF`, if it's this backup's. SeedTag doesn't set the Ultralight C key
yet.

## 7. A worked example

The third row of `intermediate-vectors.tsv`, step by step. A decoder that reproduces every line is right.

```
password            "pässwörd ☃"            70 c3a4 73 73 77 c3b6 72 64 20 e29883   (UTF-8 as typed)
after NFKD          ä → a + U+0308, ö → o + U+0308; ☃ unchanged
                    7061cc887373776fcc88726420e29883
entropy             ffffffffffffffffffffffffffffffffffffffffffffffff   (24 bytes: 18 words)
words               zoo zoo zoo zoo zoo zoo zoo zoo zoo zoo zoo zoo zoo zoo zoo zoo zoo when

Argon2id(entropy, "seedtag-v1-salt")
                    0b6ac1e7608c403a89cd1c2315ea24c7fd2afedc8c226abeb0147f5930466921
salt                0b6ac1e7608c403a89cd1c2315ea24c7   (its first 16 bytes)
key = Argon2id(NFKD password, salt)
                    af0eacf22643cff5b63f1a1e6109cefb900af22c2ce10a9287fc1f28e70c733b
HMAC-SHA256(key, "seedtag-v1-nonce")
                    977a9fffd61409c8ef6efcc5f7ef5c104b796b88cd6391a4364ad0f6f2e89624
nonce               977a9fffd61409c8ef6efcc5   (its first 12 bytes)
AES-256-GCM(key, nonce, entropy, AAD 01)
  ciphertext        57f3bc14a93a87376735923b464a9fc528b0ac95a87f3752
  GCM tag           93bbf2b3480d4c7ce39cd3b9780b6aa9

blob                01 | salt | nonce | ciphertext | GCM tag   (69 bytes)
text                AQtqwedgjEA6ic0cIxXqJMeXep//1hQJyO9u/MVX87wUqTqHN2c1kjtGSp/FKLCslah/N1KTu/KzSA1MfOOc07l4C2qp
NDEF message        d1 01 5f 54 02 656e 4151747177…   (D1, type length 1, payload 95 = 3 + 92, "T", 02 "en", text)
seed ID             ac8f7e7d   (SHA-256("seedtag-fp" ‖ entropy), first 4 bytes)
tag secret          8c2c51fe5d84b61bb94121614d77ed51069e09c82879ab736f4f42d7011ea85a   (section 6)
  NTAG PWD, PACK    069e09c8, 2879
```

Opening goes the other way: Base64-decode the text, check the first byte is `01`, take the salt (bytes 1–16) and
nonce (17–28), derive the key from the NFKD password and that salt, and decrypt the rest with AAD `01`. A wrong
password, or any changed byte, fails the GCM tag.

**From entropy to words (BIP39).** Append the first *n*/32 bits of SHA-256(entropy) to its *n* bits (*n* = 128,
160, 192, 224 or 256), split the result into 11-bit groups from the most significant bit, and look each one up,
from 0, in the English wordlist. Back from words: the groups give entropy and checksum, and the checksum must
match. SeedTag's list is BIP39's official English list: 2048 words, one per line, each line ending in LF, SHA-256
`2f5eed53a4727b4bf8880d8f3f199efc90e58503646d9ff8eff3a2ed3b24dbda`. Only the entropy is stored; the words are
for people.

**NFKD and Unicode versions.** Unicode's normalization stability policy keeps the NFKD of every assigned
character the same in every later version, so any NFKD implementation gives the same bytes for a password whose
characters it knows. A character assigned after its Unicode version may be passed through unchanged: use a
library at least as new as the writer's. The vectors were made with Unicode 15.0 (Python 3.12).

## 8. Standards

| What | Where it's defined |
|---|---|
| Argon2id, version 13h | RFC 9106 |
| AES | FIPS 197 |
| GCM, 96-bit nonce, 128-bit tag | NIST SP 800-38D |
| HMAC, SHA-256 | RFC 2104 (FIPS 198-1), FIPS 180-4 |
| Base64, standard alphabet | RFC 4648, section 4 |
| NFKD | Unicode Standard Annex #15 |
| UTF-8 | RFC 3629 |
| Text record, NDEF message | NFC Forum Text RTD 1.0, NDEF 1.0 |
| Type 2 tag (TLVs, capability container) | NFC Forum Type 2 Tag specification; NXP NTAG213/215/216 datasheet |
| Words | BIP39 (bitcoin/bips, `bip-0039.mediawiki`) |

## License

Permission to use, copy, modify, and/or distribute this software for any purpose with or without fee is hereby
granted.

THE SOFTWARE IS PROVIDED "AS IS" AND THE AUTHOR DISCLAIMS ALL WARRANTIES WITH REGARD TO THIS SOFTWARE INCLUDING
ALL IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS. IN NO EVENT SHALL THE AUTHOR BE LIABLE FOR ANY SPECIAL,
DIRECT, INDIRECT, OR CONSEQUENTIAL DAMAGES OR ANY DAMAGES WHATSOEVER RESULTING FROM LOSS OF USE, DATA OR PROFITS,
WHETHER IN AN ACTION OF CONTRACT, NEGLIGENCE OR OTHER TORTIOUS ACTION, ARISING OUT OF OR IN CONNECTION WITH THE
USE OR PERFORMANCE OF THIS SOFTWARE.

This covers this file and `seedtag-v1-vectors.tsv`, `blob-text.tsv`, `password-variants.tsv`, `check-codes.tsv`,
`derived-vectors.tsv`, `tag-key-vectors.tsv` and `keyboard-chars.tsv`; each of those has a `.license` file next to it
saying so.
