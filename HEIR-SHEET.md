<!-- SPDX-License-Identifier: GPL-3.0-or-later -->
<!-- Copyright (C) 2026 zivke -->

# SeedTag: for whoever has to recover this

*Print this page and fill it in by hand. It holds no secret: **never write the password or the seed's words on
it.** It does say where the pieces are, so keep it where your heirs will find it and strangers won't (with your
will, or with someone you trust).*

## 1. What this is

One or more small NFC tags (a key fob, card or sticker) labelled ________________________ each hold the **seed
phrase of a cryptocurrency wallet**, encrypted with a password. The tag alone, or the password alone, gives
nothing. **With a tag and its password together, anyone can take the wallet's funds**, so keep both safe and
never give them to anyone who offers to "help".

The tags were written with SeedTag, a free Android app (github.com/zivke/seedtag). They can be opened with that
app on any NFC Android phone, or with `seedtag.py`, a small program for any computer with Python 3.

## 2. Where the pieces are

| Piece | Where |
|---|---|
| Tag 1 | |
| Tag 2 | |
| The password, written down (copy 1) | |
| The password, written down (copy 2) | |
| The seed's words on paper or metal, if kept | |
| `seedtag.py` (printed or on a USB stick) | |
| The app, `seedtag.apk`, with `seedtag.apk.sha256` (on the same USB stick) | |

## 3. How to check you have the right things (none of this is secret)

| | |
|---|---|
| Number of words in the seed | ☐ 12 ☐ 15 ☐ 18 ☐ 21 ☐ 24 |
| Seed ID (shown after decrypting) | ____________ |
| Tag check code of tag 1 / tag 2 (shown after decrypting, and by *Erase a tag* without the password) | ____-____ / ____-____ |
| SHA-256 of the `seedtag.py` kept with this | ________________________________________________________________ |
| SeedTag's release certificate (what `seedtag.py apk-cert` must show) | `29370bf9dc6a272f18b3fbac01837c262bcec4035de162dad4fc5175291ae82c` |

The app shows both only from the safety level *Careful* up, or with **Show technical details** on (both on its start
page): turn one on before you check. If the seed ID shown after decrypting is the one above, it's the right seed. If a tag check code differs, the tag's
text was copied with a mistake.

## 4. The wallet

| | |
|---|---|
| Wallet app or device | |
| Coins or networks held | |
| Account type or derivation path, if not the wallet's default | |
| Wallet passphrase (a "25th word", set in the wallet, not SeedTag's password) | ☐ none ☐ yes, kept at: __________ |

Without that wallet passphrase, if there is one, the wallet opens **empty**. It isn't on the tag.

## 5. How to recover

Do this somewhere private, with no cameras, ideally on a device that's offline.

**With a phone:** install SeedTag from the `seedtag.apk` kept with `seedtag.py`, or from github.com/zivke/seedtag,
never from an app store (SeedTag isn't in any) or a link someone sends you. Before installing it, on a computer:
`python3 -I -S seedtag.py apk-cert seedtag.apk` must say *OK* and show the certificate above. Then tap **Show the
seed phrase on a tag**, type the password, hold the tag to the back of the phone, and the words are shown.
SeedTag never opens by itself when a tag touches the phone: if an app opens by itself, it isn't SeedTag, so never
type the password into it.

**With a computer:**

1. Install Python 3 (python.org). Copy `seedtag.py` from the USB stick or type it from the printout. Check it:
   `sha256sum seedtag.py` (on Windows: `certutil -hashfile seedtag.py SHA256`) must print the SHA-256 in
   section 3.
2. Read the tag's text with any NFC reader app on a phone (for example NFC Tools: *Read*, then the record's text,
   a long string of letters and digits). Save it, unchanged, into a file `tag.txt` and move that to the computer.
3. Check it, without showing the words: `python3 -I -S seedtag.py verify tag.txt` (on Windows `py` instead of
   `python3`). It prints the tag check code first, then asks for the password, then prints OK and the seed ID.
4. Show the words: `python3 -I -S seedtag.py decrypt tag.txt`. When you've written them down, close the terminal
   window: until then anyone at the computer can scroll back to them.

**Then:** type the words into the wallet named in section 4 (a fresh install), add the wallet passphrase if there
is one, and move the funds to a wallet of your own. Write nothing of this into a website or a chat.

## 6. Watch out

- No support person, exchange, lawyer or "recovery service" ever needs the words or the password. Anyone who asks
  for them wants the funds.
- If several tags are listed, they all hold the same seed: one is enough.
- If touching a tag makes a phone open a website, an app or a store, someone changed that tag: don't open it, and
  use another tag if there is one.
- If the password doesn't work, check every character (capitals, spaces) against the written copy, and try the
  other copy. Nothing can open a tag without its password.

Filled in on (date): ____________ by: ____________________
