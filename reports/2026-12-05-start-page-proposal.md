# Start page, plain language and technical details

- **Date:** 2026-12-05
- **Branch:** `start-page`
- **Status:** implemented on `start-page` (merged into `develop`, `acd72fc`), amended with the owner's decisions of
  2026-12-05. Deviations: Back up's last tap does the fresh read and the protection in one tap (with reconnects), not
  two; tag messages are plain text with a technical `detail`, not typed reasons. Device rows 7.123-7.155.

## Goal

SeedTag for people who don't understand Bitcoin and don't want to: a start page that explains once what everyone
needs to know, four tasks that each say only what that task needs, and a Basic path that reads like any installer
(next, next, done). Everything an expert wants stays available, behind **Show technical details**. Nothing about the
backup's format, its encryption or the checks on what's written changes.

Today: about 9,800 words of text; the *Before you start* checklist repeated on Back up, Verify and Restore; NDEF,
NTAG21x, BIP39, lookalike, capability container and `seedtag.py` all over the text a beginner reads; four tabs and no
place to start.

## Owner's decisions (2026-12-05)

1. **Home plus one task at a time**; the tabs go.
2. **Basic is the default level.**
3. **Task names:** *Back up my seed phrase*, *Check a tag*, *Show the seed phrase on a tag*, *Erase a tag*.
4. **Show technical details is off at every start, at every level**; only the user switches it on.
5. **Protection against changes (the write password) is on by default**: Back up sets it on every tag that can take
   it. Switching it off is for technical users only (with technical details on).
6. **Removing that protection is automatic** whenever an action needs it (erasing, replacing the backup, making the tag
   read-only); there is no manual step for it outside technical details.
7. **A stranger's password lock is mentioned only when the user switched protection off on purpose.**
8. **Back up checks its own work**: after writing, the app asks for one more tap and verifies the tag itself. The user
   never has to go to *Check a tag* after a backup.
9. Wording: "keep your password and your tag in different places" (today's "apart from the tag" can be read as
   "except the tag").
10. **Protection is essential on every tag that can remotely take it**, copies of NXP's chips included. Every user
    is told when a tag isn't an original chip and that protecting it may ruin it. Anyone may then leave it
    unprotected, but only after reading what that means and choosing *I understand, leave it unprotected*.
11. Every phase in its own commit, as much as possible without the owner; the owner tests everything at the end.

## 1. Structure

Home is new; the four tabs go. Opening SeedTag shows Home; a task opens full screen with its name in the header and
**←** back to Home. Going Home from a task with words or a password entered asks first (as switching tabs does now),
then clears everything.

```
 SeedTag                                     ⓘ  ✕
 ┌──────────────────────────────────────────────┐
 │ [any live red warning: overlay, debugging,   │   always first, at every level
 │  accessibility app, NFC off]                 │
 └──────────────────────────────────────────────┘
  Keep your seed phrase safe on an NFC tag,
  locked with a password only you know.

  ✓ No internet: SeedTag can't go online at all
  ✓ Nothing saved: everything is cleared when you leave
  ● Airplane mode: on / off (live)

  What do you want to do?
  ┌────────────────────────────────────────────┐
  │ Back up my seed phrase                   › │
  │ Check a tag                              › │
  │ Show the seed phrase on a tag            › │
  └────────────────────────────────────────────┘
    Erase a tag                              ›     set apart: it destroys

  How careful do you want to be?   [ Basic | Careful | Paranoid | Maximum ]
  One line on what this level means.

  Before you start            (this level's checklist, moved here)

  Find where to hold the tag  (the NFC-spot finder, live while open)

  Show technical details      [ off ]
  About · Licences · No warranty
```

- The question comes before the advice, so a returning user doesn't scroll; the level and checklist follow right
  under it. Nothing blocks a task.
- The NFC-spot finder lives on Home. Inside a task, *Where do I hold the tag?* opens it as a sheet without leaving.
- Home holds no secrets. Reader mode stays on; a tag held on Home with the finder closed is ignored.

## 2. What stays in a task

| Moves to Home | Stays in the task |
|---|---|
| Offline, private place, spare phone, accessibility apps | The step's instruction, one or two sentences |
| Nothing is kept, closing SeedTag, the disclaimer, where to hold the tag | The result in plain words |
| Which SeedTag to trust (official release, checking the app) | Warnings about this tag (not empty, read-only, changed by another app) |
| The level picker | Done's next steps for the level |

Live warnings (an overlay, debugging, an accessibility app, NFC off) stay as banners inside tasks too.

## 3. Three layers of text

1. **What to do or what happened**: always shown, plain.
2. **Why**: plain, behind **Learn more**.
3. **Technical**: only with **Show technical details** on, inline in a quiet *Technical* box (chip, NDEF, TLVs,
   Argon2id/AES-GCM, the tag check code, raw-memory checks, `seedtag.py` commands, the write password's details).

Result facts follow the layers. At Basic, a check says "✓ Your password opens this tag, and your seed phrase on it is
complete. ✓ Protected against changes." Seed ID and tag check code show from Careful up (those levels have you write
them down); chip, capacity, data format and the protection's details are technical.

The switch is off at every start and at every level. Neither it nor the level is saved: Home promises "nothing saved",
and the app stores nothing today.

Tag-I/O messages become typed reasons, each with plain and technical text (the "typed reasons" of B46), instead of
sentences built in `TagIo.kt`.

## 4. Back up at Basic

1. **Check your tag**: "Hold your tag to the back of the phone." Then "This tag works" or "Use another tag".
2. **Type your seed phrase** (the word keypad).
3. **Check the words**: "Compare each word with your paper." Kept: it catches a wrong word the checksum misses.
4. **Your password**: the generated 7 words. "Write it down twice. Keep the password and the tag in different
   places." Then typed again from the paper (as now), which checks the written copy.
5. **Write**: hold the tag. The backup is written, read back and compared, and the protection's password is stored.
6. **Check**: "Tap the tag once more to check it." A fresh read: the tag holds exactly what was written, the password
   opens it and gives back the words you entered, and the protection is switched on and checked (writes refused,
   reading open). Then **Done ✓**.
7. **Done**: what to do next for the level; a second tag (**Write a copy to another tag**, protected the same way) as
   an option. No "go to Check a tag".

Higher levels add their steps in the same voice.

## 5. Protection against changes by default

**What the tag gets.** Its NFC Forum data stays readable by any phone, as now; writing, erasing and making it read-only
need the protection's password, which is worked out from the backup's password (as Protect does today, `TagKey`).

**Which tags.** Genuine NXP NTAG213/215/216 (what Basic recommends): always, without a question. A chip that answers
like an NTAG21x but isn't NXP's: before the backup is written, every user gets *This isn't an original chip*: protecting
it is what keeps the backup from being changed or erased, but on a copy it may ruin the tag. **Protect it** (the main
button) or **I understand, leave it unprotected**, which first shows what that means (anyone with a phone can change or
erase the backup, or put their own password on the tag so you can't change it any more; it can still be read). A tag
that can't take a write password at all (other chips, Type 4/5, MIFARE Classic): the backup is written as now, and the
plain text says "This tag can't be protected against changes. It works; keep it somewhere safe." MIFARE Ultralight C
(3DES key, `TagKey.ultralightCKey`) joins when B17's follow-up is done on a real tag.

**Taps.** Protect's three sessions today exist so each step is on the tag before the next relies on it (`ProtectStage`):
store the password, switch it on only once the chip accepts it, then check in a fresh session. In Back up:

- tap 2 (Write): write, read back, compare, store the password (switched off);
- tap 3 (Check): fresh read and compare, the chip accepts the password, switch it on, then reconnect and check that
  writes are refused. Whether a reconnect without lifting the tag starts a fresh session on the chip (so the refusal
  test means something) has to be tried on the phone; if not, the check asks for a fourth tap only then.

An interrupted tap 3 leaves the tag readable and the backup intact; the next tap finishes it (the existing
`ProtectUnchecked` handling). A chip that accepts writes without the password is switched off again and said plainly
(`NotEnforced`).

**Removing it, automatically.** Every action that writes to a protected tag authenticates first and does what it
needs:

- **Erase**: a protected tag needs the backup's password (the protection's password comes from it), so *Erase without
  checking* goes for protected tags; Erase asks for the password, checks it, then erases and leaves the tag
  unprotected and empty, ready to reuse.
- **Back up over an old backup**: the old backup's password is needed to replace it.
- **Make tag read-only** (Paranoid and Maximum): from *Check a tag*, after the password: protection off, then read-only
  with its settings frozen, in one confirmed action.
- **Copy to another tag**: the copy is protected like the original.

**The consequence to say plainly:** a protected tag whose password is lost can't be erased or reused by SeedTag (its
backup can't be opened either). The plain text on the password step and in Erase says so; the tag can only be
destroyed.

**Leaving it off** is for anyone who chooses it on purpose: on a copy chip through the question above, and with
technical details on, a switch on the Write step (*Protect the tag against changes*, on by default) that asks the same
*I understand, leave it unprotected*; *Remove protection* in Check a tag (technical). Only a tag left unprotected on
purpose gets the text that anyone could put their own password on it (the "stranger's lock"), with making it read-only
as the way out.

## 6. Plain language

Glossary (plain layer):

| Instead of | Say |
|---|---|
| mnemonic, BIP39 phrase | seed phrase, then "your words" |
| NDEF data | data on the tag |
| write password, Protect from writes | protection against changes, protected |
| read-only | can't be changed any more |
| lookalike | (technical layer only) |
| BIP39 word | a word from the list your wallet uses |

Sentences of about 20 words at most, one idea each, "you" and the imperative; buttons are verbs that say the outcome.
"Lock" stays reserved for a stranger's password (CLAUDE.md).

`tools/check-plain.py` (in `make check`) fails on banned terms in the plain layer (NDEF, NTAG, TLV, BIP39, Base64,
Argon2id, AES, UID, APK, `seedtag.py`, entropy, checksum, lookalike, …); the technical layer may use them.

## 7. Security review

- The backup's format, encryption and write checks don't change. Basic changes words, not protection, and adds one
  (protection on by default).
- "No internet" stays exact: SeedTag can't go online; the phone may be. The live airplane-mode line and the offline
  advice stay.
- Warnings against a malicious build (*This tag isn't exactly as SeedTag writes it*, only the official app) stay in the
  plain layer at every level; only their explanation moves.
- Tasks keep the idle timer and *Still there?*, `FLAG_SECURE`, clearing on leave, and the overlay and accessibility
  guards.
- Protection by default narrows what a stranger with a phone can do to a tag (rewrite, erase, lock) without changing
  who can read it. Its password goes to the tag unencrypted on every authentication, as today; a technical note says
  so.
- Erase is set apart on Home and stays behind its confirmations.

## 8. Phases

One commit each on `start-page`, with `make test`, `make check` and `make build-test`; device rows ⬜ in the test
plan with each.

1. Navigation: Home, task pages, Back, the finder on Home and as a sheet. Text moved, not rewritten. *(device)*
2. General text to Home, stripped from the tasks; Basic as default level.
3. Back up protects and checks itself: tap 3, protection by default, Done without "go to Check a tag"; automatic
   removal in Erase, overwrite and read-only; the technical switch. `TagFlow` and `TagFlowTest` first. *(device)*
4. The three-layer text model: **Show technical details**, fact filtering, typed reasons for tag messages.
5. Plain-language rewrite, level by level, with `check-plain.py`. *(device)*
6. Docs: README, `SAFETY-LEVELS.md` (Basic, protection for every level, no manual check after a backup), changelog,
   test plan.
