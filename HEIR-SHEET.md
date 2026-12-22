<!-- SPDX-License-Identifier: GPL-3.0-or-later -->
<!-- Copyright (C) 2026 zivke -->

# SeedTag: for whoever has to recover this

*Print this page and fill the page in by hand. This page holds no secret: **never write the password or the seed's
words on this page.** But the page says where the pieces are, so keep the page where your heirs will find it and
strangers won't (with your will, or with someone you trust).*

## 1. What this is

One or more small NFC tags (a key fob, card or sticker) labelled ________________________ each hold the **seed phrase
of a cryptocurrency wallet**, encrypted with a password. The tag alone, or the password alone, gives nothing. **With a
tag and the password together, anyone can take the wallet's funds**, so keep both safe and never give either to anyone
who offers to "help".

The tags were written with SeedTag, a free Android app (github.com/zivke/seedtag). SeedTag opens the tags on any NFC
Android phone, and so does `seedtag.py`, a small program, on any computer with Python 3.

## 2. Where the pieces are

| Piece | Where |
|---|---|
| Tag 1 | |
| Tag 2 | |
| The password, written down (copy 1) | |
| The password, written down (copy 2) | |
| The seed's words on paper or metal, if kept | |
| `seedtag.py` (printed or on a USB stick) | |
| The app, `seedtag.apk` (on the same USB stick) | |

## 3. How to check you have the right things (none of this is secret)

| | |
|---|---|
| Number of words in the seed | ☐ 12 ☐ 15 ☐ 18 ☐ 21 ☐ 24 |
| Seed ID (shown after decrypting) | ____________ |
| Tag check code of tag 1 / tag 2 (shown after decrypting, and when a password doesn't open the tag) | ____-____ / ____-____ |
| Written with SeedTag version (0.4.2 or earlier: an "old tag") | ____________ |
| SHA-256 of the `seedtag.py` kept with this | ________________________________________________________________ |
| SHA-256 of the `seedtag.apk` kept with this | ________________________________________________________________ |
| SeedTag's release certificate (what `seedtag.py apk-cert` must show) | `29370bf9dc6a272f18b3fbac01837c262bcec4035de162dad4fc5175291ae82c` |

*Filling this in: the release notes on GitHub list both SHA-256s. Paste both here before you print, rather than
copying 64 letters and digits by hand, and keep the two files from that same release.*

The app shows the seed ID and the tag check code only from the safety level *Careful* up, or with **Show technical
details** on (both on the app's start page): turn one on before you check. If the seed ID shown after decrypting
matches the seed ID above, you have the right seed. If a tag check code differs, the tag's text was copied with a
mistake.

## 4. The wallet

| | |
|---|---|
| Wallet app or device | |
| Get the wallet only from this address | |
| Coins or networks held | |
| Account type or derivation path, if not the wallet's default | |
| Wallet passphrase (a "25th word", set in the wallet, not SeedTag's password) | ☐ none ☐ yes, kept at: __________ |

Without that wallet passphrase, if the wallet has one, the wallet opens **empty**. The wallet passphrase isn't on the
tag.

## 5. How to recover

Do this somewhere private, with no cameras, ideally on a device that's offline.

**First, on a computer, check the two files** from the USB stick with the computer's own tool. Open a terminal in the
files' folder: `sha256sum seedtag.apk seedtag.py` (on a Mac `shasum -a 256 seedtag.apk seedtag.py`; on Windows
`certutil -hashfile seedtag.apk SHA256`, then the same for `seedtag.py`) must print the two SHA-256s in section 3. If
one differs, don't use that file: someone may have changed that file.

If you don't have the files, get both only from github.com/zivke/seedtag, never from an app store (SeedTag isn't in
any) or a link someone sends you. Then check the app with `python3 -I -S seedtag.py apk-cert seedtag.apk`: the program
must say *OK* and show the certificate above.

**With a phone:**

1. Install SeedTag from `seedtag.apk`. If the phone refuses because the app's developer isn't verified, that doesn't
   mean the file is fake: the check above decides that. Use a computer, below, or a phone that already has SeedTag.
2. Turn on airplane mode, check that Wi-Fi and Bluetooth are off, and turn NFC on.
3. Open SeedTag, tap **Show the seed phrase on a tag**, type the password, tap **Scan tag** and hold the tag to the
   back of the phone. SeedTag shows the words: write the words down.
4. Tap **Close SeedTag** and restart the phone.

Open SeedTag first, then hold the tag to the phone. If SeedTag, or an app that looks like SeedTag, ever opens by
itself, **do not use that app**, and never type the password there: a fake app could be after the password.

**With a computer:**

1. Install Python 3 (python.org), and use the `seedtag.py` you checked above.
2. Read the tag's text with any NFC reader app on a phone (for example NFC Tools: *Read*, then the record's text, a
   long string of letters and digits). Save the text, unchanged, into a file `tag.txt` and move the file to the
   computer. Put `seedtag.py` and `tag.txt` in one folder and open the terminal in that folder.
3. Check the tag's text, without showing the words: `python3 -I -S seedtag.py verify tag.txt` (on Windows `py` instead
   of `python3`). The program prints the tag check code first, then asks for the password. Nothing appears while you
   type the password: that's normal. Press Enter, then wait: the check can take five minutes, and the program looks as
   if nothing is happening. Then the program prints OK and the seed ID. If the program prints NOT VERIFIED and section
   3 says the tag is an old tag, that's expected: run the command again with `--old-tag` after `verify`, and the
   program prints OPENS. Either way the words in step 4 are still the seed.
4. Show the words: `python3 -I -S seedtag.py decrypt tag.txt`. When you've written the words down, close the terminal
   window: until then anyone at the computer can scroll back to the words.

**Then:** type the words into the wallet named in section 4 (a fresh install, from the address there). Never install a
wallet from a search result, an advert or a link someone sends: a fake wallet takes everything at once. For a hardware
wallet, type the words only on the device itself, never on a phone or computer. Add the wallet passphrase, if section
4 lists one, and move the funds to a wallet of your own. Never type the words or the password into a website or a
chat.

## 6. Watch out

- No support person, exchange, lawyer or "recovery service" ever needs the words or the password. Anyone who asks for
  the words or the password wants the funds.
- If several tags are listed, all of the tags hold the same seed: one tag is enough.
- If touching a tag makes a phone open a website, an app or a store, someone changed that tag: don't open the website
  or app, and use another tag if there is one.
- If the password doesn't work, check every character (capitals, spaces) against the written copy, and try the other
  copy. Nothing can open a tag without the password.

Filled in on (date): ____________ by: ____________________
