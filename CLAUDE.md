# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## What this is

Android app **SeedTag** (`rs.zivke.seedtag`). It stores a password-encrypted
BIP39 seed phrase on an NFC tag and reads it back:

The app opens on a start page (`HomeScreen.kt`: the promises, the four tasks, the safety level and its checklist, the
NFC-spot finder, **Show technical details**); each task opens full screen, with ← back to it.

- **Back up my seed phrase** (`Screen.Backup`): the tag is scanned first (size, read-only, blank, existing
  data, another maker's chip; nothing written), then the words are entered with the app's own keypad, checked
  (wordlist + checksum), turned into raw entropy, encrypted and written to the
  tag as one NDEF Text record. The blob is decrypted once before writing, and
  every write is read back and compared. One more tap (`TagRequest.Finish`) reads it again, zeroes the old data
  after it and protects the tag against changes (the write password: on by default for every tag that can take
  it; off only with technical details on, behind a question; a chip that isn't NXP's asks first, *This isn't an
  original chip*); the tap after that tests the protection. So nobody has to check the tag by hand afterwards.
- **Check a tag** (`Screen.Verify`): decrypt and show only ✓ plus the seed ID, never the words.
- **Show the seed phrase on a tag** (`Screen.Restore`): decrypt and show the words.
- **Erase a tag** (`Screen.Erase`).
- **Make tag read-only**: permanently, behind a confirmation. ("Lock" in the UI and docs means only a password
  lock someone else could set; the datasheet's lock bits and bytes keep their names.)
- The protection against changes comes off by itself (`switchOff` in `TagIo.kt`, with the backup's tag secret)
  whenever erasing, writing over a protected backup or making the tag read-only needs it.

`tools/seedtag.py` is the desktop counterpart: it must stay able to encrypt and
decrypt exactly what the app writes, so a backup survives the app.

`minSdk` 26, `targetSdk` 36, `compileSdk` 37 (AGP 9.5, Gradle 9.9, Kotlin 2.4). Tested hardware: NXP NTAG21x,
the NTAG213 (137 bytes of NDEF space, which a 24-word blob of 104 Base64 chars fits) and the NTAG215, plus two
NTAG213 lookalikes (Shanghai Feiju, UID 53; Shanghai Fudan FM11NT021, UID 1D). (The NTAG213 was long taken for a
MIFARE Ultralight C; a memory dump on 2026-11-21 showed what it is. No Ultralight C or NTAG216 has been tested.)

## Build & run

JDK, Android SDK, Gradle cache and adb are already set up in the devcontainer.
The release signing key is deliberately **not** in it: release APKs are built
unsigned and the user signs them on another machine with `tools/sign-release.sh`.
Never install, regenerate or read a signing key, and don't bring one into the
container. Everything goes through the `Makefile` (`make help` lists targets).

- `make test`: `:core:test` (JUnit, plain JVM) and `tools/test_seedtag.py`
  against the same vector files. No device, no Android classes. `make test-cross`:
  random backups sealed by `seedtag.py` and opened by the core (`CrossTest`), and back.
- `make debug`: `seedtag-debug.apk`, Android debug key.
- `make build`: unsigned release `seedtag-unsigned.apk` (R8 on), always a clean
  build, as in CI.
  `make build-test`: the same, signed with the debug key
  (`seedtag-release-test.apk`), to try the R8 output on the phone.
- Every build finishes with `tools/check-apk.sh`, which verifies the signature
  (skipped with `--unsigned`), prints the APK's SHA-256 and **fails if the APK
  requests any permission except NFC, `HIDE_OVERLAY_WINDOWS` and `VIBRATE`**
  (overlay hiding on Android 12+, and the NFC-spot finder's buzz; neither
  gives access to anything). It also fails a release APK that is debuggable,
  test-only, allows backups, or declares a component outside its allowlist
  (`--debug` for debug builds), and any APK with an Application class, another
  process, an intent filter but the launcher's, an activity that isn't `singleTask` with an empty `taskAffinity`, `<queries>`, a lower min/target
  SDK, cleartext traffic or an unknown native library. `make` checks the
  verification metadata's `<configuration>` block before every Gradle build
  (`check-deps.py --config`).
- `tools/sign-release.sh (--expect <sha256> | --no-expect) [--run-commit <address>] [--no-verify-tag] [--no-remote-check] [--remote <name>] <keystore>`
  runs outside the container, in the release clone at the release tag: refuses an
  unsigned APK that doesn't match the independent build (`--expect`, the
  SHA-256 from the GitHub Actions run of the tag), a clone with uncommitted
  changes, a HEAD that isn't the tag `v<versionName>` signed with the key in
  the clone's `user.signingkey` (by fingerprint), a tag that differs on
  `origin`, a CI run of another commit (`--run-commit`, the address from the run page's header), and an APK whose recorded commit isn't HEAD. It signs `seedtag-unsigned.apk` into
  `seedtag.apk`, refuses any certificate but the one in
  `tools/release-cert.sha256`, and writes `seedtag.apk.sha256`.
  `tools/release-tag.sh [--dry-run] [--commit <rev>] [--remote <name>] [--bootstrap <vX.Y.Z | commit>]` also
  runs on the host, in the release clone checked out at the last signed release
  tag: checks the clone and the signing setup, fetches only `main` (never tags),
  shows the review since the newest release tag signed with the release key
  (commits, changelog, everything but app source and docs, the whole diff),
  then asks before creating the signed tag, verifying it and pushing only the
  tag. It treats everything on GitHub as untrusted input.
  The release build is reproducible; keep it that way (no timestamps, paths or
  other machine-specific data in the APK). `make install` / `make run` install that
  signed `seedtag.apk`; they never build or sign.
- `make connect DEVICE_IP=… [ADB_PORT=…]`, `make run-test` / `make run-debug`, `make logcat`,
  `make stop`, `make uninstall`, `make clean`, `make format`, `make check` (`make test`, +
  `make lint`, + Android's lint, + `make check-workflows`: the workflows parse, declare
  `permissions` and pin every action by commit SHA; there's no way to run them in the container).

There is no emulator and no instrumented tests: NFC needs a real phone and a
real tag. Anything beyond `make test` and a successful build has to be checked
on the device by the user. Say so rather than claiming a change works.

## Architecture

Two Gradle modules plus the Python tool:

- **`core/`**: pure Kotlin/JVM, no Android imports, Bouncy Castle only.
  - `Bip39.kt`: wordlist (resource `bip39-english.txt`, the official list,
    SHA-256 `2f5eed53…dbda`), words ↔ entropy, checksum, `suggest(prefix)`, `typedOut` (a word that needs no tap).
  - `SeedBox.kt`: the blob format (below), `seal` / `open`, Base64, `fingerprint`.
    `openForgiving` retries a wrong password with spaces collapsed, then
    lower-cased (`passwordVariants`); `seedtag.py` has the same rules, checked
    against `password-variants.tsv`. Only the typed password changes, never
    the format. `openForgiving(…, withTagSecret = true)` also returns the
    tag's write-password secret, from the key that matched.
  - `TagKey.kt`: the tag's write password, HMAC-SHA256 of the blob's AES key
    (`FORMAT.md` section 6): NTAG PWD / PACK and the Ultralight C 3DES key;
    `seedtag.py tag-key` derives the same, checked against `tag-key-vectors.tsv`.
    Never change it in place. `UltralightCAuth.kt`: the reader's side of the
    Ultralight C 3DES handshake, no I/O, tested against the MF0ICU2 example.
  - `Ntag.kt`: the chips SeedTag can give a write password: NTAG213/215/216 and NTAG21x lookalikes with
    their layout, from any maker, recognised by READs alone (`NtagIdentity.byLayout`: capability container
    size, BDh on the dynamic lock page, where READ wraps to page 0; one extra page allowed, as on the
    Fudan FM11NT021). GET_VERSION, asked last, only decides `genuine` (NXP's code in both the UID and the
    reply); lookalikes aren't officially supported and the UI never names their maker or model.
    `NtagConfig`: CFG0/CFG1 as read, protection state, the values SeedTag writes. `NtagLock`: how far
    Make tag read-only got (settings frozen with CFGLCK, the datasheet's dynamic lock bytes on the chip's own
    page, CC 0Fh, static lock bytes, in that order), from READs; lock bits only add up, so a cut-short Make tag
    read-only is finished by writing what's missing.
  - `Passphrase.kt`: 7-word generator from the BIP39 list, rough strength estimate.
  - `SafetyLevel.kt`: the four safety advice levels (`SafetyLevel`, Basic by default, never stored) and their steps
    (`SafetyStep`), in the order of `SAFETY-LEVELS.md`'s table, which `SafetyLevelTest` reads: change both together.
  - `KeyboardLayout.kt`: the password keyboard's rows and every character it types; `seedtag.py encrypt` has
    the same rows and warns about a password the app can't type, both checked against `keyboard-chars.tsv`.
  - `WordEntry.kt`: Back up's word keypad: words, the letters being typed (a `SecretChars`), one word typed again.
  - `SecretChars.kt`: zeroable, in-place password buffer.
  - `Marks.kt`: the `**tap**` / `*read*` marks in the app's text (Conventions), `escape`.
  - `NdefText.kt`: Text-record payload decode (encode is `NdefRecord.createTextRecord`), and how a
    payload differs from SeedTag's own (`differences`, shown by Verify and Restore).
  - `Type2Tlv.kt`: NDEF TLV length in a Type 2 tag's raw data area, to double-check
    a tag every NDEF read called empty before writing to it without asking; and where
    the free bytes after the terminator start (`freeAfterTerminator`), which Back up zeroes.
  - `TagModel.kt`: what the app asks of a tag and what comes back (`TagRequest`,
    `TagResult`, `TagCheck`, `EraseCheck`, …), and the pure parts of tag I/O:
    `OverwriteTarget.matches`, `TagUid` (every scan after a write or a read is bound to that tag's UID; random
    08h UIDs aren't), `EraseFiller`, `TagContent.of`, and `Type2Memory`: the
    raw READ / WRITE commands, `wrapPage`, and `freePages` (what Back up and Erase zero).
  - `TagFlow.kt`: the tag flow as an immutable state machine (`TagFlow`): which
    scan waits for a tag, what earlier scans found, and what each result does.
    Each call returns the next state and `TagEffect`s (buzz, a `TagNotice`
    dialog, decrypt, Done, Erase reset) that the view model carries out.
    Back up's write arms the last taps (`Finish`, with a `Guard`: the tag secret and whether the chip is another
    maker's): `BackupSwitchedOn`, `ProbeTaken` (the test again) and `BackupChecked`, which carries a `Guarded`
    (protected, untested, declined, not possible, …); copies get the same, and always end in one `CopyWritten`.
    `TagFlowTest` drives it with fake taps. Change tag-flow behaviour here, with a test.
  - `ChipCheck.kt`: which chip a tag is, for every scan, over `ChipReader` (`Type2Raw` again): only refusals
    (`ChipRefused`), repeated, say something about a chip; a tag that didn't answer is `Unsure` ("hold it still"). A
    serial number that isn't NXP's is a lookalike without asking. `ChipCheckTest` loses and damages commands.
  - `Protector.kt`: one tap of protecting a tag or testing that (PWD, PACK, CFG0/CFG1, the test writes), over the
    `ChipLink` interface, which `TagIo.kt`'s `Type2Raw` implements. A tap that writes settings never tests, since a chip
    applies AUTH0 only after it left the field. `ProtectorTest` runs it on simulated chips, torn at every write.
  - `BackAction.kt`: what system Back does.
  - `Errors.kt`: `SeedTagException` subclasses; messages are shown to the user
    and must never contain secrets.
- **`app/`**: Compose, single activity.
  - `MainActivity.kt`: `FLAG_SECURE`, NFC **reader mode** while in the
    foreground (no other app sees the tag), `vm.wipeAll()` in `onStop`.
    Overlay defense: `setHideOverlayWindows` (Android 12+) and
    `dispatchTouchEvent` drops touches flagged `FLAG_WINDOW_IS_OBSCURED`
    (all versions, with a banner). Touches and touch exploration's hover enter/exit
    (`dispatchGenericMotionEvent`) restart the idle timer; an action a service performs never does. Accessibility: Android 14+ marks the window
    `setAccessibilityDataSensitive(YES)` (only accessibility tools see it), and
    every version shows a banner naming non-system apps with accessibility
    access. Dialogs are separate windows and use `GuardDialogWindow()` in `Components.kt`
    for all of this. Airplane mode, Wi-Fi and Bluetooth are read from `Settings.Global` (`WIFI_ON`,
    `BLUETOOTH_ON`: no permission) for the offline advice (`Radios` in `Ui.kt`): the start page, and a banner
    where words or a password are typed or shown.
  - `SeedTagViewModel.kt`: all UI state and flows. Argon2 runs on
    `Dispatchers.Default`. The tag flow is a `TagFlow` in Compose state, changed
    only on the main thread through `apply()`; its pending scan is mirrored in an
    `AtomicReference`, which the reader callback (a binder thread) takes, then posts
    `claimed`, the steps and the result back in order. A failed tag operation
    stays armed so the user can just tap again. `holdsSecrets` is true while
    words, a password or restored words are in memory; `touched()` (every
    `ACTION_DOWN` in `MainActivity`) restarts the idle timer, and
    `idleTimeout()` wipes after `IDLE_WARN_MS` + `IDLE_GRACE_MS`; *Still there?*
    sits on top of the open dialog (`dialog` is that pair), and `wipeAll()` closes
    every question, Erase and Make tag read-only included. `back()` and
    `backStaysInApp` decide what system Back does (`BackAction`) (`Dialog.ConfirmBack` before
    anything is lost). A successful write resets Verify and Restore
    (`readAnother()`). The view model owns every tag secret (`guardSecret`, `unlockSecret`, `eraseSecret`,
    `tagSecret`) and zeroes them (`zero()`: while a scan is in flight, only after its result is handled, so tag I/O
    never derives a password from a half-zeroed array); `apply()` drops `guardSecret` / `unlockSecret` once the flow
    no longer holds them. Every `Confirm…` dialog is a `Dialog.Question`, which `wipeAll()` closes. `showTechnical` and `adviceLevel` (Basic at start) live only in memory.
  - `TagIo.kt`: blocking NFC I/O (check, write + read-back, Back up's last taps (`finish`: a fresh read, zeroing the
    old data Android leaves after the backup on Type 2 tags, then one `Protector` tap), read, make read-only, erase, then the same zeroing and a raw check), returns a `TagResult`, never
    throws. A failure's message is plain; its technical side goes in `Failed.detail`. Raw Type 2 access
    goes through `NfcA` (`Type2Raw`, any chip with SAK 00h), not `MifareUltralight`,
    which Android offers only for NXP UIDs. Never write past the data area: the lock
    and configuration pages follow it (AUTH0 = 00 would lock the tag behind a password).
    The only exceptions are the protection (PWD, PACK, CFG0/CFG1, each read back; switching it on or off) and Make
    tag read-only on an NTAG21x layout (`NtagLock`'s pages, each read back).
  - `ChipTest.kt`: debug builds only (`src/debug`; `src/release` has a stub without commands): the
    NFC-spot page's chip test, one raw command per tap (GET_VERSION, READs, PWD_AUTH with the factory
    password), to see how an unknown chip answers. Nothing is written.
  - `RestartTest.kt`: debug builds only, a stub in release, on the same page: device test DT-11, whether
    `NfcAdapter.ignore` restarts a chip that isn't moved. It writes the factory password and AUTH0 to a spare tag, and
    takes AUTH0 off again.
  - The UI, one file per part, all in one package (helpers other files use are `internal`):
    `Ui.kt` (`SeedTagApp`, the header with ← and ✕, banners, `IdleWatch`, haptics, `LocalTechnical`), `Theme.kt`,
    `HomeScreen.kt` (the start page), `Components.kt` (notices, buttons, facts (`Fact.technical`, shown only with
    technical details), `TechNote`, `StepScreen`, `ScrollHints`, the checklist (`HomeChecklist`), `GuardDialogWindow`),
    `BackUpScreen.kt`, `ReadScreen.kt` (Check a tag and Show the seed phrase, chip facts, the protection section),
    `EraseScreen.kt`, `Keyboards.kt` (the
    word keypad, `SecretField`, the password keyboard), `InfoPages.kt` (the NFC-spot finder,
    About) and `Dialogs.kt` (every dialog, *Ready to scan*). `IdleWatch` keeps the screen on while `holdsSecrets` and shows *Still
    there?* (`Dialog.StillThere`); behind it, both Back questions
    (`Dialog.ConfirmBack`), the Settings and link questions (`Dialog.ConfirmSettings`, `Dialog.ConfirmLink`), the progress dialog (`busy`) and *Ready to scan*
    (`scanPrompt`) the screen is blurred on Android 12+ and covered below; `ScrollHints` adds the bottom/top fades and the ↓ button to a
    `StepScreen` whose content goes on below what's visible.
- **`tools/seedtag.py`**: single file, wordlist embedded, `encrypt` /
  `decrypt` / `verify` / `check`. Python 3.8+; uses `cryptography` (AES-GCM, and
  Argon2id from ≥ 44), with `argon2-cffi` as the Argon2id fallback. Without
  them, decrypt falls back to its built-in plain-Python Argon2id and AES-GCM
  decryption (slow, standard library only); encrypt needs `cryptography`.
  `check` reads a full memory dump (Flipper `.nfc`, as NFC Tools exports it, or NFC Tools'
  plain-text *Read memory* export, pages only) and
  checks every page of an NTAG213/215/216, or a lookalike with their layout (one extra page
  allowed), for anything besides the backup; no crypto, no password.

## Blob format v1 (do not change in place)

```
blob  = 0x01 | salt[16] | nonce[12] | AES-256-GCM(entropy)[len+16]
key   = Argon2id(UTF-8(NFKD(password)), salt, t=3, m=65536 KiB, p=1, v1.3, len=32)
AAD   = 0x01
tag   = one NDEF Text record, lang "en", standard Base64 of blob
```

New blobs get a salt and nonce worked out from the secrets, not random ones (board B5, FORMAT.md section
2): `salt = Argon2id(entropy, "seedtag-v1-salt", same parameters)[:16]`,
`nonce = HMAC-SHA256(key, "seedtag-v1-nonce")[:12]`. A rule for writing v1, no new version byte; `open` reads
them from the blob as before, and `seedtag.py verify` checks them (`derived-vectors.tsv`).

`FORMAT.md` (0BSD) is the full description: the record, what readers forgive,
the vector files, and the envelope v0.4.2 and later use to recognise a backup
without decrypting it (first Text record, standard Base64, 61–200 bytes, first
byte `02`–`0F` = newer SeedTag format). A v2 must keep that envelope. Keep
`FORMAT.md` in step with `SeedBox.kt` and `seedtag.py`.

Existing tags in the field depend on this. Any change to parameters or layout
is a **new version byte**, with `open` still accepting v1, matching changes in
`seedtag.py`, and new rows in the vector files. Generate vectors with
`seedtag.py` (fixed salt/nonce) and check them in both test suites.

## Security rules

- **No network.** The manifest removes `INTERNET` / `ACCESS_NETWORK_STATE`
  with `tools:node="remove"`, and `check-apk.sh` enforces it on every build.
  The only permissions are NFC, `HIDE_OVERLAY_WINDOWS` and `VIBRATE`. Don't add permissions, analytics, crash reporting or anything that phones home.
- Never log, toast, persist or put on the clipboard any seed word, password,
  entropy, key or decrypted output. No `Log.*` with user data at all.
- Screen readers hear what the screen shows and nothing more: a hidden password or word is described by its
  length only, and nothing announced (a live region, `Hero`) ever carries a word, a password or a code, since
  announcements go to every accessibility service.
- Keep `allowBackup="false"` and the data-extraction rules; store nothing on disk.
- Secrets live in `ByteArray` / `CharArray` and are zeroed in `finally`.
  Passwords live in `SecretChars` buffers in the view model, edited in place
  by the keyboard: never turn one into a `String` (`reveal()` is only for
  showing it on screen). Seed words, typed or restored, are the wordlist's own
  `String` objects, not copies; the letters of the word being typed are a
  `SecretChars` buffer too (four letters identify any BIP39 word). `wipeAll()`
  clears all of it.
- The AES key stays in the platform cipher (hardware-accelerated,
  constant-time) even though `SecretKeySpec` copies it; don't swap in a Java
  AES just to be able to zero the key.
- All input uses the app's own keyboards: the word keypad for seed words, the
  full keyboard for passwords. No text fields (`TextField`, `EditText`), so the
  system keyboard can never open; the window also sets `FLAG_ALT_FOCUSABLE_IM`.
- Use throwaway mnemonics in tests and examples (e.g. Trezor vectors), never
  anything that looks like a real seed.

## Conventions

- Keep `core` free of Android imports so `make test` stays a plain JVM test.
  Add a test when BIP39 or crypto behavior changes, in Kotlin and Python.
- Licenses: the app and everything else are `GPL-3.0-or-later` (`LICENSE`); `tools/seedtag.py`,
  `FORMAT.md` and SeedTag's own vector files (`.license` next to each) are `0BSD`, so recovery and
  independent decoders are never in legal doubt: keep it that way. Every source file starts
  with an `SPDX-License-Identifier` line and `Copyright (C) 2026 zivke`; add them to new files. Files that
  can't carry one go in `REUSE.toml`; `tools/check-licenses.py` (in `make check`) fails on any tracked file
  that's in neither. Third-party works and their licences: `THIRD-PARTY.md`, `LICENSES/`, About.
- No new dependencies without asking. Bouncy Castle is the only crypto library.
- Every download is pinned: the wrapper jar (`gradle-wrapper.jar.sha256`, checked by `make`), the
  Gradle distribution (`distributionSha256Sum`), every dependency (`gradle/verification-metadata.xml`),
  and in the Dockerfile the base image digest and the command-line tools SHA-256. After changing a
  dependency, run `make deps-metadata` (records, from an empty Gradle home, and cross-checks the checksums;
  Gradle drops the XML's comment, so put it back) and commit the XML.
  Never hand-edit checksums or turn verification off to get a build through.
- Style is settled by tools: ktlint for Kotlin, shfmt and ShellCheck for shell, ruff for Python (Python 3.8, the
  oldest `seedtag.py` supports). Run `make format` before a commit; `make lint` is part of `make check`. ktlint is pinned
  in `.devcontainer/Dockerfile`, the others in `.devcontainer/lint-tools.txt`. They're in the image's `dev` stage only:
  the release workflow builds with the `build` stage, so none of them runs next to a release APK. Keep it that way.
- A long text is split between words, never inside a `**mark**`, and `// technical` stays on the literal's own line
  (`check-marks.py`, `check-plain.py`).
- Four-space indent for Kotlin, XML, shell and Python (`.editorconfig`).
- The app's text comes in three layers: what to do or what happened (plain, always shown), why (plain, behind
  *Learn more*), and technical (only with **Show technical details** on: `TechNote`, `Fact(technical = true)`,
  `detail =`). `tools/check-plain.py` (in `make check`) fails on NDEF, NTAG21x, BIP39, checksum, Argon2id, AES,
  APK, `seedtag.py`, "lookalike" and the like in the plain layers; a literal only experts see can carry
  `// technical`. Tag models to buy (NTAG213/215/216) are fine.
- Explanations, in the app and in the docs, repeat the name of the thing, option or level instead of a pronoun: "The
  Basic advice guards against …", not "it guards against …"; **Keep the word**, not *Keep it*. A pronoun is fine only
  when its noun is in the same sentence and nothing else could be meant (short scan prompts, say).
- The app's text marks what it names, as the README does: `**Scan tag**` for anything to tap (button, tab, link,
  switch, key, a setting in another app), `*Tag erased*` for anything to read (a title, label or message, a README
  section). `marked()` (`Components.kt`, rules in core `Marks.kt`) shows them semi-bold and italic; never run a
  password, word or tag text through it, and `Marks.escape` anything from elsewhere. `tools/check-marks.py` (in
  `make check`) fails on a name the app doesn't show, a leftover star, or a marked literal in `Text(` without `marked()`.
- For any user-visible change: add an entry under `## [Unreleased]` in
  `changelog.md` (Keep a Changelog) and update `README.md` if behavior or
  setup changed. Don't touch `versionCode` / `versionName` and don't invent a
  version heading: unreleased work is never filed under a version number.
- Versions are semver (`MAJOR.MINOR.PATCH`), chosen only when releasing, from
  what's under `[Unreleased]`: incompatible changes (e.g. older versions can't
  read new tags, a feature removed) bump MAJOR (MINOR while still 0.x); any
  `Added` entry bumps MINOR; only fixes bump PATCH.
- Releasing (only when asked): rename `[Unreleased]` to `[X.Y.Z] - YYYY-MM-DD`,
  bump `versionCode` by 1 and set `versionName` to `X.Y.Z` in
  `app/build.gradle.kts`, commit, and run `make build`. The user pushes `main`
  (VS Code), then, in the separate release clone on the host, runs
  `tools/release-tag.sh` (review, signed tag `vX.Y.Z` with a key that isn't in
  the container or its agents, push), checks the tag's CI run and signs that
  run's `seedtag-unsigned.apk` with `tools/sign-release.sh` (README, "Signing a
  release"; the full checklist is `RELEASING.md`). Never create or push a
  release tag from the container. Keep `RELEASING.md` in step with the scripts.
- Branching: small fixes and changes go on the current branch; new features
  and bigger or more significant changes get a separate branch.
- Never commit `*.p12` / `*.jks` / `*.keystore`, `.env` or an APK (`.gitignore`
  covers them).
