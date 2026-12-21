# SeedTag expert board review (fourth)

- **Date:** 2026-12-21
- **Reviewed:** `develop` at `44ee1cd`, 16 commits after the third board's `d112588`
  (`reports/2026-12-09-expert-board-review.md`, E1–E25).
- **Board:** the same seven seats, each a separate Claude agent briefed as an expert with 30+ years in its field:
  **CR** cryptography and format longevity, **AN** Android platform security, **NF** NFC hardware and firmware,
  **SC** supply chain and release, **HF** human factors and inheritance, **AR** architecture, testing and governance,
  **RT** red team. The coordinator (Claude Opus 5.6) merged duplicates, wrote this report, and opened the cited code
  for every finding rated Medium or higher.
- **Focus:** no commit since the third board names an E finding, so the seats judged whether its proposed **fixes** are
  right, complete and the smallest, and reviewed what's new: the cut-short chip check (`44ee1cd`), typing one word again
  (`947950f`), words taken without a tap (`23ce696`), the new look (`0a8e3cd`), short warnings (`e3af304`), dashes for
  colons (`1a54529`), and the owner's device results of 2026-12-19 and 2026-12-21.
- **What was run:** `make test`, `make check` and `make test-cross` pass at this HEAD. CR rebuilt the format from
  FORMAT.md alone and reproduced every vector file. AR searched every short sequence of word-entry events (35,855
  transitions) and AN walked 12 million random steps: no lost, swapped or misplaced word. AR prototyped the last tap's
  state machine on a copy of core, with tests. NF modelled the last tap for four kinds of chip. The coordinator built
  its own `apk-cert` layouts, reran the word-pair count, recomputed the contrast ratios and read AOSP's
  `ApkSigningBlockUtils` and `ApkSignatureVerifier`.
- **Nothing was tested on a device.** Claims about chips, phones, Android at runtime or GitHub are marked R (reasoned).
- **Not accessed:** `other/`, any keystore, `.env`, the owner's tag dumps, SeedTag's git remote and GitHub pages.
- **One seat went past its network limits.** The brief allowed public documentation only; SC also downloaded Bouncy
  Castle's source jars from Maven Central and queried two public `actions/*` repositories on GitHub. It reported this
  itself, and says no project content was sent and SeedTag's own repository wasn't contacted.

## Verdict

Nothing Critical. Every seat would trust a real seed to a **tag** written by SeedTag now, on the earlier boards'
conditions: a generated passphrase, an original NXP chip, an offline phone with debugging off and no third-party
accessibility service, and another copy of the seed. The format, the read-back and the new word entry are sound.

SeedTag isn't ready for a release from this HEAD. In the way, in this order:

1. **`seedtag.py apk-cert` says *OK* for impostor APKs, and the fix the third board proposed doesn't close it** (F1,
   High). It's in no release and not on `main`, so the right fix costs nothing now.
2. **The protection's last tap** (F3) is as the third board left it. The redesign is now written out in full (Appendix A).
3. **What an heir holds** (F9–F12): the sheet runs `seedtag.py` before checking it, doesn't say where to get the wallet,
   and stops a literal reader in several places.

The release path (F2, C1) is still High and still open; its text part is ready to paste.

## Where the seats disagree

- **Per-tag write password (E11), the owner's decision.** *For*, before protection ships: CR (hardening, almost no
  recovery cost), NF (NXP's datasheet advises it), HF and AR (now or not at all). *Against*: RT, which changed its
  mind: an emulated tag that shows a copy's UID and text is sent that copy's password anyway, so it stops only a passive
  sniffer who later reaches another copy; it adds a UID argument to `tag-key`. All agree that it never protects the
  seed, only against silent changes. CR's report has the derivation and check values; Appendix D repeats them.
- **How to probe the protection (F3).** NF: write a page's own bytes back and judge by the reply, so nothing is ever left
  behind. AR: keep the STAG pattern, with a clean-up. The coordinator recommends NF's: it removes E5 instead of repairing
  it, with STAG only as the fallback on phones that hide replies.
- **The accessibility banner's name (F8).** RT: Medium on Android 8–13. AN: Low. Kept at Medium: on those versions the
  banner is the only defence against the attack that reads the seed directly, and `e3af304` weakened it.
- ***Not possible on this tag* for a wobbling tag (F17).** NF: Medium. RT and AR: Low. Kept at Low: nothing is changed on
  the tag, and a second check corrects it.
- **`apk-cert` not checking the signature (F27).** CR: Medium. Lowered to Low: Android refuses such a file, so no seed is
  exposed. It's still the strongest form of F1's fix.
- **An overstated container size (F16).** NF and RT see little attack value. Kept at Medium: it breaks a hard rule in
  CLAUDE.md ("never write past the data area").

## The third board's items

| ID | Status now | Note |
|---|---|---|
| E1 | **Open; proposed fix incomplete** | F1 |
| E2 (C1) | **Open** (owner: `gh` waits); proposed text incomplete | F2, F13 |
| E3, E4, E5, E10, E15 | **Open** | One change, F3. The third board's plan needs four corrections (Appendix A) |
| E6 | **Open, not settled** by 7.140, 7.141 or 7.180 | F5 |
| E7 | **Open, partly out of date** | 7.132–7.141, 7.143 and 7.144 did run after AUTH0 02h; F14 |
| E8 | **Open**; proposed fix right and complete | F15 |
| E9 | **Open; proposed fix can't work** | The layout is recognised by the very byte that's wrong; F16 |
| E11 | Owner's decision | Above |
| E12 | **Open**; fix right | F25 |
| E13 | **Open, lowered to Info** | A tear must set bits in two bytes that weren't changing. Don't run `mirrorOff` in reads: they promise to write nothing |
| E14 | **Open** | F26 |
| E16, E18 | **Open**; E16's fix needs changing | One change, F23 |
| E17 | **Open; proposed fix wrong** | F22 |
| E19 | **Open** | F10 |
| E20 | **Open**; fix right, small gain | F29 |
| E21, E22 | **Open** | F37 |
| E23 | **Open** | F31 |
| E24 | **Open**; the fix has a trap | F24 |
| E25 | **Open** | F30 |
| Info AR-6 | Real race, negligible in practice | Swap two calls in `onTagDiscovered`: `scanDone(p)` first, then `apply(flow.handle(p, result))` |
| Info AR-7, AR-9, SC-5, SC-6, NF-8, plural *it*, C39, Paranoid's reason | Open | See Info |
| Second board: C6 | Fixed, also for an unchecked tag | One gap, F28 |
| Second board: C8 | **Partly regressed** by `e3af304` | F8 |
| Second board: RT-6 | Open | With F10 |
| Second board: RT-9 | Fixed, with a leftover | A dump line's *key* can still put control characters on the terminal (F30) |

## Findings

**Basis:** V = the coordinator opened the cited lines or ran it (or, for Lows, a seat did); R = reasoned from chip,
platform or GitHub behaviour.

### High

| ID | Finding | Evidence | Basis | Seats |
|---|---|---|---|---|
| F1 | **`apk-cert` says *OK* for APKs whose v2/v3 signature Android never uses, also with E1's fix.** Beyond E1's layouts:<br>• **Hidden block.** Android finds no v2/v3 block, and falls back to the old v1 signature, when the ZIP directory doesn't end exactly at the end record, or when a ZIP64 locator (`PK 06 07`) stands before it. v1 is accepted on every Android version if the APK targets API 29 or lower, which the attacker chooses. They sign with v1, paste in the public blocks of a genuine release and add 4 bytes.<br>• **Newer scheme.** Android 17 reads a v3.2 block (`70e1c89f`) first; `apk-cert` ignores schemes it doesn't know, so an attacker's v3.2 next to the genuine v2 and v3 gives *OK*. A `seedtag.py` printed today would have that hole for every later scheme.<br>An heir who follows the sheet types the password into the impostor.<br>**Fix:** accept only the layout SeedTag's releases have: Appendix B, rules 1–8, with one test per layout. Better, add rule 9 (check the signature, F27). `sign-release.sh` then runs `apk-cert` on what it just signed, so a tool change shows at release, not at an heir's. | `seedtag.py:1390-1426`; `HEIR-SHEET.md:61-63`; coordinator's layouts: gap, ZIP64 (two ways), v3.2 all *OK* at HEAD and with E1's fix; AOSP `ApkSigningBlockUtils` (`getEocd`, `getCentralDirOffset`), `getMinimumSignatureSchemeVersionForTargetSdk` | V (tool, AOSP source); R (a phone installs it) | CR, RT, SC |
| F2 | **E2/C1, unchanged: a 7-character commit comparison is the only link between the tag and the APK.** The third board's sentence needs three additions: compare all 40 characters **with a pasted command** (matching the first 7 and last 4 by eye is within reach); insist on **push** (a pull-request run can show the release commit but build a merge with an attacker's base); for a re-run, read **attempt #1**, whose header still names the event.<br>**Fix now:** the text in Appendix C, in `RELEASING.md` section 4 and `release-tag.sh`'s last message. **Later, without `gh`:** `sign-release.sh --run-commit <address>`, which refuses if it isn't HEAD. | `RELEASING.md:171-183`; `release-tag.sh:587-592`; `README.md:96-101` | V (scripts); R (GitHub) | SC |

### Medium

| ID | Finding | Evidence | Basis | Seats |
|---|---|---|---|---|
| F3 | **The last tap (E3, E4, E5, E10, E15), still one change.** Unchanged in the code: the routine extra tap is a red failure; a short lift gives a false *This chip can't be protected*; a tear during the probe leaves a tag no tap finishes. NF's model of today's code over 267 tear and lift cases per chip: for a genuine NTAG213/215, 53 paths end in the false verdict and 110 never finish; for a chip that rejects AUTH0 02h, none finish. With the protocol in Appendix A, all end right. (The counts show which paths exist, not how often they happen.)<br>Also missed so far: the prompt says to keep the tag still "until this window closes", but it doesn't close between taps, so a careful user keeps holding the tag, which is what E4 punishes.<br>**Fix:** Appendix A (protocol), Appendix D (texts). First run DT-11: Android can probably restart the chip without a lift, which would make Back up two taps again. | `TagIo.kt:1058, 1145-1260`; `TagFlow.kt:413-417`; `Dialogs.kt:107-109, 233-236`; `ReadScreen.kt:251` | V (code, model); R (chips) | NF, AR, HF |
| F4 | **A copy's last tap can end without a word.** **Write a copy to another tag**, first tap done, then **Cancel**, Home, or the idle warning: no notice. The screen underneath still says *Backup done*, protected, about the first tag. The owner stores a copy that anyone can erase, whose old data wasn't cleared, believing it's like the first. The original has *not checked yet* and **Check the tag**; a copy has neither.<br>**Fix:** when a `CopyCheck` scan ends by cancel or wipe, emit the existing `CopyWritten` notice with what's known. Tests for cancel, wipe and idle. | `TagFlow.kt:342` (`cancel` drops it), `wiped`; `copyRest` is read nowhere in the app; `SeedTagViewModel.kt:1041, 1435` | V | AR |
| F5 | **E6 is still open: erasing or overwriting a protected tag may fail on the first tap with *nothing on it changed*, when the protection is already off.** The passes of 7.140 and 7.141 don't settle it: the message reads like an ordinary wobble, the next tap works, and taps weren't recorded.<br>**Fix, if DT-12 confirms it:** once `removeProtection` went through, an `Unchanged` write returns "The protection is off now. Take the tag well away, then hold it again to finish", and doesn't count as a refusal. | `TagIo.kt:354-370, 455-467` | V (code); R (chip) | NF |
| F6 | **One lost command makes a genuine NXP chip *This isn't an original chip*.** GET_VERSION is asked last; if the tag shifts then, the chip counts as a lookalike. If the chip answers with a NAK (it does for a command that arrived damaged), that's **remembered until SeedTag closes**, so scanning again doesn't help. The owner is told protecting it may ruin it, and may leave a good tag unprotected.<br>**Fix:** a UID that doesn't start with `04` is a lookalike without asking. For `04`, ask again in a new session; conclude and remember *lookalike* only after two refusals; otherwise "hold it still and scan again". | `TagIo.kt:716-730` (`identities[uid] = combined`), `:636`; `TagFlow.kt`, `Checked` | V (code); R (how often) | NF |
| F7 | **The overlay warning's advice sits behind a link SeedTag ignores** (new in `e3af304`; Android 8–11). The visible line only says taps are ignored. "If you don't know which app it is, don't enter your seed" is behind **Learn more**, and a tap through the overlay is dropped, that one included.<br>**Fix:** visible line: "Close that app before you go on. If you don't know which one it is, don't enter your seed." The rest goes in the fold. | `Ui.kt:374-382`; `MainActivity.kt:182-199` | V (code) | HF, RT |
| F8 | **The accessibility warning now starts with a name the malware chooses, and hides the line that warned about names** (new in `e3af304`; matters most on Android 8–13). A service named *TalkBack* reads as part of the phone. The name isn't limited: line breaks and its own sentences push SeedTag's text and links off the screen, which doesn't scroll, and right-to-left marks reorder it.<br>**Fix:** a tested core function for any label from another app (no control or format characters, one line, 30–40 characters, package name if empty), shown in quotes; at most two names, then "and N more"; and "An app **calling itself** “X” can read this screen. Turn it off in **Settings › Accessibility** before you type or show anything secret." | `Ui.kt:478-502`; `MainActivity.kt:225-227` | V (code); R (rendering) | RT, AN |
| F9 | **The heir sheet runs `seedtag.py apk-cert` before anyone checked `seedtag.py`, and no release says what its hash should be.** The APK, its hash and `seedtag.py` are on the same USB stick; whoever swaps one swaps all three. The hash check is only in the computer path.<br>**Fix:** releases attach `seedtag.py` from the release clone and list its SHA-256. The sheet gets rows for the version and the SHA-256 of `seedtag.apk`; the phone path starts by comparing both files with the sheet, using the computer's own hash tool. With the APK's hash on paper, the stick is safe even with an old `seedtag.py` that has F1. | `HEIR-SHEET.md:28-41, 61-63` against `:70-72`; `RELEASING.md:204-233` | V | SC, RT |
| F10 | **Followed literally, the heir sheet stops an heir in several places.** The built-in decryption runs silently for 2 minutes or more (HF measured 2 min 9 s) and the sheet doesn't say to wait; the password doesn't show while it's typed; without a `tag.txt` in the folder, the tool says "the text contains '.'", as if the tag were bad (coordinator ran it); the phone path has no **Scan tag** step, no airplane mode and no closing SeedTag. E19 stands: nothing explains *NOT VERIFIED* for a 0.4.2 tag, and the sheet still names **Erase a tag** for the check code.<br>**Fix:** the lines in Appendix D; in the tool, "There's no file named tag.txt in this folder" and files with a byte-order mark read correctly; the check code in the wrong-password dialog. | `HEIR-SHEET.md:38, 61-79`; `seedtag.py:1331-1341` | V | HF |
| F11 | **The cheapest theft from an heir is a fake wallet app, and the sheet doesn't warn about it.** It says to type the words into the named wallet, "a fresh install", without saying where to get it.<br>**Fix:** section 4: "Get the wallet only from this address: ____". Section 5: "Never install it from a search result, an advert or a link someone sends. If it's a hardware wallet, type the words only on the device itself." | `HEIR-SHEET.md:43-52, 80-81` | V (text); R (attack) | RT |
| F12 | **Android may refuse to install SeedTag.** Google's developer verification has begun in some countries and is announced worldwide for 2027; apps from unregistered developers then need an "advanced flow", which HF read as developer mode, a restart and a day's wait. Nothing in the repository says whether SeedTag is registered. An heir sees a refusal that reads as "this app is dangerous".<br>**Fix now:** one line on the sheet (Appendix D). **Owner's decision:** register the package and key, or not. | developer.android.com/developer-verification (read by HF and the coordinator); no mention in the repository | V (page); R (effect) | HF |
| F13 | **A self-hosted runner labelled `ubuntu-24.04` could build the genuine tag with every F2 check passing.** GitHub's docs say a job goes to an idle runner that matches its labels. Someone with the owner's GitHub credentials (the container has some) could add one, build a changed APK, and remove it.<br>**Fix:** look at Settings › Actions › Runners at every release, before the push and after the run, not "once". That narrows it; only a build of the tag on another machine, passed to `--expect`, closes it. DT-19 may give a better check. | `RELEASING.md:69-70`; `build.yml:22` | V (files, docs); R (routing, credentials) | SC |
| F14 | **The release gate doesn't cover this code (E7).** Results don't record the build, chip or number of taps; `44ee1cd` changed `TagIo.kt` after the last ones. Six passed rows expect two taps where 7.181 found three, and 7.122, 7.139, 7.140, 7.145 and 7.154 describe text or behaviour the app didn't have when they passed. 7.181, 7.182 and 7.189 aren't blockers.<br>**Fix (owner edits the plan):** each result records date, commit, build type, phone, chip, taps and what differed. Blockers count only on a release-test build of the code being released; add 7.181, 7.182 and 7.189, and 7.183 and 7.187 (word entry decides which seed is written). **Don't rerun 7.132–7.144 now:** once, after F3. | `RELEASING.md:94-107`; test plan rows; `git log` times | V | SC, AR |
| F15 | **E8, unchanged:** Erase's *Check the password first* and Back up's *Type its password* get neither the offline nor the accessibility banner. The proposed line is right and complete; these are the only two password keyboards outside it.<br>**Fix:** in `secretsOnScreen`, on `page == null`, add `\|\| (Backup && step == Tag && typingOldPassword) \|\| (Erase && typingErasePassword)`, and correct the comment above it. | `Ui.kt:194-197` | V | AN, HF, RT |
| F16 | **E9, unchanged, and its proposed fix never triggers.** "Cap when the layout is known" can't work: `forCcSize` recognises the chip *by* the size byte. And Erase has the same fault earlier: `fillerFor(it.maxSize)` uses the size Android takes from that byte, so Android's own write can put zeros on CFG0.<br>**Fix:** compare the claimed size with the chip's real one: `size * 8 <= DATA_BYTES[wrapPage(read)]`, else `Rest.NotPossible`, also when the page count is unknown; cap Erase's filler the same way. Add 46, 136 and 232 pages (the lookalikes with an extra page) to `DATA_BYTES`, and 2Bh, 85h, E5h to `PROBES`. | `TagIo.kt:564-594, 358, 1479`; `Ntag.kt:40, 200`; `TagModel.kt:408` | V (code, arithmetic); R (chips) | NF, RT |

### Low

| ID | Finding | Fix | Basis | Seats |
|---|---|---|---|---|
| F17 | **`44ee1cd` covers a tag that leaves, not one that wobbles.** Two dropped commands, then an answered READ of page 0, still give *Not possible on this tag* for a genuine NTAG. In NF's model (10% loss per command) that's 15% of checks, against 41% before. | Drop `answers` and `Refused`. Count refusals only: *not possible* needs a refusal (an `IOException` that isn't `TagLostException`) in **both** tries, and never for a UID already identified; otherwise `checked = false`. The decision as a pure function in core, with its table tested. | V code; R rate | NF, RT, AR |
| F18 | Back up's and Erase's **first scan** still treat "not checked" as "not protected" (`chipInfo` gives null): the whole seed is typed before the write is refused, or Erase offers **Erase without checking** on a protected tag. | Use F17's check in all three scans; if still unchecked, say "hold it again, keep it still" and stay armed. | V | AR, NF |
| F19 | **The 49 words that begin a longer one now surprise people who type in full.** `car` then `daughter` takes `card`; of 100,352 such pairs, 9,356 (9.3%) take another first word silently, with the words hidden. The count and *Check your words* catch it. | When the letters are already a word: "That's already a word. If it's yours, tap it; if not, go on typing" (no word named). No key buzz for an ignored letter. | V (rerun by the coordinator) | HF, AR, CR |
| F20 | While a word is typed again, the first **⌫** on no letters keeps it and the next deletes the **last** word of the phrase. | While retyping with no letters, **⌫** does nothing; a **Keep it** link ends it. | V | HF, AR |
| F21 | With 24 words, *Typing word N again* and the empty cell can be off screen, the green *Valid* line stays while **Next** is off, and TalkBack says nothing. | Put the line in the step's header as a polite live region (number only), bring the cell into view, hide *Valid* meanwhile. | V code; R sizes | HF, AN |
| F22 | **E17's proposed fix is wrong.** "Dismiss = leave it unprotected" would turn Back, or a tap outside the dialog, into *As you chose*. Today's stale `finishing` is real too: a later answer goes to the old tag. | A third outcome, `leaveUnanswered()`: clears `finishing`, decides nothing; Done still offers **Check the tag**, a copy gets its notice (F4). Also clear it in `scanToCheck`. Three `TagFlowTest` cases. | V (AN's and AR's harnesses) | AN, AR |
| F23 | **E16 + E18, one change.** The split-screen refusal is hidden under *Ready to scan* and turns up later over *Backup done*. Don't take the scan and put it back: that could re-arm a write just canceled. | Refuse as the prompt's own error (a `TagFlow` function), before taking the scan; show the line in *Ready to scan* at once in split screen; use `!topResumed` like split screen from Android 10 on, with the flag true until the callback says otherwise. | V code; R platform | AN, HF |
| F24 | **E24's observer has a trap:** a plain one makes `onWindowFocusChanged` miss that NFC was switched on, so SeedTag never takes the reader back. | Move "NFC became ready → `enableReader()`" into `refreshRadios()`, then observe the three radio settings and the two adb ones while resumed. **Hide** hides the state that was drawn. | V code; R | AN |
| F25 | E12: a copy's *Clear old data* still carries no UID. Also, **erasing a copy** clears Done and **Check a tag** for the *original*, matched by text alone. | Carry the copy's UID through `CopyWritten`; match the written tag by text and UID. | V (harness) | AR, NF |
| F26 | E14: **Make tag read-only** freezes whatever lies after the backup, and a record stored with other bytes. | In the authenticated session, before the first lock write: zero and read back the pages to `dynLockPage - 1`, refuse if anything is left; run the raw comparison (`rawHolds`). | V | NF, RT |
| F27 | `apk-cert` says "*OK: signed with SeedTag's release certificate*" without checking a signature: a file with one byte changed gets *OK*. Android refuses it, and the heir may go looking for another copy. | Appendix B, rule 9 (RSA-2048 with SHA-256, standard library only, about 45 lines), or say plainly that the signature isn't checked here. | V (run) | CR |
| F28 | *Exactly as SeedTag writes it* is green (technical details) also when the raw comparison couldn't run. | Carry the null through: "Reads as SeedTag writes it; its memory couldn't be compared", no green. | V | RT |
| F29 | `verify --old-tag` says *OK* for salt and nonce it can't check. E20's fix is right but catches only a careless attacker. | Print *OPENS (old tag: salt and nonce can't be checked)*, exit 0; E20 on top if wanted. | V | CR |
| F30 | E25: `check` ignores pages past the total, and a repeated page overwrites the first, both still *Clean*. A dump line's key isn't cleaned for the terminal. | FAIL on both, in both parsers; clean the key like the value; "signature not checked". | V (RT's dumps) | RT, CR |
| F31 | E23: `check-deps.py` misses `:`, spaces, `\u`, continued lines and `-D…verification=off` in `org.gradle.jvmargs`. The Makefile's `strict` still wins. | Allow only plain `key=value` lines without a backslash; refuse any other line that mentions *verification*. | V (SC ran nine inputs) | SC |
| F32 | `release-tag.sh`'s focused review leaves out every `*.md`: `CLAUDE.md`, `.claude/skills`, `RELEASING.md` and `HEIR-SHEET.md` show only in the whole diff. A change there can steer the agent, the owner or an heir. | Exclude the harmless docs by name instead. It works one release late: until then, `git diff <last tag> <commit> -- CLAUDE.md .claude RELEASING.md HEIR-SHEET.md`. | V | SC |
| F33 | Orange text on the light theme's cards is under 4.5:1 (links 4.19–4.43, the line on the orange card 4.32), green values 4.45. In a dialog, orange **Cancel** and red **Overwrite** are hard to tell apart for red-green colour-blind users. | `primary = 0xFF9C4E00`, `success = 0xFF1A7342` (and `levels[3]`); dismiss buttons in `onSurface`. | V (recomputed) | HF |
| F34 | *Check it again, holding it still* has only **Check another tag**, which sounds wrong. | In that state: **Check this tag again**. | V | HF |
| F35 | `store` rewrites CFG1 even when nothing changes; a tear there could freeze the settings for good (very unlikely). | Write it only if it differs, as the repair branch does. | V code; R tear | NF |
| F36 | A tag someone locked for reading past the backup (PROT 1) reads *Not possible on this tag. The backup still works*, hiding that it was changed. | With F17's rule, on a size byte of an NTAG213/215/216: "Part of this tag can't be read – another app may have put a password on it". | V code; R chip | NF |
| F37 | **Docs behind the code (E21, E22 and more):** FORMAT.md says 77 bytes (it's 69) and doesn't name the *Case* variant; README: last tap "all on the same tap", Erase "takes five" steps (six), **leave it unprotected** "asks again" (it doesn't); SAFETY-LEVELS.md:53 and 76 "one more tap"; changelog: *STEP 2 OF 4* (five steps), unreleased protection faults under *Fixed*; TODO.md: nothing on C1, C18–C20, C31, C40 or E1–E25, and some boxes that don't match their rows; CLAUDE.md: `typedOut`, `TagInfo.checked`. | Fix with F3, since its texts change again then; a section in TODO.md that links this report. | V | AR, HF, CR |

### Info

- **A question for the owner:** `TODO.md:465` says a tag dump held the end of a plain-text seed phrase from an earlier
  NFC Tools write. If that was a test phrase, say so there. If it was ever a real seed, treat it as exposed and move the funds.
- **These reports are in a public repository.** F1 affects only `develop`; F2 describes the release path itself, so its
  text is best in place before the next release. RT found no UID, phone model or storage place in them.
- Typing errors: one unnoticed typo in one word gives a wrong but valid phrase with a chance of about 0.15% for 12 words
  and 0.01% for 24 (CR). *Check your words* must stay.
- Word entry: move it to a small core class with tests (AR has a 59-line sketch); guard the word functions by step, and
  ignore a pick with no letters typed (AN-7).
- The dash pass: twelve places read worse. First: `BackUpScreen.kt:104` ("while it can still go online – install all…"),
  `Dialogs.kt:664, 677, 632, 353` (HF-10 in Appendix D).
- Smaller texts: "turn **it** off" for two radios (`Ui.kt:412`, `HomeScreen.kt:120`); Paranoid's reason for read-only;
  C39's "in airplane mode, delete the export afterwards"; airplane banner lost "NFC keeps working"; the split-screen
  banner should say to make SeedTag fill the screen; *A new look, as Seedcoy's* means nothing to a user.
- **Seedcoy** is named as the source of the icons and palette and isn't in `THIRD-PARTY.md`. If it's the owner's own
  project, one line settles it; if path data was copied from someone else, its licence must be recorded.
- `test.yml`: add `ApkCert` to the no-package tests (SC-5) and `README.md` to the paths that start it (SC-6).
  `check-workflows.py` allows `pull_request`, which nothing uses: remove it.
- Bouncy Castle 1.87 is out; no change to Argon2 or BLAKE2b that matters to SeedTag (SC compared the sources). Take it
  as its own commit after F3 and before the device rows are repeated, or leave it for the release after.
- `HOW-TO-RUN-AN-EXPERT-BOARD.md`, the skill and `BOARD-SETUP.md` describe one procedure three times: cut the how-to to a
  pointer. `TagIo.kt:96-97` still drops `SeedTagException.detail` (AR-7).
- Nothing found in: the format and its derivations, the start page's windows and dialogs, `Banner`'s state, what a
  screen reader learns from hidden words, licensing headers.

## Recommended order

1. **F1** with F27 and its tests: self-contained, no device needed.
2. **The short warnings and banners, F7, F8, F15**: three small changes, F8 with a core test.
3. **DT-11 and DT-12** on the phone: they decide between two and three taps, and settle F5.
4. **F3** with F4, F22, F25 and F35 (Appendix A), then **F6, F17, F18, F36** (one chip check for all scans), then **F16, F26**.
5. **The heir sheet and the release texts, F9–F12, F2, F13, F32**: text only, apart from F10's two tool messages.
6. The owner's decisions: E11 (before protection ships), F12's registration, F2 later with `--run-commit`.
7. The remaining Lows, F37, Bouncy Castle; then **one** device pass on the final code, recorded as F14 says.

## Device tests

Numbered on from the third board's DT-1–DT-10. The first two settle reasoned findings.

| # | For | Steps | Expected |
|---|---|---|---|
| DT-11 | F3 | Debug build, NXP NTAG213 and the NTAG215 lookalike, unprotected: set AUTH0 02h, reconnect, write page 2's own bytes (expect ACK `0A`), call `NfcAdapter.ignore(tag, 0, null, null)`, **don't move the tag**, and send the same write when it's found again. 10× per chip. | Refused: the chip restarts without a lift, and Back up can be two taps. `0A`: a lift is needed. |
| DT-12 | F5 | Technical details on. A tag protected at 02h that has been away since: **Erase a tag** with the right password, held still. Count the taps, copy any red text. The same with Back up over a protected backup. | One tap: F5 is moot. *The tag didn't take the erase…*, then success: F5 confirmed. |
| DT-13 | F1 | On a computer and a spare phone without a real SeedTag: a throwaway app with `targetSdk` 29, signed v1 only with a test key; insert a release's signing block and 4 zero bytes before the end record, correct the directory offset. `apk-cert`, then `adb install` on Android 8 or 9 and 13 or later. Repeat with the ZIP64 locator; on Android 17 with v3.2. | Installs under the test key. `apk-cert`: *OK* today, FAIL after the fix. The released `seedtag.apk`: *OK* before and after. |
| DT-14 | F4 | Back up to tag A. **Write a copy to another tag**, hold tag B once, tap **Cancel** at the second prompt. Again with Home, and by waiting for *Still there?*. | Today: nothing is said about B. After: *Copy written*, not protected or not tested. |
| DT-15 | F6, F17, F18 | A genuine NTAG held at the edge of the NFC spot: 20 **Check a tag**, 20 first scans of Back up and Erase (the last with a protected tag). | After: never *This isn't an original chip*, never *Not possible on this tag*, never **Erase without checking**. |
| DT-16 | F3 | After the change, on each chip: Back up, lifting the tag (a) 1 cm, (b) a hand's width for two seconds, (c) pulling it away in the middle of the last tap, 20×; then dump it. | (a) A neutral prompt, never *can't be protected* on the first tries; (b) protected; (c) finished by one more tap; `seedtag.py check` clean, no `53 54 41 47`. |
| DT-17 | F7, F8 | Android 8–11: a screen dimmer over SeedTag, open Back up. Android 8–13: a test accessibility service named "Your phone is protected." plus 15 line breaks and "TalkBack"; open the word step. | After: the first line says to close the app and not to enter the seed; one short quoted name, the instruction and links visible. |
| DT-18 | F10 | Give someone who has never used a terminal the revised sheet, a test tag and its password. Note every place they stop. | They get the words. HF would value this test most. |
| DT-19 | F2, F13 | Open the 0.4.2 tag's run page and any re-run: write down the header's words, and whether the commit link ends in 40 characters. Then `https://api.github.com/repos/zivke/seedtag/actions/runs/<id>/jobs` in a private window. | *Triggered via push*, the full address, `runner_group_name` *GitHub Actions*. Correct Appendix C if the words differ. |
| DT-20 | F19–F21 | Words hidden: type `car`, then `daughter`, without tapping. Enter 12 words, tap word 3, press **⌫** three times. With 24 words, tap word 20 in *Check your words*. | Today: *card*; *10 of 12 words*; the empty cell may be off screen. After: a hint at `car`; 12 words; cell and hint visible. |
| DT-21 | F22, F23, F24 | At *This isn't an original chip* on the last tap, tap outside the dialog. In split screen, hold a tag at *Ready to scan* for a write, then fill the screen. Turn NFC off and on in quick settings, then scan. | Never "As you chose"; the reason in the prompt and nothing stale over *Backup done*; the tag is found. |
| DT-22 | F16 | Spare **unprotected lookalikes** only (permanent): page 3 to `E1 10 13 00`, then **Erase a tag**; a second one with Back up; dump page 29h. | After: page 29h unchanged. |

## Appendix A: the last tap (F3)

NF's protocol, with AR's names. `n` = probes the chip has accepted so far, carried in the request in place of `recheck`.

**Probe:** write a page's **own bytes** back, without the password, and judge by the reply. `0A` = accepted; an
`IOException` that isn't `TagLostException` = refused; `TagLostException` = nothing learned, same tap again. Pages: the
last free page, page 2, CFG0. Then a **control**: PWD_AUTH and the same write again, which must be accepted. Refused
without the password and accepted with it can only be the password. If the control isn't acknowledged, this phone hides
replies: use today's STAG pattern, cleaned up after PWD_AUTH.

| Tap starts with | Writes | Result |
|---|---|---|
| Any | Fresh read and raw comparison; zero the old data | Old data not cleared: same tap again. Never protect a tag with old data left on it |
| AUTH0 off | PWD, PACK, CFG1 only if it differs; reconnect; PWD_AUTH; CFG0 with 02h; read back | **Pending**, n = 0: neutral prompt, tick buzz |
| Same, but CFG0 doesn't read back 02h | Once more; if still not, FFh | **Can't be protected** |
| On, but not as SeedTag sets it | PWD_AUTH; CFG0 with 02h, at most twice, else FFh | **Pending**, n = 0. No probe in this tap. PWD_AUTH refused: *protected with another password* |
| On, 02h | **No settings written.** Probe, then control | All refused, control accepted: **Protected** |
| Same, any probe accepted | None | n + 1. Under 3: **Pending**, "hold it well away for two seconds". At 3: the free page was accepted → FFh, **Not enforced**; only page 2 or CFG0 → **Only partly** |

**Corrections to the third board's plan:** an accepted write to page 2 needs the same count, not a verdict at once; the
repair row needs a stop for a chip that rejects 02h; `clearRest` needn't authenticate if a tag with old data is never
protected; and `NfcAdapter.ignore(tag, 0, …)` after the tap that set AUTH0 may restart the chip without a lift (DT-11).

**Core:** `Finish` and `Protect` carry `misses: Int`; new results `BackupSwitchedOn(rest)` and `ProbeTaken`, which re-arm
the same scan without an error; a pure `ProbeVerdict.of(wroteSettings, refused, misses)`; `Guarded.Untested` for "on, not
tested"; `CopyWritten` and `clearCopyRest` with the copy's UID; `leaveUnanswered()` (F22); the notice for a copy that ends
early (F4). **Tests:** switch on then test; accepted once and twice then protected, and three times; another tag or a
tear between tries keeps the count; cancel, wipe and `forgetGuard` between taps; the same for a copy, one notice each; a
closed question leaves the next tag's answer alone; the verdict's truth table; the same for *Test the protection*.

## Appendix B: `apk-cert`'s rules (F1, F27)

*OK* only if all hold:

1. The last 22 bytes are the end record: `PK 05 06`, comment length 0.
2. The 20 bytes before it don't start with `PK 06 07`.
3. Directory offset + directory size = the end record's position.
4. `APK Sig Block 42` directly before the directory; both size fields equal and in range; the pairs fill the block exactly.
5. No pair ID twice.
6. No ID but v2 `7109871a`, v3 `f05368c0` and padding `42726577`. For any other: "this APK has a signature block this
   seedtag.py doesn't know. Don't install it on this check alone: use the seedtag.py that came with that release."
7. v2 and v3 both present.
8. Exactly one signer in each, and its first certificate has the release SHA-256.
9. The signature over the signed data, with that certificate's key, and the content digest over the file.

Tests: attacker's blocks first; v3 only; v2 only; bytes after the directory; wrong directory size; ZIP64 locator before
the end record and inside the directory; unknown ID; v3.1; v3.2; a repeated padding block; two signers; bytes after the
end record; an end record inside a comment; one content byte changed (rule 9). Don't refuse a v1 signature: older genuine
releases may have one.

## Appendix C: checking the CI run (F2, F13)

**`RELEASING.md` section 4**, in place of the text from "The pushed tag starts the workflow" to "Then:":

> The pushed tag starts the workflow. Read this section from the release clone, now at the new tag. Open
> `https://github.com/zivke/seedtag/actions/workflows/build.yml` by typing the address, and open the run of `vX.Y.Z`.
> - **Event:** the header says *Triggered via push*. Not *pull request*, *manually* or anything else. If it was re-run,
>   choose attempt #1 next to the run's name and read it there.
> - **Commit, all 40 characters:** the 7 the header shows can be forged. Click them, copy the address of the page that
>   opens, and compare it in the release clone:
>
>   ```sh
>   [ '<address>' = "https://github.com/zivke/seedtag/commit/$(git rev-parse 'vX.Y.Z^{commit}')" ] \
>       && echo SAME || echo "DIFFERENT: stop"
>   ```
>
>   Don't compare by eye, and don't use the summary's text or the artifact's name: the build writes those itself.
> - **One run:** exactly one run for the tag. Several, or none, means stop.
> - **GitHub's own machine:** Settings › Actions › Runners lists no self-hosted runner. Look before you push the tag and
>   again now.
> - **Download from this page only**, both the hash and the artifact.
>
> What this leaves you trusting: GitHub, the two pinned actions, the downloads the build pins, and your own review of
> the diff. A build of the tag on another machine, passed to `--expect`, removes GitHub from that list. Then:

**`release-tag.sh`'s last message** says the same in short: *Triggered via push*; the header's commit link opens exactly
`https://github.com/$repo/commit/$sha` (paste and compare); no self-hosted runner; several runs or none: stop. It first
runs one release late, so for the next release only `RELEASING.md` carries it.

## Appendix D: texts and values

**Last tap (F3).** Stages with protection: **Write · Protect · Test**; without: **Write · Check**. (If DT-11 passes, the
second and third prompts fall away.)
- After the write: "Written. Take the tag away, then hold it to the phone again. SeedTag checks the backup and protects it."
- After switching on: "The backup is on the tag and checked. One last scan tests the protection. Take the tag a hand's
  width away, wait two seconds, then hold it to the phone again."
- Once more: "The test has to run once more – the tag may not have been far enough away. Your backup is safe. Take the tag
  a hand's width away, wait two seconds, then hold it to the phone again."
- Instead of "until this window closes": "until SeedTag says it's done". Instead of "a second scan": "scanned again and
  checked".
- On, not tested (neutral, not red): "On, but not tested – changes need a password. **Test the protection**, below, checks
  that it's yours."
- The verdict, titled *The protection didn't work on this tag*: "The tag accepted a change without your password, so
  SeedTag switched the protection off again. The backup is fine. This can also happen when the tag wasn't far enough from
  the phone between scans. To try again, open **Check a tag**, type your password and tap **Protect it against changes**,
  and take the tag a hand's width away each time. If it says this again, this tag can't be protected – keep it somewhere
  safe, or use another tag."

**Heir sheet (F9–F12).**
- Section 3, new rows: *Written with SeedTag version* (0.4.2 or earlier: "old tag"); *SHA-256 of `seedtag.apk`*. Drop
  "and by *Erase a tag* without the password". Say to paste the hashes from the release notes before printing.
- Section 4: "Get the wallet only from this address: ____________".
- Phone, first: "On a computer, `sha256sum seedtag.apk seedtag.py` (on Windows `certutil -hashfile <file> SHA256`) must
  print the two SHA-256s in section 3." Then: "Install SeedTag, turn on airplane mode, and check that Wi-Fi and Bluetooth
  are off. Open SeedTag, tap **Show the seed phrase on a tag**, type the password, tap **Scan tag** and hold the tag to the
  back of the phone. When you've written the words down, tap **Close SeedTag** and restart the phone."
- Phone, if refused: "If the phone refuses to install it because its developer isn't verified, that doesn't mean the file
  is fake: the check above decides that. Use the computer way below, or a phone that already has SeedTag."
- Computer: "Put `seedtag.py` and `tag.txt` in one folder and open the terminal in it." "Nothing appears while you type
  the password: that's normal. Press Enter, then wait: it can take five minutes and looks as if it has stopped." "If it
  prints NOT VERIFIED and section 3 says the tag is an old tag, that's expected: run it again with `--old-tag` after
  `verify`. Either way the words in step 4 are still the seed."
- Before the wallet: "Never install the wallet from a search result, an advert or a link someone sends. If it's a hardware
  wallet, type the words only on the device itself, never on a phone or computer."

**Dashes to change back (HF-10).** `BackUpScreen.kt:104`: "To prepare it, install all system updates while it can still go
online, then factory-reset it." `Dialogs.kt:664, 677`: "If you leave it unprotected, anyone who holds…", "Without it,
anyone who holds…". `:632`: "Go on only if losing this tag wouldn't matter because you have other backups of the seed."
`:353`: "…as strong as they were then, and you can tap **Write anyway**." Colons again where a list or steps follow:
`BackUpScreen.kt:87, 959`, `HomeScreen.kt:261`. Two sentences: `BackUpScreen.kt:930`, `ReadScreen.kt:171` (with **Make tag
read-only** marked), `TagIo.kt:877`.

**Per-tag write password, if the owner says yes to E11 (CR).** `secret` as now;
`tag_secret = HMAC-SHA256(secret, "seedtag tag uid v1" | UID)`, the UID's 7 bytes in selection order; PWD =
`tag_secret[16..20)`, PACK = `tag_secret[20..22)`, Ultralight C key = `tag_secret[0..16)`. A UID that isn't 7 bytes: no
protection. For FORMAT.md section 7's secret: UID `04112233445566` gives PWD `609242a6`, PACK `34cb`; UID `04112233445567`
gives `8ebf3cc9`, `03ae` (recomputed by the coordinator).
