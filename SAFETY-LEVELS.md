<!-- SPDX-License-Identifier: GPL-3.0-or-later -->
<!-- Copyright (C) 2026 zivke -->

# How careful to be: four levels

*Pick a level, print this page, and tick off your level's list. SeedTag has the same levels: set the **Safety advice
level** slider in *Before you start* on SeedTag's start page (SeedTag starts at Basic every time), and the checklist,
the password step and the *Next steps* after writing follow the level you set.*

**The levels are advice, nothing more.** SeedTag encrypts, writes and checks the backup exactly the same way at every
level, and never blocks anything: what keeps your seed safe is what you do from the list. In the app the slider runs
from a red **No advice**, which turns the advice off altogether, through yellow (Basic) and green to blue (Maximum).

Each level includes everything from the levels below it, except two things a higher level does differently: from
**Paranoid** on, you make your own passphrase instead of the generated one, and you make the tag read-only for good
instead of keeping the protection against changes SeedTag gives every suitable tag. The red warnings about live
problems (not offline, debugging on, another app's overlay, other apps with accessibility access) show at every level:
a level never hides those.

| Level | Following the level guards against | Assumes |
|---|---|---|
| **1. Basic** (the app's default) | A lost or found tag, a tag someone rewrote, a forgotten password, a dead phone | Your phone and the SeedTag app are trustworthy |
| **2. Careful** | Also: snooping apps on your phone, people around you | The app is genuine |
| **3. Paranoid** | Also: a fake or tampered SeedTag build, data hidden on the tag, a radio receiver nearby picking up the password that protects the tag | Your computer can be kept offline |
| **4. Maximum** | Also: losing a whole place (fire, flood), the app or Android disappearing, mistakes noticed only years later | You'll rehearse the recovery |

## At a glance

| | 1 | 2 | 3 | 4 |
|---|:-:|:-:|:-:|:-:|
| **Before you start** | | | | |
| Install the official release | ✓ | ✓ | ✓ | ✓ |
| Check the APK's signing certificate | | ✓ | ✓ | ✓ |
| Build SeedTag yourself, or compare the APK's SHA-256 with the release's CI build | | | ✓ | ✓ |
| Airplane mode on, Wi-Fi and Bluetooth off | ✓ | ✓ | ✓ | ✓ |
| A private place: nobody watching, no cameras | | ✓ | ✓ | ✓ |
| Accessibility apps and screen overlays you don't need turned off | | ✓ | ✓ | ✓ |
| A factory-reset spare phone with nothing else installed | | | ✓ | ✓ |
| …which never goes online again | | | | ✓ |
| Restart the phone afterwards | | ✓ | ✓ | ✓ |
| **Password** | | | | |
| The generated 7-word passphrase | ✓ | ✓ | | |
| Your own 7-word passphrase, chosen with coins or dice | | | ✓ | ✓ |
| Two written copies, never kept with a tag | ✓ | ✓ | ✓ | ✓ |
| The two copies in different places | | | ✓ | ✓ |
| **The tag** | | | | |
| An NTAG213 or NTAG215 | ✓ | ✓ | ✓ | ✓ |
| An original NXP chip, not a copy from another maker | | | ✓ | ✓ |
| Protected against changes, which can be undone (SeedTag switches the protection on while backing up) | ✓ | ✓ | | |
| **Make tag read-only** (permanent; replaces the protection against changes) | | | ✓ | ✓ |
| A second tag (**Write a copy to another tag**) | | ✓ | ✓ | ✓ |
| Three tags, in three places | | | | ✓ |
| **Checking** | | | | |
| Checked right after writing (SeedTag asks for the tag again; the password was typed from your written copy) | ✓ | ✓ | ✓ | ✓ |
| Show the words once and compare the words with your written seed | | ✓ | ✓ | ✓ |
| The tag check code on the tag's label; the tag check code and the seed ID on the heir sheet | | ✓ | ✓ | ✓ |
| `seedtag.py verify` on an offline computer | | | ✓ | ✓ |
| A memory dump of the tag, checked with `seedtag.py check` | | | ✓ | ✓ |
| **Storing** | | | | |
| A copy of the seed on metal or paper, kept away from the tags | ✓ | ✓ | ✓ | ✓ |
| Tags in a metal box or shielding sleeve, never carried around | | ✓ | ✓ | ✓ |
| The heir sheet ([HEIR-SHEET.md](HEIR-SHEET.md)) filled in | | ✓ | ✓ | ✓ |
| `seedtag.py` on two media, the file's SHA-256 on the heir sheet | | | ✓ | ✓ |
| **Later** | | | | |
| Check every tag every year | | | ✓ | ✓ |
| A full recovery drill on an offline computer | | | | ✓ |

## 1. Basic

- [ ] SeedTag installed from the official release page, not from a link someone sent you.
- [ ] Airplane mode on; Wi-Fi and Bluetooth off (both can be on even in airplane mode); NFC on.
- [ ] Back up with the **generated 7-word passphrase**. Write the passphrase down twice, labelled "SeedTag password",
      and keep both copies away from the tag.
- [ ] An NTAG213 or NTAG215 tag.
- [ ] The password typed again from your written copy when SeedTag asks (*Repeat password*), so what you wrote
      down is checked too.
- [ ] The tag checked and protected against changes: SeedTag does both after writing the backup, with two more taps.
      Nothing else to check by hand.
- [ ] A copy of the seed itself on metal or paper, kept somewhere other than the tag. Optional, at any level: disguise
      that copy with Seedcoy, under another password than the tags' (README, *Hiding the seed's own copy: Seedcoy*).

## 2. Careful

Everything in **Basic**, plus:

- [ ] The APK's signing certificate checked on a computer: `apksigner verify --print-certs seedtag.apk` shows the
      SHA-256 in the README, *Signing a release*.
- [ ] A private place: nobody, and no camera, can see the screen.
- [ ] Accessibility apps, screen dimmers, blue-light filters and chat bubbles you don't need turned off.
- [ ] **Show the seed phrase on a tag** once, and every word compared with your written seed.
- [ ] The tag check code written on the tag's label; the tag check code and the seed ID on the heir sheet.
- [ ] A second tag: **Write a copy to another tag**, kept somewhere else.
- [ ] The tags in a metal box or shielding sleeve, not carried around.
- [ ] The [heir sheet](HEIR-SHEET.md) filled in.
- [ ] Afterwards: **Close SeedTag**, then restart the phone before going back online.

## 3. Paranoid

Everything in **Careful**, plus, and with two changes:

- [ ] SeedTag built yourself from the release tag, or the APK's SHA-256 compared with the one from the release's CI
      build (README, *Build integrity*).
- [ ] A factory-reset spare phone, with nothing else installed, used only for SeedTag.
- [ ] **Instead of the generated passphrase:** your own 7 words, chosen with coins or dice (below). A passphrase the
      app generates is only as trustworthy as the app. Make your 7 words **before** you start the backup, with the
      word list printed beforehand: the app asks for the password only after the seed, and clears everything after a
      few idle minutes.
- [ ] The two written copies of the password in two different places.
- [ ] An original NXP chip: SeedTag says *This isn't an original chip* when scanning a chip from another maker (with
      **Show technical details** on, **Check a tag** says *Chip: NTAG213*, 215 or 216, not *lookalike*).
- [ ] `python3 -I -S seedtag.py verify` on an offline computer, with the tag's text: *OK (derived)* (salt and nonce
      *worked out from the seed and password*), the same seed ID, and the text exactly as SeedTag writes it.
- [ ] A full memory dump of the tag (NFC Tools: **OTHER › Read memory**, then **Export .nfc**; README, *Recovering on
      a computer*), taken with airplane mode on, and `seedtag.py check` on the export says nothing else is on the tag.
      Delete the export from the phone before the phone goes online.
- [ ] **Instead of the protection against changes:** **Make tag read-only** in **Check a tag**, after all of the
      above. Read-only is permanent, freezes the tag's settings, and needs no password that a radio receiver nearby
      could pick up.
- [ ] `seedtag.py` kept on two media (a printout, a USB stick), the file's SHA-256 on the heir sheet.
- [ ] Every tag checked again every year (**Check a tag**).

## 4. Maximum

Everything in **Paranoid**, plus:

- [ ] The spare phone never goes online again: the phone stays in a drawer, offline, for the yearly check.
- [ ] Three tags, in three different places.
- [ ] A full recovery drill: on an offline computer, `python3 -I -S seedtag.py decrypt --builtin` with a tag's text
      and your written password gives the words of your written seed. Then close the terminal window.

## Making your own passphrase with coins or dice

For each of the 7 words:

1. Toss a coin 11 times (or roll a die 11 times: even counts as heads). Write down H or T each time.
2. Add up the values of the heads: the 1st toss is worth 1024, then 512, 256, 128, 64, 32, 16, 8, 4, 2 and the 11th
   is worth 1. You get a number from 0 to 2047.
3. Add 1 and look up that line of the BIP39 English word list: the official one (`english.txt` in the bitcoin/bips
   repository), or `core/src/main/resources/rs/zivke/seedtag/core/bip39-english.txt` in SeedTag's source. Any text
   editor shows line numbers.

If a word comes up twice, toss again for that word. Write the 7 words in lower case, with one space between words: the
result is your password. Your password has about 77 bits, as much as the generated passphrase, and no app had a hand
in the choice. On the Paranoid and Maximum levels SeedTag rates a password of BIP39 words this way; at the lower
levels SeedTag assumes you picked the words yourself, which is far weaker.
