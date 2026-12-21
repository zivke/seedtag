# Board setup

This file sets up the `expert-board` skill for this repository. `HOW-TO-RUN-AN-EXPERT-BOARD.md` is the same
procedure written out for SeedTag; where the two differ, this file is the setup to use.

- **Project:** SeedTag, an Android app (plus `tools/seedtag.py`) that stores a password-encrypted BIP39 seed phrase
  on an NFC tag. Its owners, and their heirs years later, rely on it to get their seed back.
- **Trust question:** Would you trust a real seed to it now, and under which conditions?
- **Reports:** `reports/`, named `<YYYY-MM-DD>-expert-board-review.md`.
- **ID letters used:**
  - the reviews of 2026-11-07 and 2026-11-10: plain numbers (`#1`…);
  - first board (`2026-11-16-expert-board-review.md`): B for findings, I for Info, and other letters (A1, H1, …)
    for its device tests;
  - second board (`2026-12-06-…`): C for findings, D for device tests, RT-n for red-team items;
  - third board (`2026-12-09-…`): E for findings, DT-1 to DT-10 for device tests;
  - fourth board (`2026-12-21-…`): F for findings, DT-11 to DT-22 for device tests.

  **Next board: G**, with device tests from DT-23 on. Don't reuse A–F, H or I.
- **Commands the seats may run:**
  - `make test`, `make test-cross`, `make check`, `make check-shell`;
  - `./gradlew -q --dependency-verification=strict :core:test`;
  - `python3 tools/seedtag.py …`, `python3 tools/test_seedtag.py`;
  - the `tools/check-*.py` scripts.
- **Commands the seats must not run:**
  - `make build`, `make build-test`, `make debug`, `make clean`, `make deps-metadata`, `make install`, `make run*`;
  - anything else that writes APKs or changes the tree;
  - `git` commands that change state;
  - `gh`, and anything that touches the git remotes or GitHub.
- **Never read:**
  - `other/` (the owner's private files);
  - any keystore (`*.p12`, `*.jks`, `*.keystore`), `.env` and credentials;
  - anything under `/home/vscode/.claude/uploads/` (the owner's tag dumps; never decrypt one).
- **Network:** public documentation only (datasheets, RFCs, AOSP source, GitHub docs), and never any project
  content or the owner's details.
- **Test data:** throwaway mnemonics (Trezor test vectors) and synthetic passwords only, never anything that looks
  like a real seed.
- **What can't be tested here:** phones, NFC chips, Android behaviour, GitHub. There is no emulator and there are no
  instrumented tests. Claims about these are marked R. Device tests go to the owner.
- **Manual / device test plan:** `reports/2026-11-11-manual-test-plan.md` (section 7 app, section 5 tools). Its
  uncommitted edits are the owner's results, so it is read-only for the board and never committed by it.
- **Owner's standing decisions** (as of 2026-12-21):
  - C1 (release-path verification) waits until the owner understands it.
  - C12 is not fixed: people write the password twice correctly.
  - Basic leaves out the seed ID and the tag check code on purpose (C10, C11).
  - **Hide** keeps working on every screen (C8 scoping rejected).
  - **Make tag read-only** shows at every level (C42).
  - C15, C34 and RT-8 are deferred to TODO.md, "Possibly later".
  - No backward compatibility for protection at AUTH0 03h: nothing with protection is released.
  - Releases happen only when the owner asks. The board implements nothing.
  - E11: no per-tag write password (2026-12-21). All copies of a backup share one; the app says to protect, test and
    erase tags at home instead.
  - F12: register SeedTag with Google's developer verification, eventually (2026-12-21; the owner does it).
  - Pending: `sign-release.sh --run-commit` (F2).

## Seats

| Seat | Expertise (specialities) | Standing area (files, topics) |
|---|---|---|
| **CR** | Applied cryptography and format longevity (password hashing, AEAD, KDFs, long-term archival formats, independent reimplementation) | core crypto (`SeedBox`, `Bip39`, `TagKey`, `Passphrase`, `SecretChars`); `FORMAT.md`, the vector files and both test suites; `seedtag.py`'s crypto paths, self-test and salt/nonce rules; `apk-cert`'s parsing; the tag write password derivation. Ask it to reimplement from FORMAT.md alone and reproduce every vector |
| **AN** | Android platform security (activity lifecycle, multi-window, reader mode, overlays, accessibility abuse, FLAG_SECURE, memory hygiene on ART, R8) | `app/`: MainActivity, SeedTagViewModel, Ui, Dialogs, Components, Keyboards, ReadScreen, BackUpScreen, InfoPages; the manifest and `check-apk.sh`; secret handling and zeroing; split screen and pop-up windows; offline/radio advice; the accessibility banner; overlay defence; the idle wipe |
| **NF** | NFC/RFID hardware and firmware (ISO 14443-3A, NFC Forum Type 2, NXP NTAG21x/Ultralight datasheets, lookalike chips, tearing, Android NfcA/Ndef/reader mode) | `TagIo.kt` (all raw I/O), `Ntag.kt`, `TagModel.kt` (`Type2Memory`, `TagUid`), TagFlow's protection stages, `seedtag.py check`'s chip logic; whatever the owner's device tests showed about chips (e.g. D2: a new AUTH0 applies only after the tag leaves the field) |
| **SC** | Supply chain and release engineering (reproducible builds, signing, CI hardening, GitHub Actions, dependency pinning, key custody) | Makefile, `gradle/`, `gradle.properties`, Dockerfile/devcontainer, `.github/workflows/*`, `tools/check-*`, `sign-release.sh`, `release-tag.sh`, RELEASING.md, the README's signing sections, the heir sheet's APK check, `apk-cert` as an anchor; C1 every time |
| **HF** | Human factors, self-custody and inheritance (usable security, error-proof flows, plain language, heirs recovering crypto, accessibility) | every user-visible text and flow: HomeScreen, BackUpScreen, ReadScreen, EraseScreen, Dialogs, InfoPages, `SafetyLevel.kt` and SAFETY-LEVELS.md, README, HEIR-SHEET.md, the changelog's Unreleased section as a user reads it, `seedtag.py`'s messages; the three text layers and the marks in CLAUDE.md |
| **AR** | Architecture, testing, licensing and governance (state machines, test design, concurrency on Android, REUSE/SPDX, docs–code consistency) | TagFlow and TagFlowTest (a JVM harness, or exhaustive reasoning), TagModel, the view model's `apply()`/`zero()` and threading, test gaps for the new commits; consistency of CLAUDE.md, README, FORMAT.md, RELEASING.md, TODO.md and the changelog with the code; the manual test plan (read-only); licensing |
| **RT** | Adversary / red team (evil maid, skimming, tag tampering, phishing via NDEF, supply-chain substitution, social engineering of heirs) | end to end, focused on what changed: emulated or hostile chips against the protection, the password sent in clear, tampered-tag reporting, UID cloning, split screen and overlays, `seedtag.py` on hostile dumps and APKs; the release path briefly (SC has it); a status for every earlier RT item |
