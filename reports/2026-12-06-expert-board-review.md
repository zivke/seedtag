# SeedTag expert board review (second)

- **Date:** 2026-12-06
- **Reviewed:** `develop` at `8ad286a`. That is 146 commits since the first board's review at `df24ec4`
  (`reports/2026-11-16-expert-board-review.md`) and 186 since v0.4.2.
- **Board:** seven seats, each a separate Claude agent briefed as an expert with 30+ years in its field. The six seats
  of the first board are kept and a red team is added.

  | Seat | Expertise |
  |---|---|
  | **CR** | Applied cryptography and format longevity |
  | **AN** | Android platform security |
  | **NF** | NFC / RFID hardware and firmware |
  | **SC** | Supply chain and release engineering |
  | **HF** | Human factors, self-custody and inheritance |
  | **AR** | Architecture, testing, licensing and governance |
  | **RT** | Adversary / red team (new) |

  The coordinator (Claude Opus 5.5) merged duplicate findings and wrote this report. It opened the cited lines of
  every finding rated Medium or higher itself, and ran `dash -n` on `sign-release.sh` and `javap` on
  `Settings.Global`. The Basis column says what rests on code and what on chip or platform behaviour.
- **Scope:**
  - all of `core/`, `app/` and `tools/`; the build, CI, devcontainer, signing and release setup;
  - every document: README, FORMAT, SAFETY-LEVELS, HEIR-SHEET, RELEASING, TODO and the changelog;
  - the earlier reports, with their ticks checked against the code.
  - New since the first board: the tag write password, called *protection against changes* (B17), SeedTag's own
    Make read-only on NTAG21x, the derived salt and nonce (B5), `TagFlow`, the start page, the safety levels, the
    three text layers, Close SeedTag, and the release scripts.
- **What was run:**
  - `make test`: 137 Kotlin tests passed, 1 skipped (CrossTest runs only under test-cross).
    `test_seedtag.py`: 60 OK, 2 skipped.
  - `make test-cross`: 12/12 backups open both ways, and both sides seal byte-identical texts.
  - The four checkers pass, along with `check-deps.py --config` and the wrapper-jar hash.
  - CR wrote an independent implementation of FORMAT.md sections 2 and 6 from the text alone. It reproduced all
    21 rows of the three vector files to the byte. CR also ran a full-parameter `verify --builtin` under `-I -S`.
  - AR probed the compiled `TagFlow` with 1,456 transitions: no invariant broke.
  - RT and HF ran `seedtag.py` on synthetic and Trezor-vector inputs only.
  - AN disassembled the release dex and confirmed that the zeroing in `SecretChars.clear()` survives R8.
- **Nothing was tested on a device.** Claims about chips, phones or Android behaviour are *reasoned*.
- **Not accessed:** `other/`, any keystore, `.env`, the user's tag dumps, the git remotes and GitHub.

## Verdict

No seat found anything Critical. There is one High finding, and it is in the release path, not the app. Every seat
would trust a real seed to SeedTag under conditions that largely overlap:

1. **Password:** the generated 7-word passphrase (or a dice-made one), never a chosen one.
2. **Tag:** an original NXP NTAG213/215, protected, kept out of strangers' reach, and one copy among several, next
   to a metal or paper copy of the seed.
3. **Phone:** a factory-reset spare phone on Android 14+, offline, with debugging off and no accessibility service.
   Close SeedTag and restart at the end.
4. **Check once:** show the words once and compare them, and run `seedtag.py verify` once on another computer.
5. **Before the next release:** run the device rows that were never run. These cover the whole default *protect on
   Back up's last scan* path (7.132–7.144) and SeedTag's own read-only on genuine NXP chips (7.63).

The cryptography is in the best shape of any area. CR calls the format independently implementable to the byte. The
built-in Argon2id and AES-GCM are correct against RFC 9106 and SP 800-38D. The tag password sent over the air gives
no shortcut past Argon2.

The new risks come in five groups:

- **Protection is trusted, not verified** (C2, C3). *Check a tag* calls any password setting on the chip "your
  password" and prints a fixed "AUTH0 03h". A torn CFG0 write, or a stranger's own password, looks protected
  when it isn't. Back up's last scan can loop forever on such a tag. Every scan after a write is bound to the
  backup's *text*, not the *tag*, and copies are now identical by design. A copy can therefore be reported "read back
  and protected" when the original was held, and Make read-only can lock the wrong tag.
- **Phishing through the tag or around SeedTag** (C6, C7). A tag can carry a web link or an app-store link next to
  the genuine backup. *Check a tag* still shows ✓ with a generic amber note. A fake "newer format" backup makes
  SeedTag itself say *Update the app*. Any installed app, with no prompt, can open when the tag touches the phone
  and pose as SeedTag. Nothing tells users that SeedTag never opens by itself. Heirs are the most exposed.
- **Live signals overclaim** (C5, C8). A green "no app on this phone can send out what you type" rests on the
  airplane-mode setting alone, and that warning no longer appears where the seed is typed. The accessibility banner
  asks the user to judge a name the malware chooses.
- **Recovery by someone else is thin at the default level** (C10–C14). At Basic, the seed ID and tag check code that
  the heir sheet relies on are hidden. Basic never mentions heirs. Only one of the two password copies is ever
  checked. Lost-password tags can't be erased.
- **Release integrity** (C1, C4, C16). A compromised container can produce a CI run that every scripted check
  accepts. `sign-release.sh` fails under Debian/Ubuntu's `/bin/sh`. The next release is one 186-commit batch with 99
  untested device rows.

## Where the seats disagree

- **Accessibility banner (C8).** AN would tell users to turn off *every* listed app. HF would keep "if you don't
  recognize it" for start-page tidiness but re-show the banner on secret screens. Both agree that the current
  "recognize" wording is exploitable. The owner decides how strict to be with legitimate helpers (password-manager
  autofill, automation apps).
- **Open reading (RT-8).** RT offers read protection of the ciphertext (PROT 1 from page 10h), so a skimmer gets no
  offline verifier. HF and CR value the heir's "any NFC reader app" path and the protection staying optional. This
  isn't a defect. It's a trade-off that should be decided explicitly.
- **Repairing a half-on protection (C2).** NF would repair it silently in Finish and show it in *Check a tag*. RT
  wants the user told that someone else's password is on the tag. Both fit: repair it when the PACK proves the
  password is ours, warn when it isn't.
- **The next release (C16).** AR proposes shipping the start page and the wording first, and protection by default
  once its rows pass. The other seats only ask that the rows pass before any release that includes it.
- **`verify` on random salt and nonce (C9).** CR wants a non-zero exit unless `--old-tag` is given. That makes every
  0.4.2 tag need the flag. The owner decides between a hard fail and only a clearer stdout verdict.

## Earlier findings: where the tick is wrong or partial

| ID | Status now | Why |
|---|---|---|
| B5 covert channel | **Partial** | The derivation is right and independently reproduced, but `verify` passes the malicious case (C9) |
| B7 second tag | **Partial** | The copy path exists. Retyping a generated passphrase in a new Back up still shows red "Weak … Use a passphrase" |
| B10 `seedtag.py` long-term | **Partial** | CI on the newest Python skips the standard-library path when wheels don't install (C37) |
| B11 APK-to-tag binding | **Not fixed**, and weaker than recorded | C1 |
| B13 Erase over-promises | **Partial** | "If the password may be known, move the funds" is only in the README |
| B17 (c) torn CFG0 / mirror | **Partial**, though TODO ticks it | Caught only on the same tap; the repair is blocked and a partial AUTH0 isn't covered (C2) |
| B18 key and succession | **Partial, regressed** | The scheme flags added for it break under dash (C4); no SECURITY.md or CONTRIBUTING.md |
| B20 Erase edges | TODO stale | The raw check after the zero fill is done (`TagIo.kt:400-403`) but still unticked |
| B21 known-answer test | **Partial** | The app has one; `seedtag.py encrypt` doesn't (C33) |
| B23 screen readers | **Partial** | The neutral notice skips every password screen (C24) |
| B1, B14 | **Not fixed** | No out-of-band anchor; no CI-vs-local hash pair recorded since the toolchain bump |
| B44 branch hygiene | **Partial** | `start-page` is merged but kept; old `tag-write-password` is still on origin |
| I12 / B4 memory | **Correction** | Bouncy Castle 1.86 *does* clear the 64 MiB Argon2 memory on normal completion (CR, from bytecode). What stays is H0, the temp block and the `SecretKeySpec` copies of the AES key. The README's list stays honest; the 11-16 report's "un-zeroed 64 MiB" was wrong |

Fixed, as checked by the seats: B2 (NTAG21x, device row 7.63 still open), B3 (NTAG21x), B4, B6, B8, B12, B15, B16
(flow), B19, B22, B24, B26, B27, B28, B29, B30, B31, B36, B39, B40, B42, B45, B47, I6, I8, I13.

## Findings

Severity is the board's, after merging. **Basis:** V = the cited lines were opened (and, where stated, run);
R = reasoned from chip, platform or GitHub behaviour.

### High

| ID | Finding | Evidence | Basis | Seats |
|---|---|---|---|---|
| C1 | **A fake CI run can pass every check in `sign-release.sh` without touching the tag.**<br>1. A compromised container pushes a *branch* named `vX.Y.Z`, whose own `build.yml` runs on it.<br>2. The branch points at a commit whose 7-character short SHA was ground to match the release commit's (28 bits; seconds to minutes).<br>3. The container deletes the genuine tag run.<br>The run summary, the artifact name and `version-control-info.textproto` are all written by the build itself. The remote-tag check never fires. **Fix:**<br>• Now, in the docs: compare all 40 characters of the run's commit and check that the ref is a tag.<br>• Then `sign-release.sh --run <id>` via `gh api`: require `event == push`, `head_branch` = the tag, the full `head_sha`, `path` = build.yml and attempt 1. Download the APK with `gh run download`.<br>• Refuse if a branch named like the tag exists, in `release-tag.sh` too.<br>• Longer term: an attestation or a host rebuild. | `RELEASING.md:157-166`, `release-tag.sh:115, 587-589`, `build.yml:57-73`, `sign-release.sh:149-172` | V (scripts); R (GitHub UI, token scope, grinding cost) | SC |

### Medium

| ID | Finding | Evidence | Basis | Seats |
|---|---|---|---|---|
| C2 | **The protection state is assumed, not read.**<br>• `protection` is `Write` for any AUTH0 ≤ the last page. *Check a tag* says "Yes: changes need your password", and the technical line is fixed text saying "AUTH0 03h".<br>• A torn CFG0 write (AUTH0 23h, or mirror bits on) or a stranger's own password covering only the settings pages both look protected while the backup's pages are writable by anyone.<br>• The Protect button is offered only for `Off`.<br>• Back up's last scan: `store` returns *switched on* without checking AUTH0, `confirm` fails with `retry = SwitchOn`, `guarded()` drops the retry, and the same Finish re-arms forever.<br>• A mirror-corrupted tag can't be repaired by any path, because each one checks the content first.<br>• *Protection on, not tested yet* sends the user to a button that isn't shown.<br>**Fix:**<br>• Call it SeedTag's protection only for AUTH0 = 03h, PROT 0, AUTHLIM 0 and mirror off; anything else shows a caution and offers a repair.<br>• Print the real AUTH0.<br>• Rewrite CFG0 in the already-on branch after a successful PWD_AUTH, and keep `retry` through `guarded()`.<br>• Switch a mirror off before the content check.<br>• Offer *Test the protection*.<br>• Tests for AUTH0 07h/23h/2Bh and mirror bits; device test D1. | `Ntag.kt:79-84`; `ReadScreen.kt:224, 237, 258-279`; `TagIo.kt:982-987, 1075, 1086-1094, 1108-1113, 936-943`; `SeedTagViewModel.kt:1180-1184` | V (code); R (tear outcomes, no anti-tearing on CFG pages) | NF, RT, HF |
| C3 | **Every scan after a write is bound to the backup's text, not the tag.** `Finish`, `ClearRest`, `Lock`, `Protect` and `Unprotect` carry only the expected text, and since B5 + B7 copies have identical text.<br>• Example: the copy's second scan is made with the original held instead. If the copy was blank, its write was format-only and never read back. The app reports "the copy was written and read back … protected", while the copy is unverified, unprotected and uncleared.<br>• The same mix-up during Make tag read-only locks the wrong tag for good.<br>**Fix:**<br>• Carry the written (or checked) tag's UID into these requests; for random 08h UIDs fall back to content only.<br>• On the copy's check scan, refuse the original ("this is the first tag; hold the copy").<br>• Add `TagFlowTest` cases with a different UID. | `TagModel.kt:22, 33, 57`; `TagFlow.kt:146, 412-436`; `TagIo.kt:484-494, 526-535, 798, 936-944`; `Dialogs.kt:385-388` | V (code); R (scenario) | AR |
| C4 | **`sign-release.sh` is not POSIX sh.** Line 181 uses a bash array under `#!/bin/sh`. Under dash (Debian/Ubuntu `/bin/sh`) it runs every check, prints "built from vX.Y.Z", then stops with `Syntax error: "("` before signing. It fails closed, but it blocks the next release on a Linux host and invites a hand-typed `apksigner` next to the key. **Fix:** inline the flags (or `set --`); add `dash -n` and `bash --posix -n` for every `#!/bin/sh` script to `make check`; add the dash case to row 5.31. | `tools/sign-release.sh:1, 181-186`; `RELEASING.md:19` | V (`dash -n` fails at 181) | SC |
| C5 | **The offline signal overclaims and isn't shown where the seed is typed.**<br>• Only the start page reads airplane mode. No task banner covers it, although the changelog says these warnings show "on every screen" and the README says "in every task". Row 7.94 still expects it in the tasks.<br>• The green line "no app on this phone can send out what you type" rests on `AIRPLANE_MODE_ON` alone. Android 13+ remembers Wi-Fi or Bluetooth turned back on in airplane mode.<br>• `Settings.Global.WIFI_ON` and `BLUETOOTH_ON` are public constants, readable without permission like the two settings the app already reads. The code comment, CLAUDE.md and the README say a permission is needed.<br>**Fix:**<br>• Read both settings (1 or 2 = on, wrapped in `runCatching`). Green only when all three radios are off; amber "Wi-Fi is still on" otherwise.<br>• Reword the green line to "the phone has no connection SeedTag can see".<br>• A compact red banner on the steps where secrets are typed or shown.<br>• Correct the comment, CLAUDE.md, the README and the changelog. | `HomeScreen.kt:50, 91-111`; `Ui.kt:162, 248, 316-379`; `MainActivity.kt:276-288`; `changelog.md:17-18`; `README.md:304-309` | V (code, docs, `javap`: both constants public); R (stored values, airplane-mode memory) | AN, HF |
| C6 | **A tag can carry a link or an app next to the real backup, and SeedTag doesn't flag it as such.**<br>• A URI record or an Android Application Record opens the browser or a store page on any phone that touches the tag outside SeedTag.<br>• With the genuine Text record alongside, *Check a tag* shows ✓, the right seed ID and one generic amber note ("expected if … another app").<br>• Differences are shown only after a successful decrypt. A fake `02…` "newer format" blob gets SeedTag's own *Update the app*, with no tamper hint.<br>• Make read-only, Protect and Remove compare only the first Text record, so they can make the bait permanent (RT-4).<br>**Fix:**<br>• Classify records: URI, Smart Poster, AAR and MIME get their own danger notice ("someone changed this tag; don't open it; write a fresh backup to a new tag").<br>• Show differences on every outcome, including a wrong password, a newer format or a malformed backup.<br>• Add a tamper hint to the newer-format error.<br>• Make read-only and Protect require the byte-exact message.<br>• A heir-sheet line: "if touching the tag opens a website or a store, someone tampered with it". | `TagIo.kt:653, 778-787, 798, 941`; `Components.kt:173-183`; `TagFlow.kt:482`; `Errors.kt:20-23` | V (code; `seedtag.py` output for a `02` blob); R (Android dispatch, store squatting) | RT |
| C7 | **Any installed app can open when the tag touches the phone and pose as SeedTag.** The NFC permission is granted without a prompt, and an `NDEF_DISCOVERED text/plain` filter launches the app holding the blob, outside every defence SeedTag has. Nothing anywhere says that SeedTag never opens by itself, and the heir sheet even suggests "any NFC reader app". **Fix:** one plain sentence on *Ready to scan* or the start page, on *Backup done*, in the README's safety section and in the heir sheet: "SeedTag never opens by itself when a tag touches the phone: open SeedTag first, then hold the tag. If any app opens when you touch the tag, it isn't SeedTag: never type the password into it." | `MainActivity.kt:150-161`; `HEIR-SHEET.md:66`; grep of all docs | V (docs, code); R (permission model) | RT |
| C8 | **The accessibility banner asks the user to judge a name the malware chooses.** It lists non-system services by their own label and says "If you don't recognize it…". Malware routinely calls itself "TalkBack" or "Google …". On Android 8–13 this banner is the only defence. **Hide** on the start page also silences it on the Words, Check your words and Restore screens. **Fix:**<br>• Say that every listed app was installed by someone, that none is part of Android whatever its name, and that every one should be turned off before entering a seed (owner's call on strictness).<br>• Show the package name with technical details on.<br>• Let **Hide** cover only non-secret screens. | `MainActivity.kt:105-108, 209-217`; `Ui.kt:383-397`; `README.md:950-951` | V (code); R (malware naming) | AN, HF |
| C9 | **`seedtag.py verify` says `OK` and exits 0 for exactly the salt and nonce a malicious writer would use.** Random-looking salt and nonce only warn on stderr. *Mismatch*, the only failing case, is one no attacker would produce. **Fix:**<br>• Print `OK (derived)` or `NOT VERIFIED: salt and nonce are random` on stdout.<br>• Exit 0 only for *derived*, and 3 for *random* unless `--old-tag` is given.<br>• Extend the test and add a tools row. | `seedtag.py:1404-1419`; `SeedBox.kt:93-111` | V (probe: random salt and nonce → `OK`, exit 0) | CR |
| C10 | **At Basic, the identifiers the plain text and the heir sheet rely on are hidden.** The seed ID and tag check code are technical below Careful, on *Check a tag*, *Show the seed phrase* and *Backup done*. Yet:<br>• the plain text says "You'll get ✓ and the seed ID" and "compare it with the one shown after the backup";<br>• *Close SeedTag?* suddenly shows the seed ID;<br>• the heir sheet says the check code is "shown without the password", and the only screen that does so is Erase;<br>• after a wrong password no screen shows the check code, so a swapped tag looks like a typo (RT-6).<br>An heir's fresh install opens at Basic. **Fix:**<br>• Show the seed ID at every level (it isn't secret).<br>• Show the tag check code in the wrong-password dialog.<br>• Correct the heir sheet's wording.<br>• Make the Close dialog match *Backup done*. | `ReadScreen.kt:61-62, 94-98, 140-142`; `BackUpScreen.kt:773`; `Dialogs.kt:453-456`; `EraseScreen.kt:180-182`; `HEIR-SHEET.md:36-40` | V | HF, RT |
| C11 | **Basic, the default level, never mentions inheritance.** The heir sheet starts at Careful. Basic's summary lists a lost tag, a rewritten tag, a forgotten password and a dead phone, but not the owner's death. **Fix:** add the cheap step to Basic: "tell someone you trust that this exists, or fill in the heir sheet". Keep the full sheet with codes at Careful. The fix depends on who Basic is for (owner question). | `SafetyLevel.kt:15, 84`; `BackUpScreen.kt:824-880` | V | HF |
| C12 | **Only one of the two written password copies is ever checked**, and with your own password (Paranoid and Maximum) Repeat isn't even labelled "from your written copy". SAFETY-LEVELS says every level checks "what you wrote down". The heir sheet relies on copy 2 ("try the other copy"). **Fix:**<br>• Ask for two written copies now.<br>• Add a next step at every level: check a tag once more, typing from the *second* copy.<br>• Label Repeat the same way for your own password.<br>• Correct SAFETY-LEVELS. | `BackUpScreen.kt:567, 603-621, 644`; `SAFETY-LEVELS.md:53, 74-75`; `HEIR-SHEET.md:26-27, 81-82` | V | HF |
| C13 | **Paranoid's coin-or-dice passphrase is first asked for at step 5**, with the seed already typed and the idle wipe (3 + 1 minutes) running. Nothing in *Before you start* says to prepare it, and the word-list lookup sends people to a computer. **Fix:**<br>• From Paranoid on, a *Before you start* item, "make your passphrase before you start", with the coin steps behind *Learn more*.<br>• At the password step, "if you don't have it ready, go back and make it first".<br>• An offline source for the list, such as a printed sheet. | `Components.kt:633-706`; `BackUpScreen.kt:84-90, 572-581`; `SeedTagViewModel.kt:186-188` | V | HF |
| C14 | **Losing every password copy leaves tags nobody can erase**, and the loss table doesn't say so. Protection is on by default, so without the password neither Erase nor Back up can touch those tags. "Lost" may only mean misplaced. **Fix:** in README's loss table and next to *This password is the only key*:<br>• "Unless you know the copies were destroyed, treat them as found: move the funds."<br>• "Old tags can't be erased without their password: destroy them." | `README.md:403-404`; `EraseScreen.kt:129-134`; `BackUpScreen.kt:196-199, 560-570` | V | HF |
| C15 | **The tag I/O that changes chips for good has no automated test, and its design keeps it that way.** `TagIo.kt` has 1,395 lines and 25 write call sites. It calls Android NFC classes directly and keeps process-wide caches. The chip *rules* are in core and tested; the *sequencing* isn't: store → PWD_AUTH → AUTH0, reconnects after a NAK, the lock loop, Erase's six steps and Finish. A reordering lands with `make test` green, and on a chip it's permanent. **Fix:**<br>• A `Type2Transport` interface in core, with only the Android adapters left in `app`.<br>• A simulated NTAG213/215/216 and lookalike with PWD, AUTH0, PROT, CFGLCK, OR-ed lock bits, READ wrap and NAK-ends-session.<br>• Tear injection after every command, asserting the chip never ends with an underivable password, CFGLCK without lock bits, or the mirror on, and that the next scan converges. | `TagIo.kt` (structure); `TagIo.kt:429, 594-643, 674-675, 1349` | V (structure); R (risk) | AR, NF |
| C16 | **The next release is one very large batch that hasn't been tried on a device**: 186 commits, 80 changelog entries, 99 ⬜ rows and 1 ❌. Among them: all of protection-by-default (7.132–7.144), read-only on genuine NXP (7.63) and the tear rows. RELEASING asks only for "the rows for what changed", which is now most of the plan. **Fix:**<br>• A "release blockers" list in RELEASING.md: rows that must be ✔️ on two genuine NXP chips per model.<br>• Optionally a staged release: the start page and wording first, protection by default after its rows pass. | `reports/2026-11-11-manual-test-plan.md`; `changelog.md`; `RELEASING.md:90-91` | V (counts) | AR, NF |

### Low

| ID | Finding | Evidence | Basis | Seats |
|---|---|---|---|---|
| C17 | With AUTH0 = 03h, page 2's static lock bytes stay writable. Anyone can lock pages 3–15 of a *protected* NTAG21x for good, which blocks Erase and overwrite. The README and the Protect dialog promise "no phone can … make it read-only". On NTAG21x, AUTH0 can be 02h (the 11-07 limit was Ultralight C's). **Fix:** 02h for new protections once device test D2 passes, still accepting 03h; meanwhile correct the claim. | `Ntag.kt:137-138`; `README.md:546-550`; `Dialogs.kt:680-683` | V; R (datasheet) | NF, RT |
| C18 | Back up over a protected tag, Erase and Make read-only switch the protection off first. If the write is then refused, the message says "nothing on it changed" (and the second time "use another tag"), but the tag is now unprotected. **Fix:** switch it back on in the same session, or say so. | `TagIo.kt:160-168, 338-348, 441-446, 859-895` | V | NF |
| C19 | `seedtag.py check` fails bytes that SeedTag never clears: NTAG215/216 pages beyond the CC-declared area (80h–81h, DEh–E1h). It then says a current SeedTag would clear them. **Fix:** zero them on an identified layout (never past the dynamic lock page) or change the message. | `seedtag.py:1180, 1222`; `TagIo.kt:557-561`; `TagModel.kt:345-348` | V; R (sizes) | NF |
| C20 | "Genuine" rests on two copyable bytes. NTAG21x's `READ_SIG` (a secp128r1 originality signature) could be checked offline with Bouncy Castle, with no new dependency. | `Ntag.kt:156, 172`; TODO.md:493 | R | NF |
| C21 | `check-plain.py` doesn't scan `core`. "Checksum mismatch … BIP39" shows in red on Back up's Words step at Basic, and "seedtag.py" and "not Base64" reach plain errors. **Fix:** scan `core/src/main` with the same exemptions; reword `Errors.kt` and keep the expert text for `detail`. | `check-plain.py:113`; `Errors.kt:16-23, 42, 48`; `SeedBox.kt:404, 408` | V | AR |
| C22 | CI runs none of the policy checkers or lint, so the documented rules hold only locally. **Fix:** run the four Python checkers in `test.yml` (no Gradle, no network). | `test.yml:69`; `build.yml:45` | V | AR |
| C23 | Secret lifetimes are hand-maintained:<br>(a) `wipeAll()` doesn't close `ConfirmPrepare` (harmless today);<br>(b) `tagSecret` survives leaving *Check a tag* and isn't counted in `holdsSecrets`, so the idle wipe skips it;<br>(c) the main thread zeroes arrays the NFC thread is copying, unsynchronised. In a nanosecond window this could store a half-zeroed tag password nobody can derive (reasoned).<br>**Fix:** a sealed `Dialog.Question` closed wholesale; count or zero `tagSecret`; a per-request `cancelled` flag; zero shared arrays only after the scan's result is handled. | `SeedTagViewModel.kt:231-235, 440-441, 1258-1264, 1355-1360`; `TagIo.kt:958, 1048-1053, 1183-1186` | V (a, b); R (c) | AR |
| C24 | The neutral *Accessibility is on* notice appears only where words are shown, never on a password screen, although TalkBack speaks every key. | `Ui.kt:182-189` | V; R | AN |
| C25 | On Android 12+ the debugging warning leaves out that adb can read every word on screen as text (`uiautomator dump`) and tap for the user. The README implies adb can't see the screen there. | `Ui.kt:347-360`; `README.md:275-281` | R | AN |
| C26 | On Android 8–11 the app never says that overlays can't be hidden or detected there. "Warns if it detects…" overstates it on those versions. | `Components.kt:688-689`; `InfoPages.kt:239-243`; `MainActivity.kt:170-187` | V; R | AN |
| C27 | In split screen, another resumed app can take the NFC reader during SeedTag's scan and write to the tag the user is holding still. **Fix:** a banner in multi-window, no write, erase, lock or protect scans, and re-enabling reader mode on top-resumed. | `MainActivity.kt:140-161, 303-308` | R | AN |
| C28 | Gradle's dependency verification can be switched off outside the guarded `<configuration>` block, through `gradle.properties` or a command-line flag in a recipe. **Fix:** `check-deps.py --config` also checks `gradle.properties`; `--dependency-verification=strict` in `GRADLE`; `git diff --exit-code -- gradle/` after the CI build. | `check-deps.py:93-119`; `Makefile:27, 38-40` | V; R (Gradle) | SC |
| C29 | `build.yml` installs and runs three Python wheels in the release workspace before `make build`. **Fix:** move that step after the upload, or into its own job. | `build.yml:32-45` | V | SC |
| C30 | `make build` stamps HEAD into the APK even when the tree is dirty. The APK in the working tree records `a00d64a` but holds `8ad286a`'s strings: the coordinator built before committing. **Fix:** `build` refuses, or warns loudly, when `git status --porcelain` isn't empty. | `Makefile:45-48` | V | SC |
| C31 | The release clone carries `.claude/settings.json` (`Bash(*)`) and a folder-open task that starts `claude`, next to the signing keys. **Fix:** one line in RELEASING ("never open the release clone in an editor with extensions or run an agent there"), or move the permissive setting to the untracked `settings.local.json`. | `.claude/settings.json`; `.vscode/tasks.json`; `README.md:75-77` | V; R (VS Code task trust) | SC |
| C32 | A first-time user or an heir can only check the app's certificate with `apksigner` (SDK and JDK), against a digest on the same GitHub account. The heir sheet has no field for it. **Fix:** a standard-library `seedtag.py apk-cert`; a pre-printed certificate digest on the heir sheet; "keep the APK and its SHA-256 next to `seedtag.py`"; "never install SeedTag from a store or a link". | `README.md:180, 359-362, 961-963`; `HEIR-SHEET.md:17, 58` | V | SC, RT |
| C33 | `seedtag.py encrypt` has no known-answer test (B21 is app-only). A backend whose Argon2 parameters *mean* something different makes backups no phone can open. **Fix:** derive one vector row before sealing; refuse on mismatch, and warn in decrypt. | `seedtag.py:1361-1364` | V (gap); R | CR |
| C34 | Copies of one seed under different passwords share the same salt. Anyone holding them sees, without any password, that they hold the same seed, and one Argon2 guess tests them all. With a BIP39-passphrase wallet the salt also lets someone who saw 21 of 24 words find the rest offline. **Fix:** document it now; for v2, derive the salt from seed and password. | `SeedBox.kt:70-77`; `FORMAT.md:59` | R | CR |
| C35 | FORMAT.md gives a 2050 implementer no intermediate values (NFKD bytes, Argon2 outputs, HMAC outputs), no BIP39 rule or wordlist SHA-256, no standard references and no Unicode version. **Fix:** a worked example in hex, plus an intermediate-vectors file checked by both suites. | `FORMAT.md:38-42, 138-151` | V | CR |
| C36 | `seedtag.seal(…, salt=X)` without a nonce reuses a GCM nonce across seeds (shown by a probe). Kotlin takes both or neither. **Fix:** the same rule in Python, with a test. | `seedtag.py:454-465` | V (probe) | CR |
| C37 | On the newest Python, CI skips the standard-library recovery path when the wheels don't install, which is exactly when it matters. One test spends about 8 minutes on built-in Argon2 before it skips. **Fix:** run the standard-library subset there; skip that test early. | `test.yml:51-59`; `test_seedtag.py:297-305` | V | CR |
| C38 | `seedtag.py` gives the heir no help with a mistyped password word (the app names non-list words by position), says "corrupted blob", and suggests checking the text right after printing a check code that rules a text typo out. | `seedtag.py` verify and decrypt failure paths; `Components.kt:187-205` | V (run) | HF |
| C39 | Paranoid's memory-dump step means installing NFC Tools on the spare phone, which is meant to hold nothing else and never go online. **Fix:** "with NFC Tools on any other phone". | `BackUpScreen.kt:843-848` | V | HF |
| C40 | Writing a new backup over one of a *different* seed isn't flagged, though the old backup was just decrypted. **Fix:** keep its seed ID and say so in the overwrite question. | `SeedTagViewModel.kt:612-634`; `Dialogs.kt:293-307` | V | HF |
| C41 | The app recommends the untested NTAG216 ("an NTAG215 or NTAG216, for example"). | `BackUpScreen.kt:192, 203`; `TagIo.kt:480` | V | HF |
| C42 | *Make tag read-only* doesn't say that destroying the tag is then the only way to retire it. Its red button shows at Basic and Careful, whose advice is to keep the protection. | `ReadScreen.kt:159-188`; `Dialogs.kt:612-636` | V | HF |

### Info

- **The tag password over the air (CR).** It is 32 bits of a PRF under the Argon2 key. Testing a guess against it
  still costs a full Argon2id, and the tag's text already offers a stronger check. It gives no shortcut. What it
  does give is write control, shared by every copy. FORMAT.md's "reveals nothing about that key" is better put as
  "nothing the tag's text doesn't already reveal".
- **B5 option C reviewed (CR).**
  - GCM nonce reuse is impossible on the writing path.
  - The salt and key Argon2 inputs can't collide.
  - The key-dependent-message shape is harmless.
  - A v2 should add HKDF subkeys, key commitment and CR's salt from seed and password. The v2 list lacks key
    commitment (I2).
- **Open reading (RT-8).** One skim yields an offline verifier for a weak password. Read protection from page 10h
  keeps the format but costs a second scan, the PWD on every check, and the heir's "any reader app" path. Decide
  explicitly.
- **`seedtag.py` (RT, CR):**
  - `check` prints a dump's header fields raw, so escape sequences reach the terminal;
  - `verify` and `decrypt` ask for the password before refusing a newer format;
  - on Windows `getpass`, or a non-UTF-8 terminal, the error message can name one character of the password;
  - three comments cite the wrong FORMAT.md section.
- **Android (AN):**
  - the data-extraction rules don't exclude the `device_*` domains (moot while nothing is stored);
  - debug builds look identical to release ones, so add a "Debug build" banner;
  - the Settings and browser links are implicit intents;
  - content capture on Android 10 rests on FLAG_SECURE;
  - `refreshRadios()` reads `adb_wifi_enabled` without `runCatching`.
- **NF small items:**
  - `freePages(...)?.last` on an empty range (unreachable today);
  - the PWD command copies aren't zeroed;
  - the identity cache is keyed by UID only;
  - `finish` asks GET_VERSION and then reconnects in the same tap.
- **Housekeeping (AR, SC):**
  - TODO drift: B20's raw check, H3's "MifareUltralight", "Careful by default";
  - six orphaned KDoc blocks;
  - merged branches are kept;
  - `check-workflows.py` doesn't scan local actions or `${{ github.event.* }}` in `run:`;
  - README says the workflow check allows only three triggers, but it also allows `schedule`;
  - `check-deps.py` still cross-checks against the Plugin Portal;
  - this container predates B33/B35 (`BUILD_TOOLS` unset), which doesn't affect CI.
- **Governance (AR).**
  - The bus factor is one person.
  - There is no CONTRIBUTING.md (inbound licence = the file's own SPDX licence) or SECURITY.md.
  - `HEIR-SHEET.md` would be better as 0BSD or CC0, like FORMAT.md, since families and lawyers will copy it.
- **B7 wording.** A retyped generated passphrase is still called "Weak … Use a passphrase". Say instead: "if
  SeedTag generated this passphrase, it's as strong as before".

## Done well (all seats)

1. **A format that outlives the app.** It was implemented to the byte from FORMAT.md alone. It's 0BSD, with an
   envelope for later versions. Correct built-in Argon2id and AES-GCM give a standard-library recovery path.
   Two suites read eight shared vector files, plus a live differential test.
2. **Every destructive action is bound to what was scanned** (UID and exact message for Overwrite and Erase). The
   tag secret only ever comes from a key that opened the blob. Bad blobs are refused before Argon2. Protect's last
   scan tests the protection *without* the password, in a fresh session, and switches off a chip that doesn't
   enforce it.
3. **Chip work that matches the datasheets.**
   - Nothing is written past the CC data area.
   - The store → auth → switch → confirm order is right.
   - `NtagLock` sets bits only in the datasheet's order and finishes a cut-short lock.
   - Chips are identified by layout, not GET_VERSION.
   - `seedtag.py check` is an independent page-by-page audit.
4. **Window and secret hygiene, enforced.**
   - FLAG_SECURE comes first, all 23 dialogs are guarded in composition, and the task is singleTask with an empty
     affinity.
   - `check-apk.sh` is an allowlist on every axis.
   - No secret ever becomes a String, and the zeroing survives R8.
   - The NFC-thread handoff is claimed once and stale results are filtered in a pure, tested reducer, which AR's
     exhaustive probe confirmed.
5. **A release process built against its own maintainer's environment.** The key never enters the container,
   everything downloaded is pinned, and the build is reproducible. `release-tag.sh` is adversarial (it runs only its
   own signed copy, anchors the review at your key, and marks hidden characters).
6. **Honest, layered text.** The plain layer is checked by a tool. The 25th-word warning appears at both ends.
   The passphrase is typed back from paper. Erase is honest about copies. The heir sheet holds no secrets.

## Device tests to add to the manual test plan

| # | From | Steps | Expected / record |
|---|---|---|---|
| D1 ⚠ | C2 | Spare NXP NTAG213 (and a lookalike): Back up, then lift the phone the instant *Switching the protection on* shows. Repeat 20–50×, dumping CFG0 after each failure | Every CFG0 value seen; what Finish and *Check a tag* then say |
| D2 ⚠ | C17 | NXP 213/215, Feiju, Fudan, protected by hand with AUTH0 = 02h: an unauthenticated write to page 2; then reading, Erase and Make read-only | The page-2 write is refused; everything else still works |
| D3 ⚠ | C17, C18 | A SeedTag-protected tag (AUTH0 03h): write `xx xx FF FF` to page 2 without the password; then Erase and Back up over it | Accepted today; record SeedTag's messages and the protection state after |
| D4 ⚠ | C3 | *Write a copy* with original T and a **blank** U; on the second scan hold T. Then check U | Today: "read back … protected" while U is unprotected. After the fix: refused |
| D5 ⚠ | C3 | Check T, then Make tag read-only holding copy U | Which tag ends up read-only. After the fix: refused |
| D6 | C6 | Tags holding `[URI, SeedTag Text]`, `[SeedTag Text, AAR]`, and `[02…random, AAR]`: *Check a tag*, *Show the seed phrase*, Make read-only; then touch each tag with SeedTag closed | What SeedTag shows; what Android opens |
| D7 | C7 | A test app with an `NDEF_DISCOVERED text/plain` filter; touch the backup tag with SeedTag closed, then open | It opens only when SeedTag is closed |
| D8 | C2 | NFC Tools: PWD 11223344, AUTH0 = 29h, PROT 0 on an NTAG213; *Check a tag*; a plain write to page 4 | Today: green "Yes"; the page-4 write succeeds |
| D9 | C5 | Android 13+: airplane mode on, Wi-Fi back on; `settings get global wifi_on / bluetooth_on / airplane_mode_radios`; toggle airplane mode again | The stored values; after the fix, amber on the start page and in the tasks |
| D10 | C8 | A third-party accessibility service; **Hide** on the start page; open Words and *Show the seed phrase* | After the fix: a one-line banner on the secret screens |
| D11 | C25 | Android 12–13 and 14+, USB debugging on: show a test backup's words, then `adb shell uiautomator dump` | Whether the words are in the dump |
| D12 | C27 | Split screen, SeedTag and NFC Tools: start *Check a tag*, focus the other app, hold a tag; then the other order | Which app gets the tag |
| D13 | C23 | Back up on a genuine NTAG; press **Home** the instant *Storing your password* or *Switching the protection on* shows (10×); then `seedtag.py tag-key` and PWD_AUTH in NFC Tools | PWD_AUTH always returns the derived PACK |
| D14 | C10, C11 | Fresh install at the default level: find the seed ID and the tag check code using only the heir sheet | After the fix: the seed ID is visible |
| D15 | C12 | Generated passphrase with a one-letter error in the second written copy | After the fix: the next-step check catches it |
| D16 | C19 | NTAG215 with raw bytes in pages 80h–81h; Back up; dump; `seedtag.py check` | Today: NOT CLEAN with a promise SeedTag can't keep |
| D17 | C20 | `3C 00` (READ_SIG) on an NXP tag, Feiju and Fudan | 32 bytes on NXP; whether the lookalikes answer |
| T1 (host) | C4 | Ubuntu/Debian: `sign-release.sh --no-expect --no-remote-check <throwaway.jks>` in a scratch clone at a scratch tag | Reaches `apksigner sign` |
| T2 (GitHub) | C1 | Push a throwaway branch named like a tag whose workflow runs on it; record the run header and `gh api …/runs/<id>` fields; delete it | Settles C1's reasoned parts |
| T3 (tools) | C9 | `verify` on a 0.4.2 tag without and with `--old-tag`, and on a current tag | Exit 3, 0 and 0 |

## Suggested order of work

1. **Before any release (blockers):**
   - C4 (minutes).
   - C1's docs part now (full 40-character SHA, the ref is a tag), then `sign-release.sh --run`.
   - C2 and C3 (protection state and tag binding), with D1, D4 and D5.
   - C16: a release-blocker list, then rows 7.132–7.144 and 7.63 on genuine NXP chips.
2. **One text commit** (no new behaviour, mostly no decisions):
   - C7's "never opens by itself";
   - C10 (seed ID at every level, check code on a wrong password);
   - C14, C17's claim, C21, C24, C25, C26;
   - C39, C41, C42 and the B7 wording;
   - C5's text and docs corrections.
3. **Tag content and the tool:** C6 (classify records, show differences on every outcome, byte-exact
   lock/protect), C9, C36, C33, C38, RT-9.
4. **Structure:** C15 (`Type2Transport` plus a simulator with tear injection, on its own branch), C22, C23, C28–C30.
5. **After the owner's answers:**
   - C5's live Wi-Fi/Bluetooth check;
   - C8's strictness;
   - C11–C13;
   - C17 (AUTH0 02h after D2);
   - C27;
   - C32, C34 (v2), C35, C37;
   - RT-8.

## Questions for the owner

1. **Release path (C1, C4, C31):**
   - What OS is the signing host, and what is its `/bin/sh`?
   - What can the container's GitHub credential do (`repo`, `workflow`, admin)?
   - Is `gh` on the host acceptable for `sign-release.sh --run`, or would you rather use an attestation?
   - Do you ever open the release clone in VS Code or run an agent there?
2. **The next release (C16):** all 186 commits at once, or the start page and wording first and protection by
   default after its rows pass on genuine chips?
3. **Protection (C2, C17):**
   - Should a half-on protection be repaired silently in Finish when the PACK proves it's ours?
   - Move to AUTH0 = 02h for new protections once D2 passes?
4. **Offline signal (C5):** may the app read `WIFI_ON` and `BLUETOOTH_ON` (no permission, the same mechanism as
   airplane mode)? Was dropping the in-task offline warning with the start page intended?
5. **Accessibility banner (C8):** "turn off every app listed", or keep "if you don't recognize it" and only
   re-show the banner on secret screens?
6. **Split screen (C27):** treat it like *paused* (a banner and no write, erase, lock or protect scans), or only
   a banner?
7. **`verify` (C9):** a non-zero exit for random salt and nonce, with `--old-tag` for 0.4.2 tags, or only a clearer
   stdout verdict?
8. **Who is Basic for (C11)?** If it's for non-technical relatives, inheritance moves down to Basic.
9. **Stores (C6, C7, C32):** will SeedTag ever be on Play or F-Droid, or at least claim `rs.zivke.seedtag` there?
   If not, the app and the heir sheet should say that no store listing is genuine.
10. **Format (C34, RT-8):**
    - Should copies under different passwords be unlinkable (a v2 item)?
    - Is open reading a settled choice?
11. **Governance (C15, AR-8):**
    - Is a `Type2Transport` refactor of `TagIo.kt`, on its own branch, acceptable before more tag-I/O features?
    - Do you expect outside contributions to `seedtag.py` or FORMAT.md? If so, CONTRIBUTING.md comes first.
