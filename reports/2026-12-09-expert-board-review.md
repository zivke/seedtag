# SeedTag expert board review (third)

- **Date:** 2026-12-09
- **Reviewed:** `develop` at `d112588`, 36 commits after the second board's `8ad286a`
  (`reports/2026-12-06-expert-board-review.md`, C1–C42).
- **Board:** the same seven seats, each a separate Claude agent briefed as an expert with 30+ years in its field:
  **CR** cryptography and format longevity, **AN** Android platform security, **NF** NFC hardware and firmware,
  **SC** supply chain and release, **HF** human factors and inheritance, **AR** architecture, testing and
  governance, **RT** red team. The coordinator (Claude Opus 5.5) merged duplicates and wrote this report. For every
  finding rated Medium or higher it opened the cited lines itself.
- **Focus:** whether the C-fixes hold; what is new since `8ad286a`, above all protection from AUTH0 02h (`204ca87`)
  and the recheck after the tag leaves the field (`05b3edd`), which follow device test D2: both chips tested (an NXP
  NTAG213 and an NTAG215 lookalike, UID 53h) apply a newly written AUTH0 only after a power cycle.
- **What was run:** `make test` and `make check` pass (69 Python tests, all JUnit). CR wrote an independent
  implementation from FORMAT.md alone and reproduced every column of `intermediate-vectors.tsv`. CR ran the CI
  standard-library subset with the slow tests (33 tests, 114 s, OK). CR, SC and RT each built synthetic APK signing
  blocks with the test suite's own helper and ran `apk_signers` on them. RT ran `check` on synthetic hostile dumps.
- **Nothing was tested on a device.** Claims about chips, phones or Android are marked R (reasoned). NF read AOSP's
  `NativeNfcTag.cpp`: `close()`/`connect()` halts and re-selects the tag but never switches the RF field off, so it
  is no power cycle (R). That matches D2.
- **Not accessed:** `other/`, any keystore, `.env`, the owner's tag dumps, the git remotes and GitHub.

## Verdict

Nothing Critical. Every seat would trust a real seed to SeedTag on the second board's conditions (a generated
passphrase, an original NXP NTAG213/215, protected and out of strangers' reach, one copy among several, an offline
spare phone). No finding can damage or expose a backup already on a tag: the blob is written, read back raw and
checked before any settings change.

Two things stand in the way of a release:

1. **`seedtag.py apk-cert` can say *OK* for an impostor APK** (E1, High, found independently by CR, SC and RT). It
   is the heir sheet's only check of the app. It's unreleased, and the fix is a few lines.
2. **The protection's last tap needs one more pass** (E3–E5, Medium). Since D2 the "one more check" tap is the
   normal path on every chip tested, but it is shown as an error; a short lift ends in a false *This chip can't be
   protected*; and a tear at the wrong moment can leave a tag that no tap finishes. All three come from probing in
   the tap that just switched AUTH0 on, which D2 shows can never pass. One redesign fixes them together.

C1 (the release path) is unchanged and still High (E2); one sentence in RELEASING.md closes it in practice.

## Where the seats disagree

- **Per-tag write password (E11).** RT wants the NTAG PWD derived per tag (with the UID) before anything with
  protection ships, so one sniffed PWD doesn't unlock every copy. CR sees no cryptographic gain (the attacker holding
  a tag already has a full verifier) and rates it Info. Both agree it's cheap only now, before release.
- **How strict to make `apk-cert` (E1).** SC: require an empty ZIP comment and refuse repeated scheme IDs. CR and RT:
  refuse any repeated pair ID and also require both v2 and v3 blocks (closing the Android 8 v1 fallback). All
  options are compatible; the strictest set costs nothing, since every SeedTag release has v2 + v3 and no comment.
- **Severity of the missing banners (E8).** AN: Medium (CLAUDE.md promises the banner wherever a password is typed).
  HF: Low. Kept at Medium.

## The second board's items

| ID | Status now | Note |
|---|---|---|
| C1 | **Open** (owner) | E2 |
| C2 | Fixed, small remainders | Mirror repair missing on Erase/Write/Inspect (E13); an untested protection shows green (E15) |
| C3 | Fixed, one gap | A copy's *Clear old data* isn't bound to the copy's UID (E12) |
| C4, C9, C22, C25, C26, C28, C29, C30, C33, C36, C37, C39, C41 | Fixed | C28's properties parser is narrower than Java's (E23, Low) |
| C5 | Partial | Two password screens without the banner (E8); radios not observed while focused (E24) |
| C6 | Fixed | Make read-only doesn't look at raw bytes after the terminator (E14) |
| C7, C8 (wording), C10, C13, C14, C21, C42, B7 | Fixed | |
| C16 | **Partial** | The blocker list misses 7.180–7.182, and its rows expect two taps (E7) |
| C17 | Fixed on the two tested chips | Page 2 is never tested per chip (E10) |
| C18 | **Open, now likely the normal path** | E6 |
| C19, C20, C31, C40 | Open, not recorded anywhere | E22 |
| C23 | Fixed | Two edge cases (AR-6, AN-3 → E17) |
| C24 | Partial | Same two screens as E8 |
| C27 | Fixed for split screen | Pop-up windows over a full-screen SeedTag aren't covered (E16); the refusal message is hidden (E18) |
| C32 | **Wrong** | E1 |
| C35 | Fixed, with a wrong number | FORMAT.md section 7 says 77 bytes, the example's blob is 69 (E21) |
| C11, C12, C15, C34, RT-8 | Owner's decisions / deferred | |
| RT-1 … RT-9 | RT-1, RT-3, RT-4, RT-5, RT-9 fixed; RT-2 fixed in text (platform gap stays); RT-6 open (no check code after a wrong password); RT-7 done in docs but the tool is bypassable (E1); RT-8 deferred | |

## Findings

**Basis:** V = the coordinator opened the cited lines (and, where said, a seat ran them); R = reasoned from chip,
platform or GitHub behaviour.

### High

| ID | Finding | Evidence | Basis | Seats |
|---|---|---|---|---|
| E1 | **`seedtag.py apk-cert` says *OK* for an APK Android installs under another key.** It doesn't read the blocks Android reads:<br>• A repeated scheme ID: `found[scheme] = digests` keeps the **last** block, Android verifies the **first**. Attacker v2/v3 first, the genuine release blocks (public, copied from any release APK; the signing block isn't signed) after: *OK*, the release digest, exit 0.<br>• Only a v3 (or v3.1) block: Android 8 falls back to the v1 JAR signature, which `apk-cert` never looks at.<br>• The EOCD is found with `rfind`, so a fake EOCD in the ZIP comment can point at a fake block (Android requires the comment length to reach the file's end).<br>The heir sheet makes this the check before installing; an heir who follows it types the password into the impostor. Every printed or stick copy of `seedtag.py` would carry the bug for good.<br>**Fix:** refuse a repeated pair ID (any ID); require both v2 and v3; require the EOCD in the last 22 bytes with an empty comment (every SeedTag APK has none); test each layout. On the heir sheet also record the APK's SHA-256 next to the certificate. | `seedtag.py:1391-1424` (`rfind`, `found[scheme] =`); `HEIR-SHEET.md:40, 63`; seats' probes in the board scratch folders | V (tool, run by three seats; code opened); R (Android installs it) | CR, SC, RT |
| E2 | **C1, unchanged: the only check left is a 7-character commit comparison.** Moving the tag to a commit whose short SHA was ground to match (28 bits), building, moving it back and deleting the genuine run passes every documented check; `version-control-info.textproto` and the artifact name are written by the build itself. A **push** run whose full 40-character head commit is the release commit can only have built that commit's code, whatever the ref.<br>**Fix now (docs):** RELEASING section 4 and `release-tag.sh`'s last message: "*Triggered via push*; click the header's commit: the address must end in all 40 characters printed here; download the artifact from this page." Print the full SHA there. **Later:** `sign-release.sh --run <id>` with `gh api` (event, head_sha, path, conclusion) and `gh run download`. | `RELEASING.md:173-180`; `release-tag.sh:587-589`; `sign-release.sh:149-172`; `README.md:171-172` | V (scripts); R (GitHub, grinding) | SC, RT |

### Medium

| ID | Finding | Evidence | Basis | Seats |
|---|---|---|---|---|
| E3 | **The routine extra tap is shown as a failure.** On both chips tested, Back up's last tap always ends with *One more check is needed…* as a `Failed`: red text, the failure buzz, the stage bar still on *Check*, the title unchanged, and "keep it still until this window closes" above it. Users will think the backup failed, or learn to ignore red text. README step 1 and the changelog still promise one tap.<br>**Fix:** a dedicated result and prompt (e.g. *Almost done*), tick buzz, a third stage (*Write · Check · Protect*); docs say three taps. | `TagIo.kt:1218-1228`; `TagFlow.kt:413-417, 558-560`; `Dialogs.kt:232-245`; `README.md:510-514` | V | HF, AR, RT |
| E4 | **A short lift ends in a false *This chip can't be protected*.** The user is told "well away" once and "keep it still" everywhere. Lift a couple of centimetres, the chip stays powered, the recheck's probe goes through, and SeedTag switches the protection off and says protecting it "would do nothing". The same false verdict when the recheck tap itself has to rewrite CFG0 (the repair branch in `store`, or `switchOn` after a tear): `again` is null, the old AUTH0 is still latched, NotEnforced. On a genuine NXP chip both are simply wrong, and the user is left with an unprotected tag and no retry offered.<br>**Fix:** only a tap that wrote no settings may conclude NotEnforced; allow more than one recheck; quantify the instruction ("put it down a hand's width away for two seconds"); when it does conclude, say "if it wasn't well away, try again: **Check a tag** › **Protect it**". Device test: does `disableReaderMode`/`enableReaderMode` cycle the field so no lift is needed (R)? | `TagIo.kt:1038, 1163, 1230-1239`; `BackUpScreen.kt:907-908, 924-926` | V (code); R (coupling) | HF, NF |
| E5 | **A tear during the probe leaves a tag no tap finishes.** Every protected Back up now writes PROBE (`53 54 41 47`) to the last free page in a tap that can't refuse it, then zeroes it after a reconnect and a read. Lift in that window and the page keeps STAG. Next tap the chip is protected: `clearRest` (no password) is refused, `confirm` sees a non-zero probe page and returns *data after the backup that SeedTag didn't expect* with no retry, forever. *Test the protection* and Done's *Clear old data* hit the same wall; `check` calls the tag NOT CLEAN. The way out (*Remove write password*) is technical-only.<br>**Fix:** together with E3/E4: don't probe in the tap that set AUTH0 (it proves nothing on these chips). Also let `clearRest` authenticate when it has the secret, and treat a page holding exactly PROBE as SeedTag's own leftover (zero it with the password). | `TagIo.kt:564-594, 1131, 1205-1219`; `TagFlow.kt:476` | V (code); R (tear timing) | AR, NF |
| E6 | **Erase and Back up over a protected tag probably fail on the first tap (C18 on the normal path).** `switchOff` writes AUTH0 FF and reads it back, then `ndef.connect()` re-selects the tag, which drops the authentication. If lowering AUTH0 also takes effect only at the next power-up (as raising it does, per D2), the NDEF write is refused and the user reads *nothing on it changed*, while the protection is already off; a second refusal says *Use another tag*. 7.180's "Erase works" doesn't record the number of taps.<br>**Fix:** first settle it on the device (DT-1). If confirmed: after `removeProtection`, an `Unchanged` write returns "The protection is off now. Take the tag away, then hold it again to finish", not *nothing changed*, and doesn't count toward `refusedOnce`; or write Erase's TLV and zero fill as raw writes inside the authenticated session. `lockNtag` and `unprotect` are fine. | `TagIo.kt:178-186, 354-366, 455-467, 1321-1334` | V (code); R (latch direction) | NF, AR |
| E7 | **The release gate predates the recheck and AUTH0 02h.** RELEASING's blockers leave out 7.180–7.182; 7.132, 7.133, 7.136, 7.137, 7.141 and 7.144 expect two taps, so a tester either fails them or reads them loosely. 7.132–7.144 ran (if at all) before AUTH0 changed under them; 7.182 has never run on a genuine NTAG215.<br>**Fix:** add 7.181 and 7.182 to the blockers (a genuine NTAG215 for 7.182), update those rows' expected results to whatever E3–E5 end up doing, and re-run 7.132–7.144. The test plan has the owner's uncommitted results in it, so the owner makes or approves these edits. | `RELEASING.md:94-107`; test plan rows | V | AR, SC |
| E8 | **Two screens where a backup password is typed get neither the offline banner nor the accessibility notice:** Erase's *Check the password first* and Back up's *Its password* for a protected old tag. The comment says "Erase's password only checks a tag", but that password plus the tag's ciphertext is the seed, and other copies usually still exist. CLAUDE.md promises the banner wherever a password is typed.<br>**Fix:** one line in `secretsOnScreen`: `\|\| (tab == Erase && typingErasePassword) \|\| (tab == Backup && typingOldPassword)`. | `Ui.kt:186-188` | V | AN, HF |
| E9 | **An overstated capability-container size makes SeedTag's own zero fill write the configuration page.** Coordinator raised this from RT's Low: it breaks a hard rule in CLAUDE.md ("never write past the data area… AUTH0 = 00 would lock the tag"). On an NTAG213 with CC size `13h` (page 3 is OTP, so anyone holding an unprotected tag can OR one bit in, or a cheap tag ships that way), the data area claims pages 4–29h; `wrapsInside` doesn't catch so small an overstatement; `clearRest` zeroes page 28h and **29h (CFG0)**: AUTH0 = 00, every page behind whatever PWD is stored. The Finish tap then can't identify the chip and says it can't be protected; Erase is refused for good.<br>**Fix:** cap `freePages` at the chip's real data end when the layout is known (`dynLockPage - 1`), never write a page whose byte 3 is BDh or the page after it, and return `Rest.NotPossible` when the CC claims more than the chip has. Core test: a 152-byte area on a 45-page chip yields no page ≥ 28h. | `TagIo.kt:564-594`; `TagModel.kt:383, 401` | V (code path and arithmetic); R (chips accept the CC) | RT |

### Low

| ID | Finding | Fix | Basis | Seats |
|---|---|---|---|---|
| E10 | AUTH0 02h has been seen only on the two tested chips, and `confirm` never tests page 2 itself. A chip that protects pages ≥ 3 but not page 2 shows *Protected* with C17's gap back; one that rejects 02h loops on "didn't go through". | In the confirm tap (not the one that set AUTH0), write page 2 back as read, without the password; an ACK means *Only partly*. Stop with *can't protect* when AUTH0 won't read back 02h twice. Say plainly where 02h is untested. | V code; R chips | NF, RT |
| E11 | One write password for every copy (derived from the AES key), sent in clear at least twice per protected Back up and on every Erase, overwrite, Test and read-only. One sniff, or one emulated "copy" the owner tests, gives full control of every copy's settings: PROT 1 plus a new PWD makes a copy unreadable for good. | Owner's decision, cheap only before release: derive PWD/PACK per tag, `HMAC(tag secret, label ‖ UID)`, new vectors, `tag-key` takes the UID. Otherwise say in plain text where Erase of a protected tag starts that the password goes over the air. | V code; R RF range | RT (CR: Info) |
| E12 | A copy's *Clear old data* (`ClearRest(text)`) carries no UID; holding the original (same text, already clean) reports success while the copy keeps its old data. | Carry the copy's UID through `CopyWritten` into `ClearRest`; TagFlowTest case. | V | AR, NF |
| E13 | The mirror repair (`mirrorOff`) runs only in Finish, Protect and Unprotect; a tear in `switchOff` during Erase/Write/Lock can switch the mirror on over the backup, after which Inspect sees "other" content and nothing in SeedTag can recover the tag. | Call `mirrorOff(tag, null, null)` at the start of inspect, read, write and erase. | V code; R tear | NF |
| E14 | Make tag read-only checks only the NDEF message, then freezes whatever lies after the terminator for good (a torn zero fill, E5's STAG, or data an attacker placed there). | Before the lock writes, in the authenticated session: zero the free pages, or refuse. | V | NF |
| E15 | An untested protection (the normal state after any restart, and also left by E4/E5's interrupted flows) is a green *Yes: changes need a password*; an interrupted recheck says "unprotected" (`CLEARED_BACKUP`, `NotYet`) while AUTH0 02h is on, and `NOT_YET` names **Protect it**, which Check a tag doesn't show for a protected tag. | Untested = neutral/caution with **Test the protection**; a `Guarded` value for "on, untested"; name the button Check a tag will show; a stale recheck failure becomes `ProtectUnchecked`. | V | RT, AR, HF |
| E16 | C27 misses another app's pop-up/freeform window (or a second display) over a full-screen SeedTag: it can be top-resumed, take reader mode and the next tap, or cover a warning. | Treat `!topResumed` like split screen for writing scans; do the `changesTag` check on the request taken under `scanLock`. | R; V code path | AN, RT |
| E17 | Dismissing *This isn't an original chip* with Back leaves `finishing` set; after leaving Back up its Guard secret is zeroed, and a later **Protect it** re-arms that Finish with an all-zero secret (the UID binding makes it fail). | Dismiss = `leaveUnprotected()`; clear `finishing` in `forgetGuard`, `checkAnotherTag`, `scanToCheck`; refuse an all-zero secret in `TagIo`. | V | AN |
| E18 | Split screen: the refusal is set as `dialog` while *Ready to scan* is drawn, so it isn't seen; after a successful full-screen write it pops up stale over *Backup done* ("Nothing was written"). | Show it as the scan prompt's error, or refuse to arm a write in split screen. | V code; R runtime | HF |
| E19 | Heir sheet: `verify` on a 0.4.2 tag says *NOT VERIFIED… don't trust it* (exit 3) with nothing on the sheet to explain it; and the sheet sends the heir into *Erase a tag* to read a tag check code (RT-6 still open). | A "written with SeedTag version ___" line and a note about `--old-tag`; show the check code in the wrong-password dialog from Careful up and point the sheet there. | V | HF |
| E20 | `verify --old-tag` accepts a derived salt with a random nonce, which no honest writer makes (96 free bits a malicious build could use). | With `--old-tag` and a random nonce, compute the derived salt; equal means FAIL. Mirror in `SeedBox`; test row. | V | CR |
| E21 | FORMAT.md: section 7 says the example blob is 77 bytes, it's 69 (ciphertext 24 bytes); the example isn't machine-checked; the licence list omits `intermediate-vectors.tsv`; section 5 reads as if ciphertext and tag were two columns; one sentence on libsodium's 16-byte salt for the derived-salt label. | Fix the number, test the code block against the TSV row, the nits. | V (coordinator checked 69) | AR, CR |
| E22 | Docs and TODO lag: README step 1 "all on the same tap", CLAUDE.md "One more tap"; FORMAT.md, a `TagModel.kt` comment and the changelog blame the delayed AUTH0 on "a lookalike" (the NXP chip does it too); a `TagIo.kt:1057` comment says page 3; the changelog files unreleased protection behaviour under *Fixed*; TODO.md doesn't record C1, C18, C19, C20, C31, C40. | Update; fold the unreleased protection "fixes" into the *Added* entry; a "Second and third board" section in TODO.md. | V | AR, HF |
| E23 | `check-deps.py` splits `gradle.properties` on `=` only; `key:value`, `key value` and `\u` escapes switch verification off past it (the Makefile's `--dependency-verification=strict` still wins). | Allow only `^[A-Za-z0-9_.-]+=[^\\]*$` lines. | V | SC |
| E24 | Airplane mode, Wi-Fi and Bluetooth are read only on resume and focus; a radio coming back while SeedTag keeps focus leaves the green line. | A `ContentObserver` on the four `Settings.Global` URIs while resumed. | V code; R | AN |
| E25 | `seedtag.py`: `check` ignores page lines at or past `Pages total` (still *Clean*); the dump's NXP signature is never checked though a note implies it could show a genuine chip; the newer-format FAIL lacks the app's "someone may have changed this tag" hint. | FAIL on extra or repeated pages; say "signature not checked" (or check it); add the hint. | V (RT's probe) | RT |

### Info

- `scanDone` matches the in-flight scan by identity, and `tapAgain` re-arms the same object; a microsecond window
  could zero arrays under a second flight (AR-6). Re-arm with a copy, or count flights.
- `TagIo.kt:96-97` drops `SeedTagException.detail` (AR-7).
- The recheck decision (`again = … takeIf { !recheck }`) has no test; move it into core as a pure function and test
  its truth table (AR-9; part of C15).
- CI's standard-library subset leaves out `ApkCert` (SC-5); a README-only push skips the policy checks that read
  README's section names (SC-6).
- `freePages(data)?.last` on an empty range gives the last data page, not null (NF-8): fails safe with the wrong
  message.
- "Wi-Fi and Bluetooth are still on … turn **it** off": plural (AN).
- C39: the "NFC Tools on another phone" export could add "in airplane mode, delete the export after" (AN).
- Paranoid's reason for read-only instead of the protection ("a stranger locking it") is now covered by AUTH0 02h;
  the real reason is that no password goes over the air or stays on the chip (HF).
- CR-4: AUTH0 02h changes nothing cryptographically; AUTHLIM 0 allows an online 32-bit PWD search by whoever holds
  the tag, which gains nothing physical possession doesn't already give.

## Recommended order

1. **E1** (apk-cert), with its tests, before any release that ships it.
2. **E3 + E4 + E5** as one change to the last tap: switch on, then ask for the next tap with a neutral prompt and a
   third stage; probe only in a tap that wrote no settings; allow repeated rechecks before NotEnforced; zero a
   leftover PROBE with the password. Then E15 and E10 on top.
3. **DT-1** on the device, then **E6** if the latch is symmetric.
4. **E8**, **E9** (one line and a small cap, each with a test).
5. **E2** docs sentence (owner's decision on C1 otherwise unchanged), **E7** with the owner, **E22**, **E21**.
6. The owner's decision on **E11** before protection ships.
7. The Lows as time allows.

## Device tests

| # | For | Steps | Expected |
|---|---|---|---|
| DT-1 | E6 | NXP NTAG213 and the NTAG215 lookalike, each protected at 02h and taken away since. **Erase a tag** with the right password, holding the tag still on one tap. Then Back up over a protected backup the same way (7.141). Count the taps. | One tap each: lowering applies at once, E6 is moot. If the first tap says *didn't take the erase… nothing changed* and a dump then shows AUTH0 FF: E6 confirmed. |
| DT-2 | E4 | Back up with protection; at *One more check*, lift the tag only ~1 cm (or slide it off the spot) for under half a second, 5 times per chip. Then **Check a tag** › **Protect it**, taking the tag fully away between scans. | Today: some *This chip can't be protected*, then protected via Check a tag (the verdict was false). After the fix: never the false verdict. |
| DT-3 | E4 (idea) | Debug build: after AUTH0 is set, `disableReaderMode`, wait 200 ms, `enableReaderMode`, probe the rediscovered tag without moving it. | If the probe is refused, the field really drops and no lift is needed. |
| DT-4 | E5 | Back up with protection, 20×: lift the instant *Checking that it refuses changes…* shows on the last tap; dump the last free page each time; then hold the tag still. | Today: sometimes STAG left and an endless *data after the backup*. After the fix: the next taps finish *protected*, `check` clean. |
| DT-5 | E10 | On every chip to be called supported (still: NXP NTAG215/216, FM11NT021): protect, take the tag away, hold it again; send `A2 02` + page 2's own bytes with no PWD_AUTH. | NAK. |
| DT-6 | E9 | Spare **unprotected lookalike** only (it's permanent): NFC Tools writes page 3 = `00 00 01 00` (CC → `E1 10 13 00`); Back up a throwaway seed; dump. | Today: page 29h reads `00 00 00 00`. After the fix: unchanged, the tag reported as unclearable. |
| DT-7 | E8 | TalkBack on, or airplane mode with Wi-Fi back on: **Erase a tag** › **Check the password first**; Back up › a protected old tag › **Type its password**. | After the fix: both banners on both screens. |
| DT-8 | E16 | Samsung pop-up view (or desktop windowing): NFC Tools' Read tab as a pop-up over a full-screen SeedTag at the write; hold the tag. | Record who gets the tag. After the fix: the banner, and the write waits. |
| DT-9 | E1 (host) | Sign a debug APK with a test key (v3 only), append a v3 pair copied from a release APK; `apksigner verify --print-certs`; `adb install` on Android 9+. | Installs under the test key. `apk-cert`: OK today, FAIL after the fix. |
| DT-10 | E2 (host, next release) | On the tag's run page, open the header's commit link and compare all 40 characters with `release-tag.sh`'s. | Equal; record it in the test plan. |
