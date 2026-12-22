# TODO

## Security (open items from [the security review](reports/2026-11-07-security-review.md))

- [x] **#1 (High): move release signing out of the dev container.** The key and `KEY_PASS` can be reached
  by anything that runs commands in it, and the `android-keys` volume is shared by every Android project.
  Sign on a separate offline machine, or at least stop mounting the key by default and give each
  project its own volume.
- [x] **#5 (Medium): block accessibility services on Android 14+.** `setAccessibilityDataSensitive(YES)`
  on the window and dialogs, plus a banner naming apps with accessibility access on every version.
- [x] **#7 (Medium): verify the build supply chain.**
  - Add Gradle dependency verification and `distributionSha256Sum`.
  - Pin the Docker image digest and checksum the Android tools zip.
  - Publish each release APK's SHA-256.
- [ ] **#11 (Medium): a "read-only" tag can still be locked against reading by a stranger.** Options are
  in [the tag write-protection report](reports/2026-11-07-tag-write-protection.md). In order:
  - [ ] After **Make tag read-only**, read the lock bits and settings back, and warn if the settings are still open. On
    `develop` (`864c78d`, 2026-11-26; the `lock-readback` branch is merged and gone): on NTAG21x layouts SeedTag
    makes the tag read-only itself and reads it back (`NtagLock`). Device rows 7.59-7.62 passed on 2026-11-26 on an NTAG215
    lookalike; 7.63, a genuine NXP NTAG213, 215 and 216, is still open (no spare tags yet).
  - [x] Correct the README's claim that locking protects the tag. Recommend a metal box or shielding
    sleeve, and not carrying the tag around.
  - [ ] A proper read-only (settings frozen too) or a write password, on a separate branch, tested with spare
    tags. The write password is B17's (since the start page, the protection against changes Back up sets); the proper read-only (CFGLCK with AUTH0 FF, the owner's
    choice on 2026-11-26) is in the same commit, `864c78d`, with the same rows.
  - [ ] Rescue for Ultralight C tags already locked with `FF 0F` (none known: the tested tag turned out to be an
    NTAG213).

## Project review (open items from [the 2026-11-10 project review](reports/2026-11-10-project-review.md))

- [ ] **#1 (Medium): the Make tag read-only text promises more than it does.** Same issue as #11 above.
  - [x] Corrected wording in the app and README.
  - [ ] The read-back after Make tag read-only (#11's first step): done with it, in `864c78d` on `develop`; only row 7.63 (NXP chips) is
    still open.
- [x] **#2 (Medium): check that the signed APK was built from this source.** Build again in an
  independent environment (CI or the signing machine), compare, and make `sign-release.sh` refuse an
  unsigned APK whose SHA-256 doesn't match the expected one.
- [x] **#3 (Medium): bind a confirmed overwrite to the tag that was confirmed.** Carry its UID and
  existing text in the request, as `Lock` does, so a different tag gets a fresh "not empty" check.
- [x] **#4 (Medium): adb and the phone used for real seeds.** README: no real seed on a phone with USB or
  wireless debugging enabled or authorised; revoke authorisations first. The shared adb volume is kept;
  `.devcontainer/README.md` explains the risk and how to scope it per project.
- [x] **#5 (Medium-Low): stray spaces in a new password.** Refuse or confirm leading, trailing or repeated
  whitespace when the password is set, in the app and in `seedtag.py encrypt`.
- [x] **#6 (Medium-Low): the strength estimate over-credits typed BIP39 phrases.** Full 11 bits per word
  only for the generated passphrase; discount typed word phrases and flag runs of adjacent list indexes.
- [x] **#7 (Medium-Low): `seedtag.py` KDF fallback.** Also fall back on `UnsupportedAlgorithm`, test the
  vectors with every installed backend, and say which backend was used.
- [x] **#8 (Low): drop touches with `FLAG_WINDOW_IS_PARTIALLY_OBSCURED`** (Android 10–11), at least on the
  confirm buttons, in the activity and in `GuardDialogWindow`. Still to try on an Android 10 or 11 phone.
- [x] **#9 (Low): zeroable keypad prefix.** Keep it in a `CharArray`, show bullets while words are
  hidden, and make the README say plainly what's left in memory.
- [x] **#10 (Low): `TagIo.perform` must never throw.** Final catch-all with a generic message; catch
  `OutOfMemoryError` around Argon2.
- [x] **#11 (Low): overwrite safety at the edges.**
  - [x] A format guard for Type 5 tags (MIFARE Classic isn't covered). Still to try on a Type 5 tag.
  - [x] A message that says an interrupted overwrite may have destroyed the old content.
- [ ] **#12 (Low): maintenance.**
  - [x] Bouncy Castle 1.78.1 → 1.86.
  - [x] Update AGP (8.7.3 → 9.5.1), Gradle (8.11.1 → 9.9.1), Kotlin (2.0.21 → 2.4.21), the Compose BOM
    (2024.12.01 → 2026.09.00), activity (→ 1.13.0) and lifecycle (→ 2.11.0); compileSdk 37, targetSdk 36
    (Play requires 36 for new apps and updates since 2026-08-31). Platform and build-tools in the
    Dockerfile updated, so a container rebuild. Still to test on the phone (test plan 1.34–1.35).
  - [x] (2026-12-22, all but the phone: test plan 7.206) Bouncy Castle 1.86 → 1.87 (out 2026-11-11), once it has matured: not before mid-December 2026,
    and only if no problem has been reported against it. The Argon2 code zeroes its working memory
    after each run in 1.87; output is unchanged (checked by reading the 1.86 → 1.87 source diff of
    the classes the app uses). After updating: `make test` (the vectors decide), `make deps-metadata`,
    one back up and restore on the phone. Moot if the app gets its own Argon2id (dependency-reduction
    report, item 6).
  - [x] CI running `make test`, `make build` and `check-apk` (`.github/workflows/build.yml`).
  - [x] Split `Ui.kt` by screen, after `tag-write-password` is merged (it changes `Ui.kt` a lot). Done
    2026-11-26 (`6713c6d`): nine files by section, lines moved unchanged (`private` → `internal` where
    another file needs it); device row 7.64 passed.
  - [x] Move the tag-flow logic into a pure-Kotlin state machine with tests. Done before `tag-write-password`
    after all (board B16; decided 2026-11-22): that branch is re-applied onto it.
  - [x] Clarify the wrapper wording (8.14 jar, 8.11.1 distribution: both were right); remove the unused
    `Bip39.normalize(String)`.

## Expert review (open items from [the 2026-11-10 expert review](reports/2026-11-10-expert-review.md))

- [x] **#1 (Medium): the strength meter rates well-known weak passwords "Strong".** Only the generated
  passphrase earns "Strong"; always confirm a typed password. If an estimate stays, fold case before the
  BIP39 lookup, split on any non-letter and count repeats once. Add the report's examples to the tests.
- [x] **#2 (Medium): a generated passphrase is never checked against the written copy.** Leave Repeat
  empty and have the user type it back from paper; confirm before Generate replaces one.
- [ ] **#3 (Medium): `--expect` proves the build, not the source, and the container can push to GitHub.**
  - [x] Sign from a fresh clone on the signing machine, and review `git diff <last tag>..<new tag>` there
    (README).
  - [x] Signed release tags (`git tag -s`, key outside the container), checked by `sign-release.sh`.
  - [x] Make `--expect` mandatory, with an explicit `--no-expect`.
  - [x] Harden `release-tag.sh` and `sign-release.sh` after their review
    ([reports/2026-11-12-release-tag-review.md](reports/2026-11-12-release-tag-review.md)): all 17 findings,
    then the new ones from the two follow-up reviews
    ([reports/2026-11-12-release-tag-hardening-review.md](reports/2026-11-12-release-tag-hardening-review.md),
    [reports/2026-11-12-release-tag-followup-review.md](reports/2026-11-12-release-tag-followup-review.md)),
    and the review of the whole flow ([reports/2026-11-13-release-flow-review.md](reports/2026-11-13-release-flow-review.md)).
  - [x] Close the gaps a later security review found in `release-tag.sh`'s review step (branch
    `release-tag-review-gaps`, [the brief](reports/2026-11-13-release-tag-review-gaps-brief.md)): fixes 1–5 (wrapper jar checksum, submodules, invisible characters, a
    binary shown as text, raw tag names) and nits N1–N5 (script path, environment, config warnings, key
    files outside the clone, fsck on fetch).
  - [ ] The findings of the review of everything since 0.4.2
    ([reports/2026-11-13-post-0.4.2-review.md](reports/2026-11-13-post-0.4.2-review.md)): P1–P12 fixed
    (P7 as a note in RELEASING.md), P14 settled. P13 stays open by choice: marking no-break spaces would
    warn on ordinary text.
  - [ ] Set up the release clone on the host and a signing key outside the SSH agent, and tag and sign
    only there (README, "Signing a release"; `.devcontainer/README.md`, "What the container can reach on
    the host"). Pushing `main` from VS Code in the container stays. User action, on the host.
- [x] **#4 (Medium-Low): recovery needs third-party packages.**
  - [x] Catch `ImportError` in `seedtag.py` and say what to install; state the minimum Python version.
  - [x] README and Done screen: keep a copy of `seedtag.py` with the written password.
  - [x] Pure-Python decrypt-only fallback (Argon2id and AES-GCM), tested against the vectors.
- [x] **#5 (Low): the `cryptography` Argon2id backend is never tested.** CI step with a hash-pinned
  `cryptography` ≥ 44 that fails on a skipped backend; add 18- and 21-word vectors.
- [x] **#6 (Low): Argon2's 64 MiB on the Java heap.** `android:largeHeap="true"`, tried on an old phone.
- [x] **#7 (Low): screen timeout or Back wipes everything mid-entry.** Keep the screen on while secrets
  are shown, with the app's own idle timeout; map Back to the step's Back button.
- [x] **#8 (Low): an old app meeting a newer format.** "Written by a newer version" message, and treat any
  plausible SeedTag blob version as a backup in the overwrite warning, in the app and `seedtag.py`.
- [ ] **#9 (Low): Make tag read-only says "now permanently read-only" for a tag that was already not writable.**
  - [x] Separate result and message; the "can't be made read-only" message and the README say that Android
    usually only locks Type 1 and 2 tags.
  - [ ] Test Make tag read-only on a Type 4 and a Type 5 tag, and note the result in the README table.
- [x] **#10 (Low): no warning about adb.** Preflight item for USB / wireless debugging; listen for
  accessibility changes while in the foreground.
- [x] **#11 (Low): a BIP39 passphrase ("25th word") isn't stored.** Say so on the Words step and in the
  README; mention English phrases only.
- [x] **#12 (Low): late tag results can leave a scan armed with no prompt.** Close the prompt only when
  nothing is pending; ignore a second Encrypt while busy. Pin it down with the tag-flow state machine,
  extracted before `tag-write-password` is merged.
- [x] **#13 (Low): Kotlin and Python disagree on two password-variant edge cases.** Explicit whitespace
  list in both, two new `password-variants.tsv` rows, wrap the encoder failure in a `SeedTagException`.
- [x] **#14 (Info): an unreadable tag is treated as empty.** Optional Type 2 hardening: check the NDEF TLV
  length before writing without confirmation. Also turn reader mode on again after NFC is switched on from
  the quick-settings shade.
- [x] **#15 (Info): build checks.** `check-apk.sh` could reject `debuggable` / `testOnly` and extra
  components; check the two action SHAs by hand against their release tags.

## Expert board (open items from [the 2026-11-16 expert board review](reports/2026-11-16-expert-board-review.md))

Nothing was tested on a device; *(device)* marks items whose premise a device test must confirm first (the
report's tests N1–N12, A1–A3, H1).

### High

- [ ] **B1: one GitHub account is a first-time installer's only channel and only anchor.** Partly expert #3 again
  (the container's push credential stays, by decision); what's new is that release assets, notes and
  `release-cert.sha256` hang on it too. Check what the container's credential can do; add a `v*` tag ruleset and
  immutable releases; publish the certificate digest somewhere the account can't edit (F-Droid reproducible build,
  or a personal site).
- [x] **B4: the process outlives the wipe.** **High priority** (owner, 2026-11-24; moved up from Medium).
  - [x] Correct the README ("deletes everything", now around line 432 and in the About paragraph) and advise a
    force-stop or restart. *Security notes* already said so.
  - [x] Decide whether to end the process in `onStop`. Decided (2026-11-24): **no automatic end** (it would cut off
    a tag write, erase or lock in progress, or, once deferred until the tag is done, lose its result: *Backup
    written* and its fingerprint, the Verify result, Make read-only after a write; and every short trip out of the
    app would start over). Instead, option C below.
  - [x] **Option C: an explicit Close SeedTag**, ending the task and the process when the user chooses. Done
    2026-11-25 (`e272140`; device rows 7.52-7.56).
    - Where: on Done, on the Verify and Restore results, and in the top bar (always reachable).
    - A confirmation dialog first (**Close SeedTag** / **Stay**) that says exactly what happens: everything
      typed or decrypted is cleared, and SeedTag's process ends, so the copies the wipe can't zero (the
      password as text while Show is on, text already drawn, the Argon2id memory, copies of the AES key) go
      with it; what's on screen now is gone (say which: the fingerprint on Done, the Verify result), so note
      the fingerprint first; what it can't clear (copies outside SeedTag, such as the screen's graphics
      memory, and freed memory until it's reused), so restart the phone before it goes online.
    - Not while a tag is being read or written: the button is disabled, or the dialog says to wait.
    - Close the task first (`finishAndRemoveTask()`), then end the process, so Recents doesn't bring back an
      empty screen; nothing is saved for a restart.
    - Detailed explanations: an item in the checklist (*Learn more*), the About page, and the README (Using it
      safely, Recommended procedure: "tap Close SeedTag, then restart the phone"; Security notes, *What's wiped
      from memory*). Changelog entry, device rows (each place, the dialog's Stay and Close, Recents afterwards,
      disabled during tag I/O).

### Medium

- [ ] **B2: Make tag read-only probably leaves NTAG215/216 data pages writable** *(device: N1)*. Read the lock bytes back after
  every Make tag read-only and say "data read-only" or "only marked read-only"; stop recommending 215/216 in the too-small hint and
  correct README:434-436 until then. Write the real dynamic lock bytes on 215/216 on a branch, with spare tags. Done
  in `864c78d` (on `develop`): each chip's own dynamic lock bytes (`NtagChip.dynamicLock`), read back, so the hint
  can keep naming the 215 and 216; README *Choosing a tag* says it was tried on a lookalike only. Passed on an
  NTAG215 lookalike (rows 7.59-7.60); a genuine NXP 215 and 216: row 7.63.
- [ ] **B3: an interrupted Make tag read-only leaves the tag half read-only and both messages are false** *(device: N3)*. Same
  read-back; finish it with raw WRITEs; reword "unchanged" and "SeedTag didn't change it". Do the read-back
  now, not after `tag-write-password` (it needs only READs). Done in `864c78d` (on `develop`): `NtagLock.missing`
  says what's left and the next tap writes only that; the messages were reworded. Interrupted and then finished on
  an NTAG215 lookalike (rows 7.59-7.60 passed); NXP chips: row 7.63.
- [ ] **B5: salt and nonce are a 28-byte covert channel `verify` can't detect.**
  - [x] Reword README step 5 (it rules out a weak key, not a hidden channel).
  - [ ] Derive salt and nonce from the secrets so `seedtag.py verify` can check them: options, trade-offs and what
    the fix needs in [the salt and nonce report](reports/2026-11-18-salt-nonce-channel.md). Owner, 2026-11-28:
    option C. On `develop`: `SeedBox.derivedSalt`/`derivedNonce`/`saltAndNonce`, the same in `seedtag.py`, `verify`
    reports it, FORMAT.md section 2, `derived-vectors.tsv`, `make test-cross` compares texts byte for byte; device
    row 7.96 (passed 2026-12-03), tools 5.24. Not reviewed from outside (the report asked for that). A format decision for
    the owner (the report recommends option C, after a review); own branch. The generated passphrase stays a way
    out for a malicious app even then (the report, "What it doesn't close").
  - The other places to hide data, around the blob and elsewhere on the tag, are under
    [Hidden data outside the blob](#hidden-data-outside-the-blob-outside-remarks-2026-11-20) below.
- [x] **B6: the app never has the user compare the words it encrypts.** A review step before Password, or at least
  "Restore once and compare every word" in the Done steps and the Verify checklist. Done 2026-11-26: Back up's
  step 4 *Check your words* (*They match* only with the words shown, *Fix a word*), and a Restore-and-compare item
  in Done's next steps; device rows 7.65-7.68 passed.
- [ ] **B7: no path to a second tag; retyping the generated passphrase scores "Weak".** "Write the same backup to
  another tag" after Done and Verify (ciphertext only); README: identical copies are fine. On `develop`
  (`08bb1e3`, 2026-11-26; the `b7-copy-tag` branch is merged and gone): *Write a copy to another tag* (`TagFlow.copyTo`, `Purpose.Copy`); device rows 7.80-7.83.
- [ ] **B8: one Base64 typo in `seedtag.py` looks like a wrong password.**
  - [x] Plain error messages; re-pad and accept `-_` (and an `en` prefix); accept a file; `py` on Windows; shared
    `blob-text.tsv`.
  - [ ] A non-secret check value of the text in the app (Done, Verify, Erase scan) and the tool, printed before
    the password is asked for. On `develop` (2026-11-26): the check code (`SeedBox.checkCode`, `check_code`,
    FORMAT.md section 3, `check-codes.tsv`); device rows 7.84-7.85, tools 5.20.
- [x] **B9: custody model and heir instructions not written down.** On `develop` (2026-11-28): README *What the tag
  is for* (loss table, coercion) and `HEIR-SHEET.md`; wording reviewed by the owner (tools row 5.23 ✔️ 2026-11-30). README "What the tag is for" with a loss
  table; two password copies, never with a tag; a printable heir sheet.
- [ ] **B10: `seedtag.py` long-term.**
  - [x] Drop `from __future__ import annotations`; catch any backend exception and fall back to the built-in code;
    `--builtin`; the `-I -S` hint in the failure message; tests run with `-W error` (`make test`, CI).
  - [ ] CI on the newest Python (needs `actions/setup-python`, pinned by SHA; with B37). Partly, 2026-11-26:
    `test.yml` uses the newest Python in the runner's tool cache, with no new action. A pre-release Python (or a
    newer one than the runner has) still needs `actions/setup-python`: a new dependency, so ask first. Owner,
    2026-11-28: keep the tool cache's Python, no `setup-python` for now.
- [ ] **B11: the APK-to-tag binding is one person reading a run header.** Build-provenance attestation checked by
  `sign-release.sh`, or a host rebuild from a throwaway clone for `--expect`.
- [x] **B12: raw empty check and format guard skip non-NXP Type 2 tags** *(device: N4)*. Raw reads through `NfcA`.
  Confirmed on 2026-11-23 with an "NTAG213-compatible" tag (UID from 1Dh, Android offers only NfcA and Ndef): a
  12-word backup over a text record left 11 pages of the old text. All raw Type 2 access (empty check, format
  guard, size probe, clearing after the backup) now goes through `NfcA` (`Type2Raw`); Erase ends with the same
  zeroing and a raw check (`TagResult.Erased(rest)`); `Type2Memory.freePages` and the commands tested. Device rows
  7.28-7.31.
- [x] **B13: Erase over-promises.** "The tag's whole NDEF area was overwritten and read back"; erasing doesn't undo
  copies already read (move the funds if the password may be known); replace a backup by writing over it.
- [ ] **B14: reproducibility not shown since the toolchain bump.** Run CI on `develop`, compare with `make build`,
  record both hashes; repeat after every toolchain change.
- [x] **B15: tag results read live view-model fields.** Carry fingerprint, target and text in the request and
  result; `Failed` with `changedTag`, always shown; `resetErase()` and closing ConfirmErase / ConfirmLock in
  `wipeAll()`; a dialog priority queue; clear stale Done / Verified after Erase. On `b16-tag-flow-tests`:
  `Pending.fingerprint`, `TagRequest.Erase(target, text)`, `TagNotice.LateFailure`, `TagEffect.Emptied`, a late
  `Erased` resets the tab if its scan is the one erased, `wiped()` drops the Erase scan; *Still there?* sits on
  top of the dialog (`below` + `idle`) instead of a queue. A test per case in `TagFlowTest`; device rows 7.32-7.36.
- [x] **B16: no automated tests for the tag flow.** Pure helpers into `core` with tests, then the `TagFlow` reducer
  (the TODO lines on the state machine say both "before" and "after" the branch merge: pick one). Before, decided
  2026-11-22, on branch `b16-tag-flow-tests`.
  - [x] `TagModel.kt`: the request and result types, `OverwriteTarget.matches`, `EraseFiller`,
    `Type2Memory.wrapPage`, `TagContent.of`; `TagModelTest`.
  - [x] `BackAction.kt` for `back()` / `backStaysInApp`.
  - [x] `TagFlow.kt`: every purpose and result, stale results, staying armed, the claim from the NFC thread;
    `TagFlowTest`. Erase is no longer a parallel copy in the view model. Behaviour unchanged (B15 is next).
  - [ ] Not done: the idle timer with an injected clock. It's three `delay`s in `IdleWatch`, restarted by
    Compose on every touch; a clock-driven copy would be new code to get wrong, for little to test.
- [x] **B17: `tag-write-password` drift and design gaps.** Drop `7e99a92`, re-apply `c235d3c`, land the pure
  additions first; fresh-tap check before "Protected"; compare all of CFG0/CFG1; map a NAK after AUTH to "wrong
  key"; Erase aware of protection; README: the NTAG password goes over the air in the clear. Rebuilt on
  `b17-tag-write-password` from `develop` (the old branch stays as a reference until this merges):
  - [x] The pure additions: `TagKey`, `UltralightCAuth`, `openForgiving(withTagSecret)`, `TagKeyTest`,
    `tag-key-vectors.tsv` (+ `.license`), `seedtag.py tag-key` and its tests (Python 3.8 syntax), `FORMAT.md`
    section 6 (the derivation only).
  - [x] Chip identification and protection state from READs (and GET_VERSION once the size says NTAG), through
    `Type2Raw`; Protect / Remove protection as `TagFlow` requests with tests. **NTAG213/215/216 only for now**
    (owner, 2026-11-24), the Ultralight C later (below). Device-tested on an NXP NTAG215 (2026-11-25); the
    interruption rows (7.48) still open.
  - [x] **Chips that aren't genuine NXP** (owner, 2026-11-24): supported too, but a warning dialog first, before
    the password is set. A chip counts as genuine NXP only if its GET_VERSION reply is an NTAG21x's and its serial
    number starts with 04. The warning says what's different: another maker's chip, whose memory layout and
    password handling nobody documents; SeedTag sets the password only where it can check it works, but such a
    chip may ignore it, or handle it differently; use it for practice, not for the backup (as the README's buying
    advice says). Its settings pages come from the chip's own layout (CC size, page count), never assumed: e.g.
    the 46-page clones (UID 1D) have CFG0 at 29h like an NTAG213 but CFG1 `00 00 00 00` and one page more. Never
    write AUTH0 before a PWD_AUTH with the new password has worked in a fresh session, and say plainly when the
    chip doesn't enforce the password (the fresh-tap write check is refused or not). Done as layout recognition
    (`NtagIdentity.byLayout`, any maker, GET_VERSION last), one *NTAG21x lookalike* warning that never names the
    maker or model (owner, 2026-11-25), a readable PACK allowed and cleared on Remove; device-tested on the Feiju
    (UID 53) and Fudan FM11NT021 (UID 1D) tags, 2026-11-25.
  - [x] The design gaps: the fresh-tap check before "Protected" (a read without the key and a refused write), all
    of CFG0/CFG1 compared, a NAK after AUTH shown as "wrong password", a torn CFG0 write (mirror bits) caught and
    repaired, Erase and Make read-only aware of protection.
  - [x] Docs: README (what it protects and not; the NTAG password and the Ultralight C key go over the air in the
    clear when set; `tag-key`), `FORMAT.md` section 6's chip settings, changelog, device rows (N11).
  - Done 2026-11-25: every device row (7.42-7.51, 5.18) passed on an NXP NTAG215 and two lookalikes; 5.17's raw
    PWD_AUTH by hand is optional. The Ultralight C moved to its own item below.
- [ ] **B17 follow-up: MIFARE Ultralight C** (owner, 2026-11-24). The derivation (`TagKey.ultralightCKey`) and the 3DES
    handshake (`UltralightCAuth`) are in and tested; the app part waits for a real Ultralight C to test on (none
    yet: the tested tag was an NTAG213). Key pages 2Ch-2Fh, AUTH0 (2Ah) and AUTH1 (2Bh, 01h = writes only); the
    key goes over the air in the clear when it's set; old branch `c235d3c` has a first version.
- [ ] **B18: no key-loss, rotation or succession plan.** Write it (backups, spare certificate, `apksigner rotate`
  and minSdk); explicit signature-scheme flags; "If SeedTag is abandoned"; SECURITY.md, CONTRIBUTING.md.
  2026-12-04, on `develop`: the scheme flags only. `sign-release.sh` signs with v2 and v3 named explicitly (no v1, no
  v4) and refuses a result that `apksigner verify -v --min-sdk-version 26` doesn't show with exactly those and one
  signer (the same as the Gradle-signed test build); `RELEASING.md`; host row 5.31. The rest is your plan to write.
- [x] **B19: third-party licence texts not shipped.** `LICENSES/` (REUSE), an "Open-source licences" section in
  About, `THIRD-PARTY.md`, the GPL text reachable from About. On `develop` (2026-11-28): all of it; the texts
  are in `res/raw` (Apache-2.0 from apache.org, Bouncy Castle's from its verified jar, BIP-0039's MIT from the BIP),
  `tools/check-licenses.py` (in `make check`) keeps them equal to `LICENSE` and `LICENSES/`; device row 7.95 passed 2026-12-03.

### Medium-Low and Low

- [ ] **B20: Erase edge cases** *(device: N5, N6)*.
  - [x] (a) Shared probe for `check()` and `inspect()`.
  - [x] (b) Continue an interrupted erase (no message, raw length 0, same UID). On `develop` (2026-11-26):
    `OverwriteTarget.isSameTag`, `TagIo.erase`; device row 7.92 (board N5) passed 2026-12-03 on an NTAG. Extended
    2026-12-03 to tags whose raw memory can't be read (MIFARE Classic) and to damaged data: row 7.112 passed 2026-12-03.
  - [x] (c) Wrap the final empty write.
  - [x] (d) Erasing an Empty-scanned tag takes two rounds on current AOSP. 2026-12-04: nothing in the code explains
    a second round (an Empty scan's target matches a tag with no message); needs the board's N6 count on a phone
    first: row 7.120. Not reproduced: row 7.120 passed 2026-12-19, one tap, *Tag erased*.
  - [ ] (e) Confirmed re-format for CC E1h without an NDEF TLV. On `develop` (2026-12-04): Back up's and Erase's
    scan read such a tag's TLVs (`Type2Tlv.preparePosition`: only NULL, Lock and Memory Control TLVs, then the end)
    and ask *Prepare this tag?*; `TagRequest.Prepare` writes `03 00 FE` there on the same UID, only the pages it
    touches, and reads the data area back (`TagFlow.prepare`, tested); device row 7.119.
  - [x] (f) Clear the erase password on "Don't check the password".
  - [ ] On Type 2, a raw page check after the zero fill (from B13).
- [x] **B21: no known-answer self-test** for Argon2id and AES-GCM before the first seal. On `develop` (2026-11-26):
  `SeedBox.selfTest()` (the second v1 vector, sealed and opened, once per process) before the first seal; device
  row 7.86 passed 2026-12-02.
- [x] **B22: write down the format envelope** a v2 must keep; `FORMAT.md` and the vectors under 0BSD or CC0.
  `FORMAT.md` (0BSD, section 4 the envelope, v2 points listed but not decided), `.license` files for the three
  vector files, README and CLAUDE.md link to it; `kindOf`'s size limits tested. The board's "45-200 bytes" is
  wrong: 45 is the overhead, the smallest blob is 61.
- [x] **B23: system screen readers and accessibility overlays are outside every warning.** Neutral notice when any
  service or touch exploration is on; README line on accessibility overlays. On `develop` (2026-11-26):
  *Accessibility is on* on Words, Check your words and Restore; README (Accessibility services); device row 7.88 passed 2026-12-02.
- [x] **B24: adb can probably mirror secure windows on Android ≤ 11.** Say so in the debugging notice and README. Done: scrcpy's
  `ScreenCapture.createDisplay()` creates a *secure* display with shell permissions below API 31 ("Since Android 12
  (preview), secure displays could not be created with shell permissions anymore"); the notice adds it only there.
  Device rows 7.41 (Android 12+, passed 2026-12-02) and 6.16 (Android 11 and older, open).
- [ ] **B25: Android 16 ignores the portrait lock on large screens** *(device: A2)*. `field` into the view model;
  veil on `onPause` without focus. On `develop` (2026-11-26): `vm.passwordField` (reset by `generatedPassphrase`'s
  setter, not by effects that a recreated screen would rerun); *SeedTag is in the background* while paused with
  secrets; device rows 7.90-7.91 (and 1.35 on a large screen).
- [x] **B26: seed words may be clipped at large font sizes** *(device: H1)*. Two columns when needed. On `develop`
  (2026-11-26): `WordGrid` measures an 8-letter word at the current font and puts 3, 2 or 1 to a row; device
  row 7.87 passed 2026-12-02.
- [x] **B27: Restore and `decrypt` end at the words.** "BIP39 words only, no wallet passphrase or account"; a
  better checksum message for non-BIP39 phrases; "not your wallet's fingerprint".
- [x] **B28: not ready for screen readers** *(device: A3)*. Content descriptions and roles, announcements, idle
  timer on accessibility actions, README "Accessibility". Owner, 2026-11-28: option (a), with three rules: no secret
  in any announcement; the idle timer restarts on real input only (touch exploration's hover events), never on an
  action a service performs; a hidden password is read as its length. On `develop`: named keys (`Key`'s
  `spoken`/`state`), `SecretField` and `WordGrid` read hidden values by length only, `Hero` and the word count as
  polite live regions, the veiled screen cleared from semantics, `dispatchGenericMotionEvent` for hover; README
  *With a screen reader*. Limit, said in the README: swipe-and-double-tap alone doesn't restart the timer, and a
  service allowed to perform gestures can still fake touches (as before). Device rows 7.97-7.98 passed 2026-12-03.
- [x] **B29: settings links wipe secrets without warning, and two of them can crash.** Leave dialog while
  `holdsSecrets`; `runCatching` with `ACTION_SETTINGS` as fallback.
- [x] **B30: the typed-back passphrase check can be got around** (Show during Repeat; editing after "Show it
  again"). Done 2026-11-26: no Show and no editing on a generated passphrase (the view model ignores keys for
  it), *Show it again* clears Repeat, *Type my own password instead* behind a question; device rows 7.69-7.72
  passed.
- [x] **B31: warning fatigue; idle timeout short for Restore.** Owner, 2026-11-28: colour as proposed, timeout
  unchanged. On `develop`: `Tone.Advice` (amber) for the checklist's fixed advice, red only for live conditions,
  a shorter Verify list; device row 7.94 passed 2026-12-03.
- [ ] **B32: a refused write reads as "moved away"; one bad read-back calls the tag faulty** *(device: N10)*. On `develop`
  (2026-11-26): after a failed write the tag is read again (`AfterWrite`): unchanged gives "didn't take", twice in a
  row "refuses writes"; a write that went through carries on. A bad read-back is read again before "faulty". Device
  rows 7.77-7.79.
- [ ] **B33: SDK, JDK and apt not pinned; AGP may download SDK packages.** Owner, 2026-11-28: don't pin apt
  package versions. On `develop`: `android.builder.sdkDownload=false` (a missing package fails the build: checked,
  "Failed to find Build Tools revision 37.0.0", nothing downloaded); the Dockerfile hashes `aapt2`, `apksigner` and
  its jar too and sets `BUILD_TOOLS`, so `check-apk.sh` uses those; apt stays unpinned, said in the Dockerfile and
  `.devcontainer/README.md` (with the snapshot option). The hashes are this container's SDK, which sdkmanager checked;
  the next image build (CI, on push) confirms them (tools row 5.25). Not done, as overkill: hashing the whole SDK, a read-only SDK.
- [x] **B34: RELEASING.md:129-133 stale** ("0.4.3"; add the Dockerfile and the metadata `<configuration>` block).
- [ ] **B35: one Gradle cache volume shared by every project's container** (`gradle-cache-${devcontainerId}`). On
  `develop` (2026-11-26): `devcontainer.json`, `.devcontainer/README.md` (integrity, not secrecy); takes effect at the
  next container rebuild (row 5.22).
- [x] **B36: gaps in `check-apk.sh`, `check-workflows.py` and the metadata `<configuration>` check.** Done
  2026-11-26: each as an allowlist; checked against the release and debug APKs and the two workflows, and
  against an injected manifest (fake `aapt2`), a bad workflow and a `<trust group>` added to the metadata.
- [ ] **B37: no CI on branch pushes** (tests-only workflow). On `develop` (2026-11-26): `.github/workflows/test.yml`
  (no new actions); tools row 5.21: the first push shows whether it runs. 2026-12-01: not for pushes of only
  Markdown or `reports/` (but `SAFETY-LEVELS.md`), and the image's `curl` retries a dropped connection; weekly on
  `main` (Mondays 04:17 UTC); row 5.29. Gradle retries a download up to 6 times (1 s backoff, doubling), and a
  failed run shows why a download failed (`--info`, filtered), both workflows.
- [ ] **B38: reproducible only in this image; nothing durable recorded per release** (`keepDebugSymbols`,
  `.gitattributes`, unsigned hash and `seedtag.py` in the release, README verification section).
  - [ ] On `develop` (2026-11-26): `keepDebugSymbols += "**/*.so"`, `.gitattributes` (`eol=lf`, `.bat` CRLF),
    README "Linux, with Docker"; the unsigned APK's SHA-256 is the same before and after (`e83af4f6…` at
    `3b17f95`). Check: the next CI build of `main` matches `make build` here.
  - [ ] Per release (needs the host and a decision on what's published): the unsigned SHA-256 and the commit in
    the release notes, `seedtag.py` with its SHA-256 as a release asset, a README section on verifying a
    download, the tag-signing public key in the repository.
- [x] **B39: licence headers and provenance** (`REUSE.toml`, missing headers, wordlist source and licence).
  - [x] SPDX headers on SeedTag's own files that had none (2026-11-26): `Makefile`, the Gradle build files,
    `gradle.properties`, `libs.versions.toml`, ProGuard rules, the manifest and resource XML, the icon SVG,
    `.devcontainer/*`, `.editorconfig`, `.gitignore`; GPL-3.0-or-later, as the README says.
  - [x] Owner, 2026-11-28: as proposed. The wordlist is BIP-0039's, MIT (checked in the BIP, 2026-11-28; the list
    there is byte for byte SeedTag's), with its notice in `seedtag.py` (an SPDX snippet); the Trezor vectors MIT;
    docs, reports, `.claude/`, `.vscode/` and art GPL; the wrapper Apache-2.0. `REUSE.toml`, and
    `tools/check-licenses.py` in `make check` instead of the `reuse` tool. README: the built-in crypto is written
    from RFC 9106, FIPS 197 and SP 800-38D.
- [x] **B40: storage advice** (heat, wireless chargers, bending, refresh every ~5 years).
- [x] **B41: wording and numbers** (111/91 vs ~114/~94, step order in "Using it", one name for Lock, "Verified"
  for a different seed).
- [x] **B42: unexpected exceptions in the Argon2 paths crash the app** (one `runKdf` helper; map
  `GeneralSecurityException`).
- [ ] **B43: dialog guards applied late and to the root view only.** On `develop` (2026-11-26): `GuardDialogWindow`
  applies them in composition (before the first frame), on `view` and `rootView`, and fails loudly without a
  dialog window; device row 7.89.
- [x] **B44: branch hygiene.** Delete `toolchain-update` and `dependency-trim`; merge `main` into `develop`. Done:
  both deleted (fully merged); `main` merged with `develop`'s text kept (its only commit was already here as
  `6391600`).
- [x] **B45: "Wrong password, or the tag data is corrupted" is a dead end** (hints). `Dialog.WrongPassword` with
  the steps to check, non-BIP39 word positions (`Passphrase.nonWordPositions`, tested), Erase's own variant; the
  password keyboard runs into the gutters (`intoGutter`).
- [ ] **B46: small screens, contrast, English-only strings.** On `develop` (2026-11-26): no tab row during Erase's
  password check; light "fair" `9A5C00` (5.1:1); device row 7.93 passed 2026-12-03. Still open: the preflight list's small scroll
  slot, and strings into resources: postponed by the owner (2026-11-28) until a translation is planned.
- [x] **B47: test gaps** (wordlist hash, `NdefText` paths, long and non-BMP password vectors, a differential test).
  - [x] The wordlist's SHA-256 pinned in both suites; `NdefText.decodePayload`'s UTF-16 (both byte orders) and
    malformed paths; vectors with a 128-character password and one outside the BMP that NFKD changes, checked
    by both suites (Bouncy Castle agrees with `seedtag.py`).
  - [x] Optional: a live differential test (`make test-cross`: random entropy and passwords sealed by one side,
    opened by the other). Done 2026-11-26: `tools/cross_test.py` and `CrossTest`, 12 cases each way.
- [ ] **Info I1–I14:** see the report; none needs action before the items above.
  - [x] I4: `seedtag.py encrypt` warns, and asks, when the app couldn't type the password (a character outside its
    keyboard, or over 128 characters); never names the characters. The rows moved to `core` (`KeyboardLayout`),
    `keyboard-chars.tsv` checks `seedtag.py`'s copy. On `develop` (2026-11-28); tools row 5.26 passed 2026-11-30.
  - [x] I13: `decrypt` says to close the terminal window (scrollback); the heir sheet too. Its other points were
    done with B9 (the tool's SHA-256 on the heir sheet, two copies). On `develop` (2026-11-28); tools row 5.27 passed 2026-11-30.
  - [x] I9, the build part: no `gradlePluginPortal()` (the plugins and their markers resolve from Google and Maven
    Central, also from an empty Gradle home), `kotlinx-coroutines-android` declared at the 1.9.0 the libraries
    already bring; the same 92 modules resolve and the APK is byte-identical. Left with B46 (postponed): the UI
    strings in `TagIo` and the view model, as typed reasons.
  - [x] I10: row 1.38's tab-switch step couldn't be done (*Ready to scan* covers the tabs; since B46 so does the
    password check); taken out with a note, its result kept, and what can be tested is row 7.99 (passed 2026-12-03).
  - [x] I8: after the NDEF read-back of a write (and of the next tap's check after formatting), the message is read
    raw from a Type 2 tag's memory and compared (`Type2Tlv.ndefMessage`, `TagIo.rawHolds`), twice before "faulty".
    On `develop` (2026-11-28); device row 7.100 passed 2026-12-03.
  - [x] I6, the launch mode: `singleTask` (with `taskAffinity=""`), checked by `check-apk.sh`; README *Other apps'
    screens around SeedTag*. On `develop` (2026-11-28); device row 7.101 passed 2026-12-03. Its other points stay as the report says
    (dialogs without `FLAG_ALT_FOCUSABLE_IM` are harmless with no editor; the haptics and ripple side channel).
- [ ] **Owner questions** (report, last section): 0.4.2 signed from a CI build with a matching hash? The
  container credential's scope; F-Droid; keystore backups and succession; Make tag read-only on unconfirmed chips; blocking
  "destroyed content" messages; a trademark check on the name.

## Hidden data outside the blob (outside remarks, 2026-11-20)

Same threat as B5: a poisoned build or library hides the seed on the tag, for whoever reads it later. The blob
itself needs nothing new: v1 has no optional fields, the Argon2 parameters are fixed by the version byte, and
`open` accepts only the five lengths the word count gives; the free bytes are the salt and nonce (B5). Padding
every blob to one length would hide the word count, which is privacy, not hiding: that's for a v2 (B22). What's
left is around the blob, where nothing checks it:

- [x] **H1: README step 5 says the check "rules out … extra data on the tag".** Another NFC app shows only the
  NDEF message, not the pages after it. Drop the claim, say what such an app shows and what it doesn't (linking
  to H4 is part of H5).
- [ ] **H2: nothing checks the record and text around the blob byte for byte.** Free today: spaces, `-_`, an
  `en` prefix and `=` in the text (accepted since B8); the 2 or 4 unused bits in the last Base64 character
  (12, 15, 21 and 24 words); the language code (up to 63 bytes), the UTF-16 flag, a record ID, and extra
  records (`firstText` takes the first Text record and ignores the rest).
  - [x] The app: the read-back after writing (`write`, `checkWritten`) compares the whole NDEF message with
    `NdefMessage(createTextRecord("en", toBase64(blob)))`, not only the text.
  - [x] The app: Verify and Restore say so when a tag's message isn't exactly what SeedTag writes
    (`NdefText.differences`, tested in `core`).
  - [ ] Both compare the message as Android parsed it and wrote it out again. A record header encoded
    differently (no short-record flag, a zero-length ID field, chunks) parses to the same message and only shows
    in the raw bytes: that's for H3 and H4. 2026-12-04: the write's read-back compares the raw bytes since I8,
    `seedtag.py check` compares a dump's message byte for byte, and now Verify and Restore do too on Type 2 tags
    (`TagIo.read`, `rawHolds`: "stored with other bytes in its memory"); device row 7.118.
  - [x] `seedtag.py verify` and `decrypt`: keep accepting lenient text, but say whether it's exactly what
    SeedTag writes (re-encode and compare), so a text copied straight off the tag can be checked.
  - [x] Tests in both suites (an `exact` column and two rows in `blob-text.tsv`; `SeedBox.isExactText`).
- [ ] **H3: Back up leaves the pages after the end marker as they were** *(device)*. Confirmed on 2026-11-21 with
  four Flipper `.nfc` dumps from NFC Tools (`other/tag-dumps/`, not committed): Android writes the TLV, the message
  and the terminator, pads that page with 00, and leaves the rest. A 12-word backup over a 24-word one keeps the
  old backup's last 18 characters after it (harmless: its salt and nonce are gone). Worse, a tag used with another
  app first keeps that data: one dump had the end of a plain-text BIP39 phrase (a test phrase) from an earlier NFC
  Tools write after the backup. So even an honest tag fails an "everything else is zero" check, and Back up doesn't clear old
  plain text.
  - [x] Zero the pages after the terminator with raw page writes on every Back up and read them back, so a clean
    tag's dump is predictable (NTAG21x and Ultralight C, through `MifareUltralight`; `Type2Tlv.freeAfterTerminator`).
    *Clear old data* on Done finishes an interrupted clear; other tags get a notice there.
  - [x] For chips it can't do, say so: *Backup written* and the README. The Erase intro ("You don't have to erase
    an old backup to write a new one") stays true.
  - [x] Test plan rows (7.17-7.20).
  - [x] (F16) Interrupted clearing, retried, on a tag whose capability container claims more memory than the chip has:
    the writes past the end fail every time. Rare (a corrupt CC); Cancel ends it, and the backup is fine. On
    `develop` (2026-12-04): `clearRest` reads page 0 again and, if pages 0-3 show up inside the data area (READ
    wrapped: `Type2Memory.wrapsInside`, tested), clears nothing and says so (`Rest.NotPossible`); device row 7.121.
- [ ] **H4: no check of the whole tag memory outside SeedTag.** A malicious build passes its own check, so this
  has to be `seedtag.py`, reading a full memory dump (no new dependency; a PC/SC reader would need `pyscard`).
  The format: the Flipper Zero `.nfc` file that NFC Tools exports; samples in `other/tag-dumps/`.
  - [x] `seedtag.py check <DUMP>` for NTAG213/215/216, page by page: every page read, the chip's version and
    serial check bytes, capability container, static and dynamic lock bytes (set: a warning), CFG0/CFG1 at the
    factory defaults (AUTH0 `FF`), PWD/PACK reading zero, the counters, the TLVs (only NXP's Lock Control TLV
    besides the message), the message exactly SeedTag's, zeros after the terminator. `decrypt` and `verify` take
    the dump too. Tests in `TagDump`.
  - [ ] Ultralight C: its 16-bit counter (only counts up), AUTH0/AUTH1, the unreadable key pages. Needs a dump of
    a real Ultralight C to see how NFC Tools writes it.
  - [ ] The NTAG21x PWD and PACK always read as zero (6 bytes nobody can check; PACK's 2 come back to whoever
    knows the PWD), and so does the Ultralight C's 3DES key. Find out whether NFC Tools' advanced commands can
    try the factory PWD (`1B FF FF FF FF`) or the Ultralight C factory key.
  - [ ] The NFC counter reads only when it's enabled; with ACCESS `00` it's off, and the dump's counters say 0
    whatever it holds. Check what NFC Tools writes for an enabled one.
  - [ ] Optional: verify NXP's originality signature from the dump, so a fake chip shows (NFC Tools already says
    "Valid (NXP Public Key)").
- [x] **H5: README: what a clean tag's dump looks like**, how to take one, and what stays unchecked (the key or
  PWD pages, other chips). Update the salt and nonce report's "What it doesn't close" point 2 to link here.
  - [x] How to take one (NFC Tools: OTHER, Read memory, Export .nfc) and what `check` can't see: README,
    *Recovering on a computer*.
  - [x] What a clean dump looks like, page by page, for someone checking without `seedtag.py` (NTAG213).
  - [x] The salt and nonce report's point 2.

## App and docs

- [x] Make the on-screen warnings more prominent.
- [x] Warn that if the encryption password is lost, there's no way to restore the seed phrase.
- [x] Warn users to read the on-screen instructions carefully.
- [x] Explain that users need to have their NFC tag ready beforehand, and to hold it against the back of
  the phone when the app asks.
- [x] Add haptic feedback.
- [x] Explain the verification procedure in more detail on screen.
- [x] Make Verify and Restore multi-step procedures like Back up:
  - remove the password field once it has done its job;
  - add "Verify another tag" and "Restore another tag" options;
  - etc.
- [x] Add an About page.
- [x] Add a separate option that helps users find their phone's NFC antenna beforehand.
- [x] Add a disclaimer, in the app and the README:
  - The app comes without any guarantees, and the developer is not responsible for any damage.
  - Users must make sure for themselves that no malware is already installed on their phone. The app
    can't cover every possible attack vector.
- [x] **Lock on a tag that can't be made read-only.** Show the message, but don't wait for another tag to be
  scanned: that doesn't make sense. (Today the scan stays armed with *This tag can't be made read-only from this
  phone…*, `TagIo.lock`.) Now `TagResult.CantMakeReadOnly`: a message (*Can't be made read-only*), the scan ends;
  tested in `TagFlowTest`, device row 7.38.
- [x] ***Erase this backup?* wording.** Say "Make sure you have the seed saved somewhere else", and drop the
  closing "Then hold the same tag to the phone." (`Ui.kt`, `Dialog.ConfirmErase`). Both backup variants; device row 7.39.
- [x] ***Safest on a spare phone* item.** Change its last paragraph to: "If you don't have a spare phone, you can
  use your everyday phone after making sure it's offline, but be aware that it is a less safe option. For more
  details, read the "Go offline first"" (`SPARE_PHONE_DETAILS` in `Ui.kt`), completed with "…, in the checklist on Back up,
  Verify and Restore."; device row 7.40.
- [x] **Words survive switching tabs.** In Back up, type all the words and the password, then cancel the write and
  go back twice: you can now switch between Back up, Verify, Restore and Erase without the words on the Back up
  tab ever being cleared. Leaving Back up with words typed now asks (*Clear the words?*, `Dialog.ConfirmTab`
  with `backup`) and clears them; device row 7.37.
- [ ] **Clearer names** (owner, 2026-12-02): *Fingerprint* is now **Seed ID** (wallets show a different
  "fingerprint", and phones have a fingerprint sensor), *Check code* is **Tag check code**: app, `seedtag.py`, docs.
  Code names unchanged. Device row 7.107 passed 2026-12-03; tools 5.30 open.
- [x] **Security levels** (owner, 2026-11-28: option B, four levels, Careful by default). Docs on `develop`:
  `SAFETY-LEVELS.md` (what each level protects against, a tick-list per level, own passphrase with coins or dice),
  README *How careful to be*; tools row 5.28. The app: `SafetyLevel`/`SafetyStep` in `core` (tested against the
  sheet's table), the *Safety advice level* slider atop Before you start (No advice to Maximum, red to green, the
  GitHub link asking first like Settings: `Dialog.ConfirmLink`), the level's checklist items, the password step's dice advice and
  rating (`Passphrase.isWordPassphrase`, `passwordCountsAsDice`), Done's next steps; device rows 7.102-7.105 and tools 5.28 passed (2026-11-30, 2026-12-03).

## Fourth expert board (open items from [the 2026-12-21 review](reports/2026-12-21-expert-board-review.md))

F1–F37 replace the second and third boards' open items (C1, C18–C20, C31, C40, E1–E25): the fourth board checked each
and corrected several of the fixes proposed before. Ticked when done on `develop`; what a phone has to confirm is in
the test plan. Owner, 2026-12-21: fix them as recommended, on `develop`.

- [x] **F1, F27** (E1): `apk-cert` accepts only a release's layout, and checks the signatures.
- [x] **F2, F13** (C1, E2): the CI run checked by all 40 characters, *push* and no self-hosted runner.
- [x] **F2, later** (owner, 2026-12-22: yes): `sign-release.sh --run-commit <address>`, which refuses if it isn't HEAD.
- [x] **F3, F35** (E3, E4, E5, E10, E15): the last tap redesigned. *(device: DT-16; DT-11 may save the third tap)*
- [x] **F4, F22, F25** (E12, E17): a copy's last tap always says how it ended; a closed question decides nothing.
- [x] **F5** (C18, E6): erasing or writing over a protected tag, if it takes a second tap, says why. *(device: DT-12)*
- [x] **F6, F17, F18, F36**: one chip check for every scan; a tag that wobbles is never "not original" or "not possible".
- [x] **F7, F8, F15** (E8): the overlay and accessibility warnings, and banners on the two password screens left out.
- [x] **F9, F10, F11** (E19): the heir sheet, and what `seedtag.py` says without its file.
- [ ] **F12:** register SeedTag's package name and release key with Google's developer verification, announced worldwide
  for 2027 (owner: yes, eventually). Until then, a line on the heir sheet.
- [x] **F14** (C16, E7): release blockers and what a test result records. The results already in the plan are the owner's to edit.
- [x] **F16, F26** (E9, E14): never past the data area, whatever the tag claims; read-only over clean memory only.
- [x] **F19, F20, F21:** word entry: words that begin longer ones, **⌫** while retyping, the message in view.
- [x] **F23** (E16, E18): the split-screen refusal in the scan prompt.
- [x] **F24** (E24): radios watched while SeedTag is open.
- [x] **F29–F32** (E20, E23, E25): `verify --old-tag`, hand-made dumps, `gradle.properties`, the release review's docs.
- [x] **F28, F33, F34:** the smaller ones in the app.
- [x] **F37** (E21, E22): docs that fell behind the code.
- [x] **E11:** no per-tag write password (owner, 2026-12-21). Copies share one, so the app says to do it at home.

## Possibly later (second expert board, [2026-12-06](reports/2026-12-06-expert-board-review.md))

Kept for the future on the owner's word (2026-12-07); none of them is planned yet.

- [ ] **C15: tag I/O under test.** A `Type2Transport` interface in `core` (only the Android adapters stay in
  `app`), a simulated NTAG213/215/216 and lookalike (PWD, AUTH0, PROT, CFGLCK, lock bits that only add up, READ
  wrap, a NAK ends the session), and tear injection after every command: the chip never ends with a password
  nobody can derive, CFGLCK without lock bits or the mirror on, and the next scan finishes the job. Its own
  branch, after the current round's device tests.
- [ ] **C34: copies under different passwords share a salt** (it's worked out from the seed alone), so anyone
  holding two such tags sees they hold the same seed, and one Argon2id guess tests both. Needs a format v2 (salt
  from seed and password) with v1 still read; meanwhile it could be documented in `FORMAT.md`.
- [ ] **RT-8: read protection of the ciphertext.** PROT 1 with AUTH0 at the page after salt and nonce (page 10h,
  to be checked for every word count): a skim gets no offline verifier for a weak password. Costs: two taps to
  read, the PWD over the air on every check, and no reading with any NFC app (the heir's path; `seedtag.py
  tag-key` would need to work from the salt alone). A design decision, not a fix.

## Ideas

- [ ] **Error report for the developer** (owner, 2026-12-07; if it can be done safely). After a failed tag
  operation or an unexpected error, a button gathers a plain-text report the user can send back: app version,
  Android version and phone model, the step and the request, the chip's type and settings bytes, and each command
  with its reply or error (`Failed.detail`, from the technical layer). It must keep to the security rules:
  - nothing secret, ever: no words, password, entropy, key, tag secret (PWD, PACK), blob or tag text, and no
    seed ID or tag check code; only what technical details already show. A test builds reports from every
    `TagResult` and checks none of these can appear;
  - the tag's UID left out, or shortened, since it identifies the tag;
  - only when the user asks, shown in full on screen first, and never kept in memory past the wipe;
  - no network, and nothing sent by SeedTag: the user passes it on. Ways, each a decision: on screen only (read or
    photographed), a QR code, or a file the user saves with Android's own *Save as* screen (no permission, but it
    breaks "store nothing on disk", so ask first). Not the clipboard: other apps can read it;
  - `check-apk.sh` still passes: no new permission, no crash reporting library.
- [ ] **SeedTag on iPhones** (owner's question, 2026-12-22): possible, with most of the code shared, but *No internet*
  and checking the app would be lost, and Apple may accept such an app only from an organization. Settle the
  organization question first, then a small NFC test app: [the analysis](reports/2026-12-22-iphone-port-feasibility.md).
