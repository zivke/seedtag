# Changelog

All notable user-visible changes to SeedTag. The format follows
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/). Versions are the
`versionName` in `app/build.gradle.kts`.

## [Unreleased]

### Added
- An optional tip for the copy of your seed on paper or metal, which anyone who finds it can use: Seedcoy, another app by
  SeedTag's author, can disguise it as another valid seed phrase, with a password of its own. In the README (*Hiding the
  seed's own copy: Seedcoy*), `SAFETY-LEVELS.md`, *Backup done* and About, with what to watch for.
- A wrong seed word can be fixed on its own: tap it, in *Enter your words* or *Check your words*, and type just that
  word again. Tapping it again, or **Keep the word**, keeps the old word.
- `seedtag.py apk-cert seedtag.apk` checks an app file before it's installed, with Python's standard library alone:
  it prints the file's SHA-256 and its signing certificate, and says *OK* only for a file signed with SeedTag's
  release key and unchanged since. It checks the signatures themselves, and refuses any APK laid out differently from
  a SeedTag release, so nobody can hide their own signature behind the genuine one (exit 1; boards C32, F1, F27).
  `sign-release.sh` runs it on every release. The heir sheet has the
  certificate pre-printed and a row for the app file kept with `seedtag.py`; the README and heir sheet say to keep
  `seedtag.apk` and its SHA-256 next to `seedtag.py`, and that SeedTag isn't in any app store (board C32).
- `FORMAT.md` walks through one backup step by step in hex (the password after NFKD, both Argon2id outputs, the key,
  nonce, ciphertext and tag, the NDEF bytes, the seed ID and the tag secret), says how entropy becomes words, gives
  the wordlist's SHA-256 and what NFKD needs of a Unicode version, and lists the standards it builds on. The new
  `intermediate-vectors.tsv` holds every step for each word count, checked by both test suites, so a decoder
  written decades from now can find exactly where it goes wrong (board C35). `FORMAT.md` also notes, for a v2,
  that copies of one seed under different passwords share a salt (board C34).
- **A start page** instead of the tabs. SeedTag opens on what it does, its two promises (no internet: it can't go
  online at all; nothing saved), whether airplane mode is on and why that matters (malware could send out the seed
  phrase or password the moment it's typed; NFC keeps working), and *What do you want to do?*: **Back up my seed
  phrase**, **Check a tag** (was Verify), **Show the seed phrase on a tag** (was Restore) and, set apart, **Erase a
  tag**. Below them: the safety advice level and *Before you start*, the NFC-spot finder (**Find where to hold the
  tag**, on a page of its own, as from the link under each task's first step), **Show technical details** and About. A
  task opens on its own, with its name and **←** at the top; **←** or Back returns to the start page, asking first
  if that would clear words or a password, and then clears them. The general advice is said once, here, not at the
  top of every task, and the warnings about a problem right now (debugging on, another app's overlay, apps with
  accessibility access, NFC off) show on every screen; *not offline* shows where words or a password are typed or
  shown.
- **Four safety levels** (Basic, Careful, Paranoid, Maximum): `SAFETY-LEVELS.md` says what each protects against and
  what to do at it, with a printable tick-list per level and how to make your own passphrase with coins or dice;
  README *How careful to be*. In the app, the *Safety advice level* slider in *Before you start* (Basic at first, not
  kept) runs from a red *No advice*, which turns the advice off, through yellow (Basic) and green to blue (Maximum),
  with a link to each level in detail on GitHub. The levels are advice only: SeedTag works the same at every level,
  blocks nothing, and always warns you when something is wrong. The checklist gives that level's advice (checking the
  app's certificate from Careful on, SeedTag on a computer only from Paranoid on), the password step from Paranoid on
  recommends a passphrase made with coins or dice and rates BIP39 words that way, and *Backup done* lists the
  level's next steps.
- **Back up checks its own work and protects the tag.** After writing, it asks you to take the tag away and hold it
  again. On that tap SeedTag reads the backup afresh and compares it, clears the old data after it, and protects the
  tag against changes: a write password made from your backup's password (so it isn't stored anywhere). One last tap
  tests it, after the tag has been away from the phone, which is when a chip starts to apply it. From then on no phone
  can change or erase the backup, make the tag read-only or put a password of its own on it without yours. Any phone
  can still read it. There's nothing left to check by hand after a backup: *Backup done* says what was checked and
  whether the tag is protected. It works on NTAG213, 215 and 216 tags and chips from other makers that work like them;
  on one of those, SeedTag says *This isn't an original chip* at the first scan: protecting it may ruin it, and
  leaving it unprotected (*I understand, leave the tag unprotected*) is explained before you choose. The test changes
  nothing on the tag; only a chip that takes a change without the password three times has the protection switched off
  again. A tag pulled away at any point is finished by the next tap, and if you stop before the test, *Backup done*
  and **Check a tag** say that the protection is on but not tested (boards F3, F35).
- **What the protection covers, and how it's read.** The tag's lock bits too, so without your password nobody can make
  part of the tag read-only for good (board C17; tried on an NXP NTAG213 and a chip from another maker). Scans that
  follow a write or a check take only that same tag, never a copy with the same backup on it (board C3). **Check a tag**
  reads the protection as the chip has it: a protection cut short, or another app's password on part of the tag, shows as
  *Only partly*, and **Test the protection** proves that it's your password and puts a half-on one right (board C2).
  Which chip a tag has is never concluded from a command that got lost: SeedTag tries three times, and if it still can't
  tell, asks you to hold the tag still, before you type anything. A tag that refuses to show part of its memory is called
  that (*another app may have put a password on it*; boards F6, F17, F18, F36).
- **The protection comes off by itself** when an action needs it, with the backup's password: **Erase a tag** asks
  for it, **Back up** over a protected backup asks for that backup's password (**Type the old backup's password**) and protects the
  tag again with the new one, and **Make tag read-only** removes it first. **Check a tag** offers **Protect the tag
  against changes** for a tag that isn't protected (one written by 0.4.2, say). A tag whose password is lost can't be
  erased or reused by SeedTag; the password step and Erase say so. `seedtag.py tag-key` gives the write password
  (`FORMAT.md` section 6), to remove it without SeedTag, and `seedtag.py check` accepts it.
- **Show technical details** (on the start page, never saved): the chip, the data format, the tag's
  write-password settings, sizes in bytes, what stays in memory until SeedTag ends, how erasing overwrites a tag, how
  SeedTag guards its screen, the `seedtag.py` commands for the level and what went wrong in a failed tap's own terms
  show only with it on, as extra facts or in a quiet *Technical* box. Switching the protection off for a backup and
  **Remove write password** are there too. Without it, every result says what matters in plain words.
- **Erase a tag**: scan a tag to see what it holds, then erase it. For a SeedTag backup you can first check its
  password, to be sure it's the backup you mean, or erase it without checking (a protected backup needs it). It asks
  first, and only erases the same tag, with the same content, that was scanned; tapping the same tag again finishes
  an erase cut short. The tag's whole data area is overwritten with zeros and read back before it's left empty and
  unprotected, not just its first few bytes, and on Type 2 tags checked page by page. Erasing clears only the tag: if
  someone copied the backup earlier, they can still open their copy with your password, so if that may have happened
  and the password may be known or isn't strong, move your funds to a new seed. You don't have to erase an old backup
  to write a new one: Back up overwrites it, after asking you.
- **Check your words**, a step in Back up between the words and the password: the whole phrase, to compare with your
  written seed before it's encrypted, then **All words match** (only while the words are shown) or **Fix a word**. The
  checksum lets about one wrong word in 16 through with 12 words, and nothing after this step could catch it. From
  Careful on, *Backup done* also suggests showing the words once on the tag.
- **Write a copy to another tag**, on *Backup done* and under a **Check a tag** result: the same backup on a second
  tag, without typing the words again (retyping a generated passphrase as your own password would also have rated it
  Weak). It writes the tag's text unchanged, so the same password opens both; the copy gets the same last taps as a
  backup (checked, old data cleared, protected), and a tag that already holds this backup is recognised. However its scans end (**Cancel**, leaving
  SeedTag, sitting idle), SeedTag says whether the copy was checked and protected (board F4).
- **Close SeedTag**: the ✕ at the top right (every screen but About) and a button at the end of each task. It clears
  everything, ends SeedTag at once and takes it out of Recents, after asking; the question says what goes with it
  (the backup's seed ID, a result on screen) and to restart the phone afterwards. It waits while a tag is being read
  or written. With technical details on, it also says which copies only ending SeedTag clears (the password as text
  while **Show** is on, the memory Argon2id used, copies of the key), and which no app can.
- A **tag check code** for each backup (`1a2b-3c4d`), shown on *Backup done*, under a **Check a tag** result and in
  **Erase a tag**'s scan (no password needed there; from Careful on, or with technical details), and printed by
  `seedtag.py decrypt` and `verify` before they ask for the password, and by `encrypt` and `check`. If the text was
  typed in with a mistake, the code differs, so a typo no longer looks like a wrong password. It isn't secret;
  `FORMAT.md` describes it, `check-codes.tsv` has its vectors.
- **Check a tag** and **Show the seed phrase on a tag** say whether the tag's message is exactly what SeedTag writes
  (one Text record, language `en`, the exact Base64 text, and on Type 2 tags the record as stored in memory), and if
  not, what's different, when that's fine (a tag written with another app), and what to do otherwise. After writing,
  the read-back compares the whole message, not only the text.
- As soon as the phone finds the tag, it buzzes once and the scan window says *Tag found*, with what's being done
  and, for writing, erasing, protecting or making a tag read-only, which step it's on, until it's done or fails. So
  you know you've found the NFC spot and to keep the tag there. While a tag is being written, the window has no
  Cancel: the write can't be stopped halfway.
- Back up warns when the tag you check is MIFARE Classic: many phones can't read it at all, so a backup on it might
  not be readable on the phone you have when you need it. It suggests another tag; **Use this tag anyway** still goes
  on (for practice, say).
- Screen-reader support (TalkBack): every keypad key is a named button (*Delete*, *Shift* with its state, *Digits
  and symbols*, …), a result (*Verified*, *Backup done*) and the word count are announced, and the idle timeout
  restarts while you explore the screen by touch. A hidden password is read only as its length and a hidden word as
  *hidden*; announcements never carry a word, a password or a code; behind a question, nothing else can be read.
  README, *With a screen reader*: use headphones, and what the speech engine hears.
- A neutral *Accessibility is on* notice while seed words are on screen (Back up's words and *Check your words*,
  **Show the seed phrase on a tag**) when the phone's own screen reader or another preinstalled accessibility feature
  is on: it may read the words aloud through a text-to-speech app. **Hide** puts it away. The red banner still names
  installed apps with that access.
- A known-answer self-test before the first backup of each run: a fixed test backup is sealed and must come out
  exactly as `seedtag.py` makes it, then open again. A fault in this phone's Argon2id or AES that's the same both
  ways would pass the decrypt-before-write check and give a tag that opens nowhere else; now SeedTag refuses to
  write and says not to make backups on this phone. The first backup takes one more Argon2id run.
- *About › Open-source licences*: what SeedTag includes by others (AndroidX, Compose, Kotlin, Material Symbols
  icons under Apache-2.0; Bouncy Castle and the BIP39 wordlist under MIT), and the full text of each licence and of
  the GPL, as those licences ask. In the repository: `LICENSES/` and `THIRD-PARTY.md`.
- `seedtag.py check <DUMP>`: reads a full memory dump of the tag (a Flipper Zero `.nfc` file, as NFC Tools exports
  it, or NFC Tools' text export of *Read memory*, which can't show the chip's version) and checks every page of an
  NTAG213, 215 or 216, or another maker's chip with their layout (with a warning), for anything besides the backup:
  data after it, other records, a password-protected area, changed settings, counters, a serial number not starting
  with NXP's 04. It recognises a tag SeedTag made read-only (*Read-only for good*) or protected. No password needed.
  `decrypt` and `verify` take the dump in place of the text. The README says how to take the dump with NFC Tools and
  shows what a clean NTAG213 looks like, page by page.
- `seedtag.py verify` says whether a tag's salt and nonce are the ones worked out from the seed and password
  (*worked out*: nothing can be hidden in them) or random (a tag from 0.4.2 or earlier), and fails if only the
  nonce is, which no honest writer makes. `derived-vectors.tsv` has the vectors.
- `seedtag.py decrypt` and `verify` say, before asking for the password, whether the tag's text is exactly what
  SeedTag writes. Text saved from the tag unchanged that isn't exact means something else wrote or changed the tag,
  and may have hidden data in it. The recommended procedure has you check a tag this way.
- `seedtag.py decrypt --builtin` and `verify --builtin` use only the built-in Argon2id and AES-GCM, even when a
  package is installed. `decrypt` reminds you to close the terminal window once the words are written down: they
  stay in its scrollback until then. The heir sheet says so too.
- `seedtag.py encrypt` warns, and asks before going on, when the app couldn't type the password (a character its
  keyboard doesn't have, or more than 128 characters): such a backup would open only on a computer. It never
  shows which characters. `keyboard-chars.tsv` lists what the keyboard types, for both test suites.
- `FORMAT.md`: the tag format in full, enough to write an independent decoder, with the envelope that versions from
  0.4.2 on use to recognise a backup in a newer format, and what a v2 must keep. It and the test vector files are
  under `0BSD`, like `seedtag.py`.
- README, *What the tag is for*: what losing a tag, the password, the seed's copy or a whole place means and what
  to do (two copies of the password, never with a tag), and that nothing helps against coercion. A printable
  `HEIR-SHEET.md` to fill in by hand: what the tag is, where the pieces are, the seed ID and tag check codes, the
  wallet and its passphrase, and the exact recovery steps, with no secret on it.
- README, *Recommended procedure*: the safest way to use SeedTag from a spare phone's setup to keeping it afterwards
  (install without adb, practise with a throwaway seed, back up, show the words and compare, check the tag off the
  phone, make it read-only last, two tags, the written password with a copy of `seedtag.py`), and *Storing a tag*:
  what physically kills a tag (heat, wireless chargers and induction hobs, bending), and writing a fresh set of tags
  every five years or so.
- A tests-only GitHub Actions workflow (`test.yml`) on every branch push: `make test`, `make test-cross`, and
  `seedtag.py` with the `cryptography` package on the runner's Python and the newest one it has, with `-W error`.
- `make format` and `make lint` (ktlint, ruff, shfmt, ShellCheck), pinned by SHA-256; `make check` and `test.yml` run the
  linters. The release workflow builds in an image without them.

### Changed
- The app's texts, the README, the safety levels and the heir sheet name the thing they talk about instead of saying
  "it" or "they", buttons included: **All words match** (was *They match*), **Keep the word**, **Protect the tag**, **Type
  the old backup's password**, **Show the passphrase again**. Four explanations are clearer: *No internet* says that your
  phone doesn't allow SeedTag to use the internet; *Never opens by itself* says what to do, with the reasons under
  *Learn more* at Paranoid and Maximum; *Check your tag* and Erase's first scan say that nothing on the tag is changed
  or deleted; and Erase says that SeedTag can't tell *which* backup a tag holds without the password. The advice about
  radio equipment shows only at Paranoid and Maximum, and says why the radio matters.
- Bouncy Castle, used only for Argon2id, updated from 1.86 to 1.87. The key derivation is unchanged: the test vectors
  still match byte for byte. It now also clears Argon2id's 64 MiB of working memory when a run fails.
- The [heir sheet](HEIR-SHEET.md) starts with checking both files against SHA-256s on paper, which releases now list and
  whose files they attach (`seedtag.py` too); it says what an heir sees at each step, what to do if Android refuses the
  app, and warns of fake wallet apps (boards F9 to F12). A password that doesn't open a tag now shows the tag check
  code, from Careful on.
- Releasing: the CI run is checked by its full commit address with a pasted command, *Triggered via push* and no
  self-hosted runner; `release-tag.sh` shows changes to `CLAUDE.md`, `.claude`, `RELEASING.md` and the heir sheet in its
  short review; `gradle.properties` may hold only plain lines (boards F2, F13, F31, F32).
- A seed word typed out in full on the keypad is taken by itself, and the next word begins: no tap on the
  suggestion needed. The 49 words that begin a longer one (*act*, *action*) still take a tap, so the longer word can
  be typed.
- The app's explanations use a dash where they used a colon: *No – any phone can change or erase the backup*
  instead of *No: any phone…*. Lists and labels keep their colon.
- The warnings at the top of the screen (debugging on, another app covering SeedTag, apps that can read the
  screen, accessibility on, airplane mode off, split screen) are short: what's wrong and what to do, with the
  explanation behind **Learn more** and their links on one line. With a large font and a keyboard open, they no
  longer fill the screen.
- A new look: a warm off-white (or, with the phone's dark theme, navy) background with one orange
  accent; the start page opens with the icon and the name large, and its tasks are rounded cards with an icon each,
  **Back up my seed phrase** filled orange; cards have no outlines; group names and *STEP 2 OF 5* are in capitals,
  above a thicker step bar; titles are bold. Nothing else changed: the same text, the same red for what's wrong
  or permanent and amber for advice.
- In split screen or a pop-up window, SeedTag says another app could also get a tag held to the phone, and only
  checks tags until it fills the screen again: a tap that would write, erase, make read-only or protect one is
  refused, and the scan waits. Taken back to the front, it takes the tag reader again (board C27).
- `RELEASING.md` lists the release blockers: the test plan rows that change chips for good or decide protection,
  which must pass on two genuine NXP chips per model before a release (board C16).
- Builds: every Gradle run through `make` verifies dependencies strictly, `check-deps.py --config` also refuses a
  `gradle.properties` that loosens verification, and CI fails if the build changed anything Gradle verifies against.
  The release workflow installs `seedtag.py`'s test packages only after the APK is uploaded. `make build` warns
  loudly when the tree has uncommitted changes, since the APK records only the commit (board C28–C30).
- `seedtag.py` helps with a wrong password: for a password made of words it names those not on the word list by
  position, as the app does, and it uses the tag check code it just printed to tell a typo in the text from a wrong
  password, instead of suggesting both. "corrupted blob" is gone. A tag in a newer format is said before the password
  is asked for, and a memory dump's own fields can't put control characters on the terminal (board C38, RT-9).
- `seedtag.py encrypt` first checks that the computer's Argon2id and AES-GCM give SeedTag's known answer, as the app
  does, and refuses to encrypt if they don't: a backend that computes something else would make backups no phone
  opens. After a wrong password, `decrypt` and `verify` run the same check and say if the fault may be the
  computer's, not the password (board C33).
- `seedtag.py verify` prints *OK (derived)* and exits 0 only when the salt and nonce are worked out from the seed and
  password. Random ones, what SeedTag 0.4.2 and earlier wrote but also what a malicious build would write, now print
  *NOT VERIFIED: salt and nonce are random* and exit with 3, unless `--old-tag` says the tag is that old (board C9).
- Plainer words everywhere a beginner reads: no NDEF, NTAG21x, BIP39, checksum, Argon2id, APK or `seedtag.py`
  outside the technical details (the tag models to buy, NTAG213, 215 and 216, stay); SeedTag on a computer is
  "SeedTag's computer tool". *Before you start* gives what to do (tap **Close SeedTag**, restart the phone), not
  how memory works, and says simply that SeedTag warns if it detects that any other app has access to its screen.
  Erasing, protecting a tag and making it read-only report their steps and problems plainly too (no zeros, write
  password or lock bits), holding the tag to the phone is never called a tap, and dozens of sentences are shorter
  and clearer. `tools/check-plain.py` (in `make check`) keeps it that way.
- Wherever the app's text names something, it stands out: buttons, links and settings to tap in semi-bold (tap
  **Scan tag**), screen and dialog titles and labels to look for in italics (*Tag detected*), as in the README.
  Screen readers read the same words as before.
- *Before you start* is red only for what's wrong right now (not offline, debugging on); advice that's always true
  is amber. *Safest on a spare phone* comes right after *Read every screen carefully* and says plainly why a phone
  that's never online is safest and how to prepare one; the airplane-mode line says what an everyday phone offline
  can't protect against. The About page has the same explanation.
- The *fingerprint* is now the **seed ID**, and the *check code* the **tag check code**: in the app, `seedtag.py`'s
  output, the heir sheet and the docs. The values are the same; wallets call a different number "fingerprint", and
  a phone has a fingerprint sensor.
- "Lock" now means only a password lock someone else could put on a tag, everywhere: making a tag read-only says
  *read-only* (**Make tag read-only**, *Tag is now read-only*, *Make it read-only*), and the chip's settings are
  *frozen*. The datasheet's lock bits and lock bytes keep their names. A check that finds a different seed from the
  backup just written is headed *Not the backup you just wrote*.
- **Make tag read-only** on an NTAG213, 215 or 216 (and chips from other makers with their layout, after a warning)
  no longer uses Android's read-only function. SeedTag makes the tag read-only itself, as the chip's datasheet gives
  it: the settings frozen for good (so nobody can put a password on the tag, not even one that locks it against
  reading), the lock bits for every data page, the read-only mark. Then it reads every part back and says the tag is
  read-only for good only if it is. If it's cut short, holding the tag again finishes it. **Check a tag** says
  whether a tag is read-only. On other chips it's Android's read-only function as before, and the messages no longer
  claim what SeedTag can't check.
- New backups' salt and nonce are worked out from the seed and the password (FORMAT.md section 2) instead of
  drawn at random, in the app and in `seedtag.py encrypt`, so that no poisoned build can hide anything in those 28
  bytes unseen. Every older version still opens these tags, and older tags open as before (same format, version
  byte `01`). Two backups of one seed with one password are now identical. Writing takes one more Argon2id run.
- After writing a backup or a copy to an NTAG or another Type 2 tag, SeedTag also reads the message straight from
  the tag's memory and compares it: Android's own read-back takes the message's length from what it read before the
  write, so a length the tag got wrong went unseen. A mismatch, read twice, calls the tag faulty as before.
- A password that doesn't open a tag no longer ends at "Wrong password, or the tag data is corrupted". The message
  says what to check, in order: compare the password with your written copy, check that it's the right tag, and (from
  Paranoid on) try SeedTag on a computer. For a password made of words, it says which ones, by position, aren't on
  the word list.
- The password keyboard is wider (almost to the screen's edges) and puts the space after a tapped word suggestion in
  by itself, when the next letter is typed: no space key between the words of a passphrase, and none at the end of
  the last one. A space typed anyway counts as that one; a digit or symbol attaches to the word; ⌫ works as before.
- `seedtag.py` and the app accept a backup's text the way it may have been copied or typed: spaces and line breaks
  anywhere, missing or extra `=` at the end, `-` and `_` for `+` and `/`, and the `en` some NFC apps show in front.
  `seedtag.py` also reads it from a file, and says plainly what's wrong with the text: a character that can't be in
  it, the wrong length (with the lengths a backup has), or a wrong first character.
- **Show the seed phrase on a tag** and `seedtag.py decrypt` say, next to the words, that only the seed's words are
  stored: a wallet passphrase (a "25th word") isn't, and a wallet can also look empty when the funds are under
  another account or address type. The seed ID is described as SeedTag's own, not the one a wallet shows. A checksum
  mismatch adds that a phrase whose words are all right isn't a BIP39 phrase (an Electrum one, for example); Back up
  names Electrum, SLIP-39 and Monero phrases as not supported.
- When a scan or check is done, the screen scrolls to its result instead of to the top, so with a large font it
  isn't left below the explanations; closing a result's dialog no longer sends the screen back to the top.
- *Turn on NFC*, the accessibility banner's link and *Open Developer options* ask first (**Clear and open Settings**
  or **Stay**) while something you entered or restored would be lost: Settings is a separate app, and leaving SeedTag
  clears everything. For NFC, the question points to the quick-settings button, which doesn't leave the app.
- *USB or wireless debugging is on* is a warning on every screen, and says, on Android 11 and older, that a computer
  with debugging access can also mirror the screen, SeedTag's included (README too).
- **Clear** on the Words step asks before removing the words entered so far.
- SeedTag always starts in a task of its own (`singleTask`), so another app can't start it inside its own task,
  where Back would lead to whatever that app put behind it, such as a lookalike screen. `check-apk.sh` checks it.
- The screen and every dialog are excluded from Android's content capture and autofill, so no text on them is
  handed to those services, and screenshots are blocked before the screen is first set up.
- Less library code runs: nothing starts by itself at launch any more (no startup provider, so no emoji font lookup
  in Play services, no profile installer and its receiver, no component factory); the APK declares only SeedTag's
  own screen, and the build fails if a library adds anything. Five unused libraries are left out of the build, and
  two unused ones (Compose preview tooling) are gone.
- Built with current tools and libraries: AGP 9.5, Gradle 9.9, Kotlin 2.4, Compose 1.12 (BOM 2026.09.00), activity
  1.13, lifecycle 2.11; compiled against Android 17 (API 37) and targeting Android 16 (API 36). On Android 16, large
  screens (tablets, unfolded foldables) may now show the app in landscape: Android ignores the portrait lock there for
  apps that target it. The build also fails if a library makes the system load a shared library into the app that
  hasn't been looked at.
- The icons are Google's current Material Symbols, kept in the app's own files instead of coming from a library
  Google no longer updates, so they look slightly different (rounder, lighter).
- The password meter's "fair" colour in the light theme is darker, for readable contrast (5.1:1, was 4.0:1).
- The beta notice (README, the disclaimer in the app) and the MIFARE Classic hint say SeedTag has been tested with
  NXP NTAG21x tags, the NTAG213 and the NTAG215, and the disclaimer asks you to always keep another copy of your seed
  phrase.
- README, *Using it safely*: check a new tag on another, offline computer with `seedtag.py`'s own code
  (`python3 -I -S seedtag.py verify`), which a poisoned library in the app couldn't fool, and read it with another
  NFC app to see that it holds nothing else; what that can't rule out (the tag's memory outside the message). *Buying
  one*: how to check that an NTAG is genuine NXP. *Recovering on a computer* says how to run `seedtag.py` without
  any installed package. *What's wiped from memory*: leaving the app clears what was typed or decrypted from it, but
  its process stays in memory for a while, with the copies that can't be wiped: close SeedTag and restart the phone.
  The space table gives the exact byte counts the app checks (111 for 24 words, not ~114), for every phrase length.
  A new report lists every dependency and what it could do if poisoned.
- Every file's licence is recorded (REUSE layout: SPDX headers, `REUSE.toml`), checked by `make check`. The BIP39
  wordlist embedded in `seedtag.py` carries BIP-0039's MIT notice; the rest of `seedtag.py` stays 0BSD.
- Stricter build checks: `check-apk.sh` also refuses an Application class, a second process or shared user ID,
  intent filters beyond the launcher's, `<queries>`, a declared permission but androidx's own, a lowered min or
  target SDK, cleartext traffic, missing data-extraction rules and unknown native libraries; `check-workflows.py`
  refuses other triggers, write permissions, other runners, `container` and `services`; and every build first
  checks that `verification-metadata.xml`'s `<configuration>` block trusts nothing new.
- Reproducible builds: `.gitattributes` keeps text files LF on every checkout (Windows included), and the
  libraries' `.so` files are packaged as they come even where an NDK is installed. The README says the build is
  reproducible in the dev container's image (Linux, Docker).
- Dev container: the Gradle cache volume is per project (`gradle-cache-${devcontainerId}`), so another project's
  container can't put an init script or a patched Gradle into SeedTag's builds; no GitHub CLI (only needed on the
  host); the two Android SDK files the compiler reads are checked by SHA-256.
- Releasing: `sign-release.sh --run-commit <address>` refuses to sign unless the CI run's commit, copied from GitHub's
  run page, is the tag's, in this repository and in all 40 characters (board F2). Without it, it warns.
- Releasing: `sign-release.sh` names the signature schemes instead of leaving them to `apksigner`'s defaults (v2 and
  v3, no v1, no v4 file) and refuses a signed APK that doesn't have exactly those and one signer
  (`apksigner verify --min-sdk-version 26`). RELEASING.md says what its refusal means. It stays plain POSIX `sh`,
  so it also runs where `/bin/sh` is dash (Debian, Ubuntu); `make check` parses every `sh` script with dash.
- Releasing, `tools/release-tag.sh`: tags only the release commit itself (it refuses a later commit, whose parent
  already has the version), and RELEASING.md passes it with `--commit`. A changed Gradle wrapper jar, and the Gradle
  release a changed `gradle-wrapper.properties` names (it must be on services.gradle.org), must match a checksum you
  paste from gradle.org. Refuses submodules, a diff with NUL bytes (a binary file shown as text, with the files
  named) and a bare `diff` attribute in `.gitattributes`.
- Releasing, `tools/release-tag.sh`, review display: marks zero-width and other invisible characters (`<inv>`) and
  more bidirectional marks, warns about them with the right file names, and shows added lines outside `*.md` with
  letters that look like Latin ones (Greek, Cyrillic, fullwidth). Cleans the names of ignored tags.
- Releasing, `tools/release-tag.sh`, setup checks: fsck on the fetched objects; the signing key and allowed-signers
  file must be outside the clone and not symlinks; one warning each for git config and environment that choose
  programs git or ssh run, saying what they mean; the message for a key in GNOME's SSH agent says to move it out of
  `~/.ssh`. It shows the pager and runs from any folder of the clone.

### Fixed
- The links in About ask first if opening the browser would clear words or a password you typed.
- The memory-dump step says to take it in airplane mode and to delete the export afterwards, and *Paranoid* gives the
  reason that still holds for making the tag read-only: a radio receiver nearby could pick up the password that
  protects it.
- Typing words (boards F19 to F21): SeedTag says when the letters are already a word that a longer one starts with, an
  ignored letter no longer buzzes, **⌫** never removes another word while one is typed again, and where you are is said
  right above the keypad, always in view.
- With another app on the screen, a scan that would write says so in *Ready to scan* itself, also for pop-up windows
  (board F23).
- Darker orange and green in the light theme, **Cancel** no longer in orange (board F33); **Check this tag again** when
  the chip couldn't be read (board F34); the message is called *exactly* as SeedTag writes it only if the tag's memory
  was compared (board F28). Protecting, testing and erasing say to do it at home, not in public (board E11).
- `seedtag.py` says *there's no file named tag.txt in this folder* instead of calling the name a damaged backup, reads
  files that Windows' editors saved with a byte-order mark or as UTF-16, and says before a slow decryption that it can
  take minutes and that the password doesn't show while it's typed (board F10).
- `seedtag.py check` fails a dump with pages past the tag's end or with a page given twice, which it skipped (boards E25,
  F30), and says that it doesn't check the chip's signature. `verify --old-tag` now says *OPENS (old tag: salt and nonce
  can't be checked)*, not *OK* (board F29).
- The *Ready to scan* window no longer says to hold the tag until it closes, since it stays open between the scans of
  one job: the tag stays until SeedTag says it's done, or asks you to take it away (board F3).
- The warning that another app covers SeedTag says what to do in the part that's always visible: close that app, and
  don't enter your seed if you don't know which one it is. That was behind **Learn more**, which can't be tapped while
  the app is there (board F7).
- An app with accessibility access could write its own text into SeedTag's warning, since it chooses its name: whole
  sentences, or enough lines to push the warning off the screen. The name now shows in quotes, on one line, without
  hidden characters and cut to 30; more than two apps show as *and 3 more* (board F8).
- The airplane-mode and *Accessibility is on* warnings also show where Erase, and Back up over an old backup, ask for
  a backup's password (board F15).
- Airplane mode, Wi-Fi, Bluetooth and USB debugging are watched while SeedTag is open, so a radio that comes back on by
  itself shows at once. **Hide** hides the state you saw, not one that changed in the meantime (board F24).
- A tag that claims to be bigger than its chip is (boards E9, F16) is now taken for the size it really has: Back up counts
  only that room, and neither Erase nor clearing old data writes past it, onto the chip's lock and settings pages.
- **Make tag read-only** looks at the whole memory first (boards E14, F26): anything after the backup is cleared, up to
  the chip's lock page (two and four pages of an NTAG215 and 216 were never looked at), and a tag that holds something
  else, or its backup stored in another way, isn't made read-only.
- Secrets' lifetimes: leaving **Check a tag** or **Show the seed phrase on a tag** now also clears the tag's
  write-password secret (scan the tag again to protect it from there), every question closes when SeedTag clears
  everything (the *prepare this tag* one didn't), and a secret is never cleared while a tag operation is still using
  it, which could have left a tag protected with a password nobody can work out (board C23).
- A tag that carries a link, an app or a store record next to the backup (which any phone touching it would open) now
  gets its own red *Someone changed this tag*, not the general note. How a tag differs from what SeedTag writes is also
  said when it doesn't open (wrong password, newer format, damaged), and the newer-format message says the tag may
  have been changed. *Make tag read-only* and *Protect the tag against changes* refuse a tag that holds anything besides the
  backup, which they would otherwise make permanent. The heir sheet mentions it too (board C6).
- From *Paranoid* up, *Before you start* has *Make your passphrase first*, with the coin and dice steps and a word list
  printed beforehand: the passphrase used to be asked for only at step 5, with the seed typed and the idle wipe running.
  The password step says to close SeedTag and make it first if it isn't ready (board C13).
- A passphrase of list words typed in (below *Paranoid*), such as a generated one retyped for a second tag, is no
  longer only called *Weak*: the meter and the question before writing say it's as strong as it was if SeedTag
  generated it, and far weaker if you chose the words yourself (board B7).
- Smaller corrections from the second board review: the *Accessibility is on* notice shows on password screens too
  (a screen reader speaks every key) (C24); the debugging warning says a paired computer can read the screen as text
  and tap for you on any Android version (C25); on Android 8–11 the app no longer claims to hide other apps' windows,
  and says it notices one only under your finger (C26); the memory-dump step says to use NFC Tools on another phone,
  not the spare one (C39); the app no longer suggests the untested NTAG216 (C41); *Make tag read-only* says that
  destroying the tag is then the only way to retire it (C42).
- Plain wording for the core's messages too: a wrong word order says *These words don't make a valid seed phrase*
  instead of "Checksum mismatch … BIP39", and damaged or newer tags no longer show "not Base64", a format number or a
  file name; those details show with technical details on. `check-plain.py` now scans the core as well (board C21).
- If every written copy of the password goes missing, the README's loss table and *This password is the only key* now
  say to treat them as found (move the funds) and to destroy the old tags, which can't be erased without the password
  (board C14).
- The start page, the README and the heir sheet say that SeedTag never opens by itself when a tag touches the phone:
  any installed app may ask to open for a tag's text, so an app that opens by itself isn't SeedTag, and the password
  must never go into it (board C7).
- At Basic, where the seed ID and the tag check code aren't shown, no text refers to them any more (*What a check
  does*, *What this means*, *Close SeedTag?*, Erase's question), and Erase hides them too, as Check a tag does. The heir
  sheet says to choose *Careful* or turn on technical details to see them (board C10).
- The banner about apps with accessibility access no longer asks whether you recognize them, since an app chooses its
  own name and malware often names itself after TalkBack or Google: it says none of them is part of Android and to
  turn off every one before you enter your seed. With technical details on, it shows their package names (board C8).
- The offline advice now reads Wi-Fi and Bluetooth too, which Android lets an app see without a permission: the start
  page says *Airplane mode is on* in green only when both are off as well, and otherwise names what's still on. Where
  words or a password are typed or shown, a red banner says so when the phone isn't offline (with **Hide**), as it
  did before the start page (board C5).
- Back up no longer leaves old data on the tag after the backup. Android writes only the backup itself, so the rest
  of the tag's memory kept whatever was there: the end of a longer, older backup, or anything another app wrote
  before, such as a seed in plain text, readable with an app that shows a tag's whole memory. On NFC Forum Type 2
  tags (NTAG, MIFARE Ultralight, and compatible chips from other makers), Back up now overwrites it with zeros, up to
  the end of the data area (never past the chip's end, even when its capability container claims more), and reads
  it back (*Clear old data* finishes it if the tag moved away); on other tags, *Backup done* says that old data may
  still be there.
- On Type 2 chips from makers other than NXP (sold as "NTAG213 compatible"), which Android doesn't offer as MIFARE
  Ultralight, the raw checks didn't run: a tag that a too-quick tap read as empty could be written or formatted
  without the overwrite question. They now use raw NFC-A commands, which work on any Type 2 chip.
- On an NTAG215 or 216 without NXP's Lock Control TLV, **Make tag read-only** left most of the data writable: Android
  wrote the lock bits for pages 16 on to the wrong page. And a **Make tag read-only** cut short (the tag moved away)
  couldn't be finished, while the app said the tag was unchanged, and then that it was already read-only. Both fixed
  by SeedTag making the tag read-only itself, above. A tag that moved away while being made read-only got "moved away
  too early", although part of it may already be read-only for good; it now says so.
- **Make tag read-only** on a tag this phone can't make read-only said so, but then kept waiting for another tag,
  which can't help. It now says so in a message and ends the scan.
- A tag that refuses writes (part of it read-only, say, though Android calls it writable) got "The tag moved away …
  what it held before may already be gone" on every tap, though nothing had changed. After a failed write SeedTag
  now reads the tag again: if it reads as before, it says the tag didn't take the write and nothing changed; if the
  write went through after all, it carries on. And a single read-back that doesn't match no longer calls the tag
  faulty: it's read once more first.
- A tag set up for NFC data but holding no NDEF message (left that way by another app or a write cut short) no longer
  gets "couldn't read the tag, try again" forever on Back up: SeedTag asks whether to prepare it (an empty message,
  three bytes where its data ends, read back), then you scan it again.
- A MIFARE Classic tag that holds data but that Android failed to read as NDEF on one tap is no longer called blank
  and formatted again without asking: its application directory is checked, and a formatted tag is "couldn't be
  read, try again".
- Typing the generated passphrase back from the written copy could be got around: the Password field's **Show**
  put it on screen while *Repeat password* was typed, and after **Show the passphrase again** (or a tap on the field) the next
  key quietly edited the passphrase, which then stopped counting as generated and no longer matched the written
  copy. Now a generated passphrase can't be edited and has no **Show**, **Show the passphrase again** clears *Repeat password*,
  and **Type my own password instead** (after asking) clears it for a password of your own.
- The password keyboard never offered some short BIP39 words, such as *draw*, *act* or *day*: they came after
  the suggestions that fit on screen, and a word typed out in full was left out. Now the shortest words come
  first and the typed word stays, so tapping it puts the space after it.
- Going back from the words to the word count showed the tabs again, and switching to another tab from there kept
  the typed seed words in memory, without asking. Leaving a task with words or a password now asks first and clears
  them.
- Leaving the app, or the idle timeout, didn't close *Make it read-only?*: whoever picked up the phone later could
  still confirm it. Clearing now closes every question.
- A backup that finished after you left the app (a call, the power button) was handled as if nothing had changed
  meanwhile: the result came back without its seed ID, and a failure that may have changed the tag ("part of what it
  held may already be gone") wasn't shown at all.
- *Still there?* replaced whatever message was open, and a late tag result could replace *Still there?* during its
  last minute, so everything was cleared without a warning on screen. It now sits on top: **Keep** brings back the
  message, and late results wait behind it.
- At a large font size, long seed words could lose their endings in the word grid (Back up, **Show the seed phrase
  on a tag**). The grid now puts two words to a row, or one, when the longest word wouldn't fit, and its cells grow
  with the font.
- With the largest font size, a dialog's text no longer gets cut off: it scrolls, with the same fade and ↓ button as
  a screen that goes on below.
- On a tablet or foldable with Android 16, which may rotate SeedTag despite its portrait lock, rotating while a
  generated passphrase was hidden for typing it back showed it again. Which password field is being typed now
  survives a rotation.
- While SeedTag is paused but still partly visible, under another app's window, its screen is hidden behind
  *SeedTag is in the background* if it holds words or a password.
- Dialogs (*Overwrite?*, *Make tag read-only?* and the rest) now hide other apps' overlays and filter obscured taps
  from their very first frame, on the dialog's own view as well as its root; before, it was done just after the
  dialog appeared.
- An unexpected error while encrypting or decrypting (a fault in the phone's own encryption, say) shows an error
  message instead of closing the app. An error that comes after the app has cleared everything is no longer shown
  over the empty screen.
- On a phone that lacks the NFC or accessibility Settings screen, *Turn on NFC* and the accessibility banner's link
  open the main Settings screen instead of closing the app.
- The beta notice (README, About page, the disclaimer before you start), the MIFARE Classic warning and the README's
  tag table named MIFARE Ultralight C as the tested tag. It was an NXP NTAG213, as a memory dump showed; no
  Ultralight C has been tested yet.
- `seedtag.py`: an installed package that fails (a broken install, or a future version that changed how it's called)
  no longer stops a recovery: the tool says so and goes on with the next one, down to its built-in code. Any other
  unexpected error ends with a one-line message suggesting `python3 -I -S seedtag.py decrypt --builtin`, not a
  traceback. It no longer relies on `from __future__ import annotations`, which a future Python may drop.

## [0.4.2] - 2026-11-13

### Changed
- The screen is blurred behind *Ready to scan*, the progress dialog (for
  example while encrypting) and both questions Back asks (*Leave SeedTag?*,
  *Clear the password?*), as behind *Still there?*; before Android 12 it's
  covered. All blur it a little less than *Still there?* did before.
- Releasing, `tools/release-tag.sh`: treats everything on GitHub as
  untrusted. It fetches only `main`, never tags, and starts the review at the
  newest release tag signed with your release key (others are listed and
  ignored). It runs only as `tools/release-tag.sh` committed at a release tag
  signed with that key. The build review covers everything except the app's
  source and docs, tests included. Commit text and diffs are shown with
  control characters removed or marked (`<CR>`, `<C1>`, `<bidi>`).
  Undiffable changes and `.gitattributes` filters are refused, and git runs
  without hooks. The first signed release uses `--bootstrap <tag or commit>`,
  confirmed from your own evidence (e.g. the commit recorded in the APK you
  signed).
- Releasing, `tools/sign-release.sh`: accepts only the tag `v<versionName>`
  at `HEAD`, signed with your release key (by fingerprint) with the message
  `SeedTag X.Y.Z`, and still the same tag on GitHub (`--no-remote-check` to
  skip, `--remote` for another remote). `tools/check-apk.sh` and
  `sign-release.sh` work with `shasum` where `sha256sum` is missing (macOS).
- Releasing, setup: the release clone uses its own allowed-signers file that
  lists only the release key, set in the clone, not globally (README,
  "Signing a release"). The README now says that the CI run page is the only
  link between your tag and the APK, and how to start again after a fresh
  clone. `RELEASING.md` is the step-by-step manual, from the version bump to
  the GitHub Release.

## [0.4.1] - 2026-11-12

### Changed
- Releasing: `tools/release-tag.sh`, run in the release clone on the host,
  checks the clone and the signing setup, shows what changed since the last
  release, and only after confirmation creates, verifies and pushes the
  signed tag. The README's "Signing a release" uses it.

## [0.4.0] - 2026-11-11

### Added
- When a screen goes on below what's visible, for example above the word
  keypad or the password keyboard, its bottom edge fades out and a small ↓
  button scrolls further; the top edge fades when there's more above.
- Back up, Verify and Restore warn when USB or wireless debugging is on, with
  a link to Developer options: a computer the phone was ever allowed to debug
  can silently replace SeedTag or turn on an accessibility service. Android
  shows these settings without any permission.

- `seedtag.py decrypt` and `verify` work without any package: when neither
  `cryptography` nor `argon2-cffi` is installed, they use a built-in Argon2id
  and AES-GCM written in plain Python (about a minute per password tried).
  So a copy of `seedtag.py` and any Python 3.8 or later are enough to
  recover a tag. `encrypt` still needs `cryptography`.

- The screen no longer times out while seed words, a password or restored
  words are on the phone, which wiped them mid-entry. Instead, after
  3 minutes without a touch SeedTag asks *Still there?*, and clears
  everything a minute later unless you tap **Keep**. While it asks, the
  screen behind it is blurred (covered before Android 12), so words left
  on screen aren't readable.

### Changed
- SeedTag now says it's beta software, in the README, on the About page and
  in the disclaimer shown before you start: it's still in development and
  has only been tested with MIFARE Ultralight C tags, so test any other tag
  before relying on it.
- Back no longer leaves the app with your input. On the Words and Password
  steps it does what the step's **Back** button does, and going back from
  the Password step asks before clearing a password (the on-screen **Back**
  too). Anywhere else, it asks before leaving while words, a password or
  restored words would be lost.
- CI also tests `seedtag.py` with the `cryptography` package (hash-pinned),
  the Argon2id implementation the README recommends, and the test vectors
  now cover 18- and 21-word phrases too.
- `tools/check-apk.sh` also fails a release APK that is debuggable or
  test-only, allows backups, or has an app component besides the three
  known ones; `make debug` checks with `--debug`.
- Releasing: `tools/sign-release.sh` now requires `--expect` (or an explicit
  `--no-expect`). It refuses to sign from a clone with uncommitted changes
  or whose `HEAD` isn't a `vX.Y.Z` tag that `git verify-tag` accepts (that
  check can be skipped with `--no-verify-tag`), and refuses an APK built from
  a different commit. The
  README's signing steps now sign from a fresh clone of a signed tag, after
  reviewing the diff since the last release, and `.devcontainer/README.md`
  explains how to take GitHub push access away from the container.
- A generated passphrase is now typed back from the written copy: *Repeat
  password* starts empty, and after **I've written it down** the passphrase
  is hidden while you type it, so a mistake in the copy is caught before the
  tag is written. Generating again (**Generate a different one**) asks first,
  since the old one may already be written down.
- Back up and the README say that only English BIP39 phrases are supported,
  and that a wallet's BIP39 passphrase (a "25th word") isn't stored and must
  be backed up separately; it isn't SeedTag's own password.
- Only the generated passphrase is rated *Strong*. A password you type
  yourself is shown as "≈N bits at most" and always needs a confirmation
  before writing, since SeedTag can't recognise a well-known phrase. The
  estimate also stopped over-crediting typed passwords: capitals and
  punctuation no longer hide BIP39 words, and a repeated word, token or
  pattern counts once (`correct horse battery staple` went from 86 to 43
  bits, `password password password` from 84 to 20). A seed word is also
  caught when it's joined to digits or punctuation (`legal1`).
- Holding ⌫ keeps deleting, on the password keyboard and the word keypad.
  On the keypad it stops at the start of the word being typed: words already
  entered are still removed one tap at a time, so holding the key can't wipe
  the phrase.
- *Go offline first* says plainly that using your everyday phone, if you
  don't have a spare one, carries a risk that restarting it and turning on
  airplane mode reduce but can't completely remove.
- *Read every screen carefully* now says to read everything before you
  actually do anything, not just before you tap.
- Bouncy Castle, used only for Argon2id, updated from 1.78.1 to 1.86. The
  key derivation is unchanged: the test vectors still match byte for byte.
- Back up and `seedtag.py encrypt` refuse a new password that starts or ends
  with a space, or has two spaces in a row. A written copy rarely shows them,
  and Verify and Restore can only forgive spaces that were *added* when typing,
  not ones that were part of the password when it was set, so such a backup
  could be impossible to open from the written copy.
- The password strength estimate no longer rates BIP39 words you choose
  yourself like randomly generated ones: they count about 6 bits each instead
  of 11, and words that follow each other in the list (abandon ability able…)
  count almost nothing. A phrase like the list's first six words used to pass
  as strong; it now asks for confirmation. The generated passphrase still
  counts 11 bits per word (≈77 bits).
- **Make tag read-only** no longer claims more than it does. It stops the
  backup from being overwritten or erased, but on NTAG21x and some Ultralight C
  tags it leaves the chip's password settings open, so someone holding the tag
  could still lock it against reading. The app and README now say so, and
  advise keeping the tag out of strangers' reach (a metal box or shielding
  sleeve) and keeping other copies.
- The README's *Using it safely* says to turn off USB and wireless debugging
  and revoke debugging authorizations on the phone used for real seeds, and
  not to use a development phone for them.

### Fixed
- A Verify or Restore result from before a new backup is cleared once the
  backup is written, instead of staying on its tab and comparing with the
  wrong backup. *Backup from this session* now only changes once a tag has
  really been written, not already when a write was started and then
  canceled or failed.
- A tag that can't be read properly is no longer taken for an empty one. If
  every read of an NTAG or MIFARE Ultralight tag finds no message, the app
  checks the tag's raw data before writing to it without asking, and asks
  you to hold it still and try again if a message is there after all.
- Switching NFC off and back on from the quick-settings panel while SeedTag
  is open turns its tag reader on again.
- A write or lock that finishes after you've started another scan no longer
  closes that scan's prompt while leaving it waiting for a tag. Canceling
  while a blank tag is being written no longer brings the scan prompt back by
  itself: the app says the backup was written but not checked. A quick double
  tap on **Encrypt & write tag** can't start two encryptions at once.
- The banner naming apps with accessibility access now also updates while
  SeedTag is open, for example when a service is switched on over adb, not
  only when you come back to the app.
- **Make tag read-only** on a tag that was already read-only no longer says
  it's "now permanently read-only": SeedTag changed nothing and can't tell
  whether it's permanent, and now says so. On a tag Android can't lock, the
  message says it's usually only possible for Type 1 and 2 tags (NTAG,
  Ultralight); the README says the same.
- Older and low-RAM phones are less likely to run out of memory during
  Argon2id, which needs 64 MiB at once: the app now asks Android for a larger
  heap (no permission involved).
- The app and `seedtag.py` now agree on every password edge case: both use
  the same explicit list of whitespace (the app missed U+0085), and the app
  lower-cases letters outside the Basic Multilingual Plane too. Neither can
  be typed on the app's keyboard. A password with a broken character gives a
  clear error instead of an unexpected one.
- A backup written by a future SeedTag version (a newer format) is
  recognised as a backup: the tag check says so, and overwriting it warns
  that it destroys a backup, not just "other data". Verify and Restore say
  the tag was written by a newer version and to update the app, instead of
  "Unsupported tag format version"; `seedtag.py` says the same.
- `seedtag.py` says what to install when the `cryptography` package is
  missing, instead of stopping with a traceback, and checks this before the
  slow key derivation. It now runs on Python 3.8 and later (it needed 3.10).
- The Done screen and the README advise keeping a copy of `seedtag.py` with
  the written password, so a tag can be recovered even if SeedTag and its
  website are gone.
- A Type 5 tag (ICODE, ST25TV) that already holds data is no longer
  formatted, wiping it without asking, when a too-quick tap made Android miss
  its data: as with NTAG and Ultralight tags, the app asks you to hold it again.
- On Android 10 and 11, where other apps' overlays can't be hidden, taps are
  also ignored while another app's window covers any part of SeedTag's (with
  the red banner), not only when the tap itself lands under it. An overlay
  could otherwise hide the warning of *Overwrite* or *Lock forever* while
  leaving its button clear.
- The letters of the seed word being typed are no longer kept as text: they
  live in a char array that's zeroed like the passwords, since four letters
  identify any BIP39 word. While the words are hidden (the default), the
  letters being typed are shown as dots too; the suggestions still show the
  matching words.
- `seedtag.py` falls back to `argon2-cffi` also when `cryptography` is
  recent enough but was built without Argon2id (OpenSSL older than 3.2),
  instead of stopping with a traceback. If neither is available, it says what
  to install. It now prints which Argon2id implementation it used.
- An unexpected error from the phone's NFC stack no longer leaves the scan
  window open and ignoring every tap: it's shown like any other tag error, and
  tapping again retries. Running out of memory during Argon2id (on phones with
  little RAM) now shows a message instead of closing the app.
- **Overwrite** only applies to the tag you were asked about. Before, once
  you'd confirmed, the next tag held to the phone was overwritten without
  asking, even a different one (another backup, say) after a failed tap. Now
  any other tag, or the same tag with different content, is asked about again.
- If the tag moves away while it's being overwritten, the app now says that
  its old content may already be gone, instead of only "moved away too early".

## [0.3.0] - 2026-11-09

### Added
- The About page says SeedTag is free, open-source software, links to its
  source code on GitHub, and links to a page where you can donate if you've
  found it useful. Links open in the browser, only when tapped; SeedTag itself
  still has no network access.
- Back up, Verify and Restore advise going offline before you start: safest
  is a spare phone that's never online; otherwise restart the phone, turn on
  airplane mode with Wi-Fi and Bluetooth off, and restart it again before it
  goes back online. The card says whether airplane mode is on (Android shows
  that without any permission; Wi-Fi and Bluetooth can't be checked without
  one). The README has a new *Using it safely* section.
- Back up starts by checking the tag, before anything is typed: hold it to the
  phone and the app says whether it works, whether it's read-only, blank or
  already holds data (a SeedTag backup or something else), and how long a
  backup it has room for. Nothing is written. Word counts the tag can't hold
  are grayed out, and **Use another tag** goes back to the check.
- **Find NFC spot** says how long a backup a tag has room for (for example "137
  bytes: room for a backup of any length"), or that it's too small for any.
- Verify, Restore and `seedtag.py` forgive the most common typing mistakes:
  if the password is wrong, it's tried again without extra spaces (leading,
  trailing or doubled), then also in lower case. If that's what matched, the
  app says so, so you can correct your written copy. Each retry takes another
  few seconds, only when the password didn't match.
- A warning when choosing the password, and in the README: if the password is
  lost, the seed can't be restored from the tag by anyone, not by the app,
  `seedtag.py` or the developer.
- Back up, Verify and Restore start with a warning to read every instruction
  on screen carefully, since some steps can't be undone.
- Back up, Verify and Restore say up front to have the NFC tag ready, and how
  to hold it: flat against the back of the phone, over its NFC spot, still
  until the app is done. The scan window repeats it.
- Haptic feedback: every key on the app's keypad and keyboard gives a light
  tap, and the phone vibrates when a tag is handled: a confirmation when a
  backup is written and checked, a tag decrypts or gets locked, and a
  "rejected" buzz when a tag can't be read or a step fails. It follows the
  phone's touch-feedback setting and needs no extra permission.
- Verify explains itself on screen: what it checks, to type the password from
  the written copy rather than from memory, when to do it (after every backup,
  before locking, then about once a year), and afterwards what the result and
  the fingerprint mean.
- An **About** page, from the top bar: the version, privacy (offline, no
  network permission, nothing stored), the protections on the phone, the
  encryption and `seedtag.py`, and the license.
- **Find NFC spot** in the top bar opens a finder for the phone's NFC antenna:
  slide a tag or any contactless card over the back of the phone until it
  vibrates and says *Tag detected*. It also says whether SeedTag can use that
  tag (NDEF and its size, blank, or read-only), with tips on where the spot
  usually is and what blocks it. Nothing is written to the tag and its
  contents aren't read.
- A disclaimer before the seed is entered, on the About page and in the
  README: SeedTag comes without any warranty, its developer isn't responsible
  for any loss or damage, and users must make sure themselves that the phone
  has no malware, since the app can't cover every possible attack.
- Protection from accessibility services, which can read the screen and see
  every tap. On Android 14 and later, SeedTag hides its screen and dialogs
  from every accessibility service that isn't an accessibility tool; screen
  readers such as TalkBack keep working. On every version, a red banner names
  the installed apps with accessibility access, with a shortcut to Settings ›
  Accessibility.

### Changed
- A new, calmer look. One fixed palette in dark and light (ink surfaces, a
  single amber accent) instead of wallpaper colors, so warnings look the same
  on every phone: red only for what is risky or permanent, green only for a
  good result. Each step shows *Step N of M* with a progress bar, and its main
  button stays at the bottom of the screen. The safety advice before Back up,
  Verify and Restore is one *Before you start* checklist with a short line per
  item and **Learn more** for the details, instead of a stack of cards. Back
  up, Verify and Restore are a segmented switch, hidden while words or a
  password are being typed. Results start with one clear status mark and a
  short list of facts (fingerprint, match with the backup just written). The
  tag check lists the tag's room, state and contents, and word counts are
  tiles. Passwords have a strength bar. **Make tag read-only** is the only
  red-outlined button. The top bar shows the app icon, and About opens from
  its ⓘ. The NFC spot finder and the scan window pulse while they wait for a
  tag, and every screen scrolls back to the top when a prompt closes.
- Copy-edited every text in the app: clearer phrasing, fixed punctuation, US
  spelling, and dashes instead of chains of colons.
- *Before you start* says to hold the tag to the phone only when the app asks,
  not the whole time: the app only reads or writes it while it's held over
  the NFC spot. It also says that everything typed or decrypted is deleted
  when you close or leave the app. *Read every screen carefully* comes first
  and asks you to open every **Learn more**.
- The NFC spot finder is now **Find NFC spot** in the top bar (*Where to hold
  the tag*), and **Check your tag** in Back up links to it. Its first step
  checks that NFC is on; the tips explain that small tags and rings have an
  NFC symbol to put right against the spot. When it detects a tag, the phone
  gives two firm, longer pulses, easy to feel through the hand holding it.
  This adds the `VIBRATE` permission, granted at install without a prompt: it
  only runs the vibration motor and gives no access to anything.
- **Check your tag** explains what the scan is for: to inspect the tag before
  anything is typed, with nothing written.
- The generated passphrase comes with a reminder to label it "SeedTag
  password": it's made of the same words as a seed phrase, so an unlabeled
  copy is easy to mistake for one.
- README: what the fingerprint does and doesn't reveal, and not to keep it
  next to a partly readable copy of the seed.
- Warnings stand out from the rest of the screen: a red card with a red
  border, ⚠ and a bold title (the password warning, seed words in the
  password, private-only Restore, "not finished yet" after a backup, another
  app covering SeedTag). Dialogs that confirm something risky or permanent
  (overwrite, weak password, lock) and error messages have a red ⚠ icon, and
  the risky choice is in red.
- Verify and Restore are now two steps, like Back up: first the password and
  Scan tag, then the result on a screen of its own, without the password field
  and keyboard. **Verify another tag** and **Restore another tag** start again
  with an empty password, and each tab only shows its own result. The password
  field stays in view above the keyboard while typing.
- New app icon: a key-fob NFC tag with a ₿ on a dark background, plus a
  single-color version for themed icons on Android 13+. The app's window
  background matches the new icon's.
- Building: the release signing key no longer lives in the dev container.
  `make build` makes an unsigned `seedtag-unsigned.apk`, which `tools/sign-
  release.sh` signs on the machine that holds the key, refusing any
  certificate but the release one. `make build-test` signs the release build
  with the debug key for testing, and every build prints the APK's SHA-256.
  The README has the steps and the release certificate's SHA-256.
- Building: every download is now checked against a pinned checksum: the
  Gradle wrapper and distribution, every dependency (Gradle dependency
  verification, cross-checked against the repositories with `make deps-
  metadata`), and in the dev container the base image (by digest) and the
  Android command-line tools. `tools/sign-release.sh` also writes
  `seedtag.apk.sha256` to publish with a release.

### Fixed
- A blank tag's size is checked before it's formatted, from its chip's
  memory (MIFARE Ultralight, Ultralight C, EV1 and AES, NTAG203 and
  NTAG21x), so a backup that doesn't fit is refused with nothing written. If
  formatting fails anyway, the error says the tag may be too small.
- "Tag too small" now says how many bytes the backup needs and the tag has,
  how many words the tag can hold, and to use a bigger tag.
- Passwords are no longer kept in memory as text. They live in one buffer
  that the app's keyboard edits in place and that's zeroed after use, so
  typing no longer leaves a copy of the password behind for every key, and
  the strength check no longer copies it either. Only **Show** (and the
  generated passphrase on screen) puts it on screen as text.

## [0.2.0] - 2026-11-07

### Changed
- Passwords are typed on the app's own keyboard (letters, digits, all ASCII
  symbols, common accented Latin letters), with BIP39 word suggestions. The
  app has no text fields any more, so the system keyboard, or any other
  keyboard app, never opens and never sees a password. A password with other
  characters can still be decrypted with `seedtag.py`.
- The word-entry keypad stays fixed at the bottom of the screen. Only the
  word list above it scrolls, and it follows the word being typed.
- The app runs full screen: the status and navigation bars are hidden and
  can be brought back briefly with a swipe from the edge.
- **Make tag read-only** is now a red button, so it stands out as the one
  permanent action, and it's only offered on Verify after a successful
  decrypt, no longer right after writing.

### Added
- Back up starts by asking how many words the phrase has (12, 15, 18, 21
  or 24). The keypad stops at that count, and **Next** is enabled once
  exactly that many words are entered and the checksum is valid.
- **Hide entered words**, on by default: words already entered are shown as
  dots, only the word being typed is visible. Leaving the app turns it back on.
- A password estimated below 60 bits, or one that uses words of the seed
  phrase, needs a confirmation before the tag is written. The estimate now
  counts repeated words once, gives words from the seed no credit, and treats
  repeats and runs (`aaa`, `123`) as weak. Generated passphrases never repeat
  a word or use one from the seed.
- Verify and Restore compare the fingerprint with the backup just written
  and say whether it's the same seed, with a warning if it isn't.

### Fixed
- Before writing, the app decrypts the encrypted backup once more, with a
  second key derivation, and writes nothing if that fails. A fault on the
  phone can no longer produce a tag that can't be decrypted. Encrypting takes
  about twice as long.
- Other apps can no longer draw over SeedTag to pose as its keypad or hide
  what a button does. On Android 12+ their overlays are hidden while SeedTag
  is on screen. On every version, a tap that comes through another app's
  window is ignored and a red banner says so. This adds the
  `HIDE_OVERLAY_WINDOWS` permission, which is granted at install without a
  prompt and gives no access to anything.
- The README has a new **Warnings** section on what other apps on the phone
  can still do: overlays on Android 8–11, accessibility services, fake apps.
- Another app can no longer slip its own screen into SeedTag's task (task
  hijacking, possible on Android 8 and 9) to pose as SeedTag.
- A tag that moved away too soon could read as empty. Before writing, the app
  now reads the tag twice and checks what Android read at discovery, so a
  failed read can't skip the overwrite confirmation. It also never formats a
  tag that is already NDEF-formatted.
- A failed read-back after writing asks for another tap to check the tag
  instead of calling it faulty. Verify, Restore and Lock say the tag couldn't
  be read instead of "empty" or "not the tag you verified".

## [0.1.1] - 2026-11-05

### Fixed
- **Make tag read-only** now only locks the tag that was last written or
  verified; any other tag is left unchanged.
- Writing to a blank, unformatted tag no longer reports a failure and then
  asks to overwrite its own backup. It now asks for a second tap and reads the
  tag back.
- Canceling a scan, or leaving the app while a tag was being read, no longer
  brings the scan prompt or an error back afterwards.
- Leaving the app while Argon2 is still running no longer puts the decrypted
  words back on screen.
- `seedtag.py` reports a mistyped word by position instead of echoing it, and
  its self-check after `encrypt` also runs under `python -O`.
- `check-apk.sh` also rejects `uses-permission-sdk-23` entries, and only
  allows this app's own receiver permission.

## [0.1.0] - 2026-11-03

### Added
- Back up a 12–24 word BIP39 seed phrase to an NFC tag, encrypted with a
  password (Argon2id + AES-256-GCM, format v1). Words are entered with the
  app's own keypad and checked against the wordlist and checksum.
- Optional generated 7-word passphrase, with a strength hint for typed passwords.
- Every write is read back and compared; a tag that already holds data is only
  overwritten after confirmation.
- Verify (✓ and a fingerprint, words stay hidden) and Restore (shows the words).
- Make the tag permanently read-only, behind a confirmation.
- No network permission, screenshots blocked, no backups; everything typed or
  decrypted is wiped when the app leaves the foreground.
- `tools/seedtag.py`: encrypt, decrypt and verify on a computer, byte-compatible
  with the app.
