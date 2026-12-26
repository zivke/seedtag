# SeedTag

Free, open-source, offline Android app that stores a **password-encrypted BIP39 seed phrase on an NFC tag**, plus a
single-file Python tool to recover the seed phrase on any computer. Source: <https://github.com/zivke/seedtag>.

- Encrypts the raw seed entropy (not the words) → 77 bytes for 24 words, fits a 137-byte NTAG213.
- Argon2id (64 MiB) + AES-256-GCM. Documented, versioned format.
- **No `INTERNET` permission.** Screenshots blocked, no backups, no clipboard, nothing handed to autofill or
  content capture. No library starts by itself: the app declares only its own screen.
- **Other apps' overlays are hidden** (Android 12+), and taps that come through another app's window are ignored.
- **No system keyboard.** Seed words and passwords are typed on the app's own keyboards, so no keyboard app ever sees
  your words or password.
- Before the first backup of a run, SeedTag checks its Argon2id and AES-GCM against a known answer (a fixed test
  backup, which must come out exactly as `seedtag.py` makes it), and refuses to write if the two don't match. SeedTag
  decrypts every encrypted backup once before writing, and reads back and compares every write before reporting
  success.

> **Beta.** SeedTag is still in development. SeedTag has been tested only with NXP NTAG21x tags (NTAG213 and NTAG215),
> on a few phones; other tags (MIFARE Ultralight C, NTAG216, Type 4, Type 5 and others) haven't been tried yet, and
> may not behave as described here. Before relying on a tag, back up to the tag, then check the tag and show the words
> once, ideally also decrypt the backup with [`seedtag.py`](#recovering-on-a-computer), and always keep another copy
> of your seed phrase. See [Choosing a tag](#choosing-a-tag) for what's known.

## Project layout

```
core/          pure Kotlin/JVM: BIP39, SeedBox (crypto), tests
app/           Android app (Jetpack Compose), NFC reader mode
tools/         seedtag.py (desktop encrypt / decrypt / verify), its tests, check-apk.sh,
               release-tag.sh and sign-release.sh (run on the host)
art/           app icon source (SVG) and the 512 px store icon
.devcontainer/ JDK, Android SDK, adb and Claude Code in a container
reports/       reviews and the manual test plan
RELEASING.md   how to make a release, step by step
```

## Build & install

The easiest route is the devcontainer: open the folder in VS Code and *Reopen in Container*. See
[.devcontainer/README.md](.devcontainer/README.md) for connecting the phone. Outside the devcontainer you need JDK
17+, the Android SDK (`ANDROID_HOME`), Python 3 with `cryptography`, and a phone with NFC running Android 8+.

```bash
make test                         # crypto core (JUnit) + seedtag.py, same test vectors
make debug                        # seedtag-debug.apk, Android debug key
make build                        # seedtag-unsigned.apk: release (R8), not signed
make build-test                   # the release build signed with the debug key, for testing
make connect DEVICE_IP=<phone ip> # adb over Wi-Fi
make run-debug                    # install the debug APK and open it
make format                       # format the Kotlin, shell and Python code
make check                        # linters, tests and the other checks
make help                         # all targets
```

Develop and test on a phone you'll never enter a real seed on: a phone with adb access can have its apps replaced
without notice (see [Using it safely](#using-it-safely)).

Every build ends with `tools/check-apk.sh`. The script verifies the signature, prints the APK's SHA-256, and **fails
the build if the APK requests any permission other than NFC, `HIDE_OVERLAY_WINDOWS` and `VIBRATE`**, so a library
can't quietly add network access. `check-apk.sh` also fails a release APK that is debuggable or test-only, allows
backups, or declares any component besides SeedTag's activity, or a component factory: no library code may start by
itself. A library that adds such a component fails the build until someone has looked at the library (and removed in
the manifest, or added to the script). The same goes for shared libraries the system would load into the app: only
`androidx.window`'s two optional ones, which Compose uses to ask the phone's own window extensions about folds (both
are part of the system image, and only some phones have either). `--debug` (for `make debug`) allows what debug builds
have: debuggable. `check-apk.sh` also fails on an Application class, a second process or a shared user ID, any intent
filter but the launcher's, a `<queries>` element, a declared permission other than androidx's own signature one, a
minSdk below 26 or a targetSdk below 36, cleartext traffic or a network security config, missing data-extraction
rules, and native libraries other than the four known `libandroidx.graphics.path.so`. `make check-workflows` also
allows only push, manual and pull-request triggers, read-only permissions, GitHub's Ubuntu runners and no `container`
or `services`; and before every Gradle build, `tools/check-deps.py --config` makes sure
`gradle/verification-metadata.xml`'s `<configuration>` block trusts nothing new. (`HIDE_OVERLAY_WINDOWS` and `VIBRATE`
are granted at install without a prompt and give no access to anything: one only lets SeedTag hide other apps'
overlays, the other only runs the vibration motor.)

### Signing a release

The release key is kept out of the dev container, so nothing that runs there (build scripts, dependencies, an AI
agent) can read the key and sign a fake update. Releases are tagged and signed in a **separate clone on the host**,
one the container never sees: the container can write to everything in the mounted project folder, `.git/` included,
and git on the host runs hooks and some settings from there (`.git/hooks/*`, `core.fsmonitor`, `gpg.ssh.program`, …).
Never run git in the mounted folder from a host terminal, and never tag or sign there.

| Where | What |
|---|---|
| Dev container | Work, commit, `make build`. Push `main` with VS Code's Source Control (in a container window it runs in the container, with your forwarded credentials). No tags. |
| Release clone on the host (`~/seedtag-release`) | Review, signed tag, `sign-release.sh`, all through the scripts. Cloned once; after that, `release-tag.sh` fetches `main` itself, so never `git pull` or check out `main` there (the first signed release is the one exception, see `RELEASING.md`). Never opened in a container. |

**The steps, with every command, are in [RELEASING.md](RELEASING.md)**:
- setting up the host once (tools, the release keystore, a tag-signing key that is never loaded into an SSH agent,
  an allowed-signers file listing only that key, the release clone);
- then, for each release, the release commit in the container, a CI run of `main`, `tools/release-tag.sh`, the
  tag's CI run, `tools/sign-release.sh`, a test of the signed APK, and publishing.

What follows is what the scripts check, and why.

Both scripts take `--remote <name>` if the GitHub remote isn't `origin`.

**The run page is the only link between your tag and the APK.** The APK and the SHA-256 for `--expect` come from
the same CI run, and the commit recorded in the APK is written by that build, so no script can tell a run of your
tag from one the container started on other code. Before downloading, check GitHub's own run header (not the summary,
which the build writes): *Triggered via push*, and the full address of its commit, all 40 characters, which
`sign-release.sh --run-commit` compares with your tag. If there are several runs for the tag, or none, or a self-hosted runner in the settings, stop: a missing
run proves nothing ([RELEASING.md](RELEASING.md), section 4). For more than that, build the tag yourself in a fresh
clone on another machine and pass that hash to `--expect` instead.

**After any fresh clone** of the release clone (a new machine, a deleted folder), the clone is on `main`, which the
container can write. Before running anything in `tools/`, check out the last release by hand: `git verify-tag vX.Y.Z
&& git checkout vX.Y.Z`. That's safe because the allowed-signers file lists only your release key. The check inside
`release-tag.sh` only stops an honest copy from running unreviewed; a tampered copy wouldn't contain the check.

The release clone stays checked out at the last release tag, so the copy of `release-tag.sh` that runs is one you
reviewed: the script refuses to run unless `HEAD` is a `vX.Y.Z` tag signed with your key, and a new version of the
script shows up in the review instead. **The first signed release** has no such tag yet (and `v0.3.0` has no
`release-tag.sh`), so stay on the commit the fresh clone gave you: read the script as checked out there, then run
`tools/release-tag.sh --bootstrap vPREVIOUS --commit <release commit>` (the last, unsigned release tag, e.g. `v0.3.0`,
and the full SHA of the "Release X.Y.Z" commit). That tag came from GitHub, so the script asks you to confirm the
tag's commit from evidence the container couldn't change, by typing the commit's first 12 characters: the APK of that
release you signed or installed (`apksigner verify --print-certs` shows your certificate's digest, and `unzip -p <apk>
META-INF/version-control-info.textproto` the commit the APK was built from), or your own notes. If the APK was built
from a later commit than the tag, pass that commit instead: `--bootstrap <its full 40-character SHA>`. The review then
starts where the release really was. RELEASING.md has this for 0.4.2, where it applies.

Everything on GitHub counts as untrusted, since the container can push as you. So the script fetches only `main`,
never tags, names every ref in full (a tag called `origin/main` can't stand in for the branch), runs git without
hooks, and shows commit messages and diffs with control characters removed or marked (`<CR>`, `<C1>`, `<bidi>`,
`<inv>` for zero-width and other invisible characters), so such characters can't redraw the terminal or hide code
behind a carriage return; the script lists the files whose added lines contain any. The script refuses in a container,
in a clone with uncommitted changes, with a signing key that's loaded in the SSH agent, with an allowed-signers file
that lists any other key, with either file inside the clone or a symlink, and for a commit that isn't on
`origin/main`, whose version isn't newer than the previous release or whose tag exists already, whose changelog has no
section for its version, whose `versionCode` didn't go up, whose parent already has its version (a commit after the
release commit), that contains a submodule (its content can't be reviewed), or whose `.gitattributes` sets a filter (a
program checkout would run) or a bare `diff` attribute (it would show a binary file as text in the next review). The
script also refuses to run any file but `tools/release-tag.sh` exactly as committed at the clone's `HEAD`. The
previous release, where the review starts, is the newest `vX.Y.Z` tag in the commit's history **signed with your key**
(with the message `SeedTag X.Y.Z`); any other tag is listed and ignored, so a tag pushed from the container can't
shorten the review.

Then the script shows the commits since the previous release, the changelog section, the diff of everything except the
app's source code and docs (what builds, checks, signs and configures the release: `tools/`, `.github/`, Gradle files
and wrapper, the manifest and resources, the tests, which CI runs in the same tree before building, `.devcontainer/`,
`.gitattributes`, …), each on request in your pager, and the whole diff. The script refuses binary (undiffable)
changes except `art/*.png` and the Gradle wrapper jar, and a diff with NUL bytes (a binary file shown as text). A
changed wrapper jar is code that runs in CI and no diff shows it, so you paste its "Wrapper JAR Checksum" from
[gradle.org/release-checksums](https://gradle.org/release-checksums/), looked up in your browser. The same for a
changed `gradle-wrapper.properties`, which picks the Gradle that CI downloads and runs: its URL must be a release on
`services.gradle.org`, and you paste that release's ZIP checksum. A changed `verification-metadata.xml` gets a
warning. The script also warns about bidirectional-text and invisible characters, and shows the added lines (outside
`*.md`) with Greek, Cyrillic or other letters that look like Latin ones, where a lookalike could make one name pass
for another. If you skipped a view, the script says which and you type `reviewed` to go on. Only after you type the
tag name does the script run `git tag -s`; the script deletes the tag again unless the tag verifies with your signing
key. Pushing (the tag only) is a separate confirmation. `--dry-run` stops before the tag. By hand, the review amounts
to `git fetch --no-tags origin main`, `git log` and `git diff vPREVIOUS <commit>`, `git tag -s`, `git verify-tag` and
`git push origin refs/tags/vX.Y.Z`.

Review against the previous release tag, not the previous fetch, so nothing slips through in between. Then install
`seedtag.apk` over the previous release (`adb install -r`, or `make run` after copying it into the container), and
publish `seedtag.apk` with `seedtag.apk.sha256`. Don't run `make build` in the release clone: CI builds, and the clone
only reviews, tags and signs, so the only code of the repository that runs there is `sign-release.sh` and
`check-apk.sh`, both in the reviewed diff.

`sign-release.sh` checks everything before the key is used, and refuses to sign if:
- the unsigned APK doesn't have the SHA-256 given with `--expect` (the CI run's, or that of your own independent
  build). That's required: `--no-expect` skips the comparison, with a warning;
- the clone has uncommitted changes, so an edited script in a shared working tree can't run next to your key;
- `HEAD` isn't exactly the tag `v<versionName>`, or that tag isn't signed with the key in the clone's
  `user.signingkey`, compared by fingerprint, with the message `SeedTag X.Y.Z` (`--no-verify-tag` skips that
  check, with a warning);
- the tag on `origin` isn't this same tag right now, so CI may have built something else (`--no-remote-check`
  skips that, with a warning, e.g. offline). A tag moved, built and moved back passes this; only the run page shows
  that;
- the CI run's commit, given with `--run-commit`, isn't this repository's commit at the tag. Without it, there's a
  warning: leave it out only for an APK you built yourself;
- the APK records a different commit (`META-INF/version-control-info.textproto`);
- the APK asks for any other permission, or fails the manifest checks (`check-apk.sh`).

Then `sign-release.sh` signs, and deletes the result unless it carries the release certificate:

```
SHA-256 29370bf9dc6a272f18b3fbac01837c262bcec4035de162dad4fc5175291ae82c   (tools/release-cert.sha256)
```

That's also the digest to compare when you install an APK from elsewhere
(`python3 -I -S seedtag.py apk-cert seedtag.apk`, or `apksigner verify --print-certs seedtag.apk`).

What each step protects against:

- **Signing outside protects the key, not the build.** If the container were compromised, its APK could be tampered
  with, and the permission check wouldn't notice a weakened encryption. So the APK you sign is CI's, not the
  container's, and `--expect` makes sure the APK is the exact file that run built; the run page makes sure that run
  built your tag. A hash from your own build on another machine checks CI too.
- **The build proves nothing about the source.** CI builds whatever commit the tag points at, and the container can
  push to GitHub as you (VS Code forwards your credentials; that's how VS Code's push button works). So **review the
  diff since the last release** in the release clone before tagging. That review is the only defence for the source
  itself. A commit the container pushed on its own shows up there; a rewritten `main` makes `release-tag.sh` stop and
  ask.
- **The signed tag** says which commit you reviewed. Since the signing key is outside the agent and the only key in
  the release clone's allowed-signers file, the container can't make a signed tag: CI would build a `v*` tag pushed by
  the container, but `release-tag.sh` ignores such a tag and `sign-release.sh` refuses to sign that build. CI runs
  aren't signed, so check that the run you take the SHA-256 from is the push of your tag at the commit you tagged.
- **The separate clone** keeps the container's `.git` (hooks, config) away from the git that signs, and makes the
  script that runs next to your release key the one in the reviewed tag.

Keep a backup of the key: without the key no update can ever be installed over the app.

When you publish a release, publish `seedtag.apk.sha256` (written by `sign-release.sh`) and the certificate digest
above too, so others can check the download.

### Build integrity

Everything the build downloads is checked against a pinned checksum, so a tampered download fails the build:

- **Gradle:** `make` checks the wrapper jar against `gradle/wrapper/gradle-wrapper.jar.sha256` (the official wrapper
  jar of Gradle 8.14) before every Gradle run; the wrapper downloads the Gradle version set in
  `gradle-wrapper.properties` (9.9.1) and checks the download against `distributionSha256Sum`.
- **Dependencies:** Gradle checks every library and plugin file against `gradle/verification-metadata.xml`. After
  adding or updating a dependency, run `make deps-metadata`: the target downloads everything again into an empty,
  temporary Gradle home (and so records every file a fresh machine like CI fetches, not just what's missing from the
  local cache), records the new checksums and then cross-checks all of them against what Maven Central, Google's Maven
  repository and the Gradle Plugin Portal publish (`tools/check-deps.py`, also `make check-deps`), so a bad download
  isn't simply trusted. Review the diff of the XML before committing. Source and javadoc jars, which only the IDE
  downloads to show library code, aren't checked: those jars are never compiled into the app.
- **Dev container:** the base image is pinned by digest, and the Android command-line tools zip is checked against
  the SHA-256 Google publishes; `sdkmanager` checks the SDK packages itself, and the two SDK files the compiler
  reads (`android.jar`, `core-lambda-stubs.jar`) are checked against SHA-256s in the Dockerfile. So are the formatters
  and linters (ktlint in the Dockerfile, the others in `.devcontainer/lint-tools.txt`), which only the dev container
  and the test workflow have: the release build runs in an image without them.

- **Independent build:** the release build is reproducible: two clones of the same commit build byte-identical
  unsigned APKs, wherever checked out, as long as both are built in the dev container's image (Linux, with Docker):
  the image's JDK, Android SDK and pinned aapt2 are part of what makes the bytes. `.gitattributes` keeps line endings
  LF on every checkout, and the libraries' `.so` files are packaged unstripped, so an NDK on the building machine
  changes nothing. The GitHub Actions workflow (`.github/workflows/build.yml`) runs `make test build` for every pushed
  `v*` tag, or when started by hand (the Actions tab's "Run workflow", or
  `gh workflow run build.yml --ref <branch-or-tag>`), in an image built from the same `.devcontainer/Dockerfile`
  (without the formatters and linters), and shows the APK's SHA-256 in the run's summary (the APK is attached too).
  Pass that hash to `sign-release.sh --expect`. A second workflow, `.github/workflows/test.yml`, runs only the linters
  and tests (`make lint`, `make test`, `make test-cross`, and `seedtag.py` with the `cryptography` package, on the
  runner's Python and on the newest Python there) for every branch push that changes more than Markdown files or
  `reports/` (`SAFETY-LEVELS.md` counts, since a test reads it), and once a week on `main`, so a pinned download that
  stops matching shows up before a release needs the download; `test.yml` builds nothing and uploads nothing. Both
  workflows' actions are pinned by commit SHA, which `make check-workflows` (part of `make check`) enforces.
  `make check-workflows` can't tell offline whether a SHA is the release named in its comment, so check that when
  updating an action: `git ls-remote https://github.com/actions/checkout refs/tags/v7.0.1` must print the pinned SHA
  (for an annotated tag, the `^{}` line). Both current pins were checked this way on 2026-11-11. You can also run
  `make build` in a fresh `git clone` on another machine. Build from a real clone, not a `git worktree` or a source
  archive: the APK records the commit (`META-INF/version-control-info.textproto`), and without a `.git` directory that
  file differs. The image's Ubuntu packages (the JDK among them) aren't pinned, so a JDK update between two image
  builds could in principle change the output; if the hashes differ, unzip both APKs and `diff -r` them to see why
  before signing anything.

Not pinned: Claude Code's installer (`curl | bash` from claude.ai in `post-create.sh`) and Ubuntu's packages
(signed by Ubuntu's apt keys). Neither is part of the app, and the release key isn't in the container.

## Using it safely

Your phone doesn't allow SeedTag to use the internet. Other apps on the phone can, and malware could send out what you
type or see in SeedTag. That matters for **Back up my seed phrase** (the seed is typed in), **Show the seed phrase on
a tag** (the seed is on screen) and **Check a tag** too: **Check a tag** never shows the words, but you type the
password, and the password plus the tag is the seed. SeedTag also never opens by itself. Open SeedTag first, then hold
the tag to the phone. If SeedTag ever opens by itself, **do not use it**: any installed app may ask to open for a
tag's text, and a fake app that looks like SeedTag could catch your password. From safest down:

1. **A spare phone that's never online**, used only for SeedTag: factory-reset the phone and never connect the phone
   to Wi-Fi or mobile data. Copy the APK over by USB or SD card and check the APK's SHA-256 first. An old phone is
   fine, though Android 12+ hides other apps' overlays and Android 14+ shuts out accessibility services (see
   [Warnings](#warnings-other-apps-on-the-phone)). Factory-reset the phone again before you give the phone away.
2. **Your everyday phone, offline**, if you don't have a spare phone. An everyday phone carries a risk that the
   following reduces, but can't completely remove:
   - restart the phone before you start;
   - turn on airplane mode, and check that Wi-Fi and Bluetooth are off too: both can be switched back on in airplane
     mode. NFC normally stays on; if the app says NFC is off, switch NFC back on;
   - when you're done, tap **Close SeedTag** (✕, top right) and **restart the phone before going back online**. Some
     malware doesn't survive a restart, and loses whatever it caught before sending anything.

   This stops anything that sends data live, such as remote-control malware, and malware that doesn't survive a
   restart. Going offline doesn't stop malware that survives the restart and uploads later: only a phone that's never
   online does.
3. **Always:** a private room with no cameras, and a phone you have no reason to distrust.
4. **No debugging on that phone.** Turn off USB debugging and wireless debugging (*Settings › System › Developer
   options*, the path varies by phone), and tap *Revoke USB debugging authorizations*. Anything with adb access to the
   phone, such as a computer or dev container the phone was ever paired with, can silently swap SeedTag for a
   look-alike (SeedTag keeps no data, so you wouldn't notice), read everything on the screen as text on any Android
   version (the words included: blocking screenshots doesn't stop that), tap for you, or turn on an accessibility
   service. On Android 11 and older, adb access can also mirror the screen, SeedTag's included: what stops screenshots
   doesn't stop a mirror made with adb's permissions there (the mirroring tool scrcpy works that way). Don't enter a
   real seed on a phone you develop or test apps with.
5. **Check a new tag on another computer.** A poisoned library inside SeedTag could weaken the encryption so that the
   tag looks fine but opens for anyone. To rule that out, verify the tag with `seedtag.py`'s own code on another,
   offline computer: `python3 -I -S seedtag.py verify <BASE64>` (`-I -S` keeps installed packages out; about two
   minutes). `verify` must print *OK (derived)* and the seed ID the app shows: the salt and nonce are *worked out from
   the seed and password*. Read the tag with another NFC app too: the tag should hold one Text record and nothing
   else. [The dependency report](reports/2026-11-14-dependency-risk.md) lists what else a poisoned library could do.
   This rules out a weak key, extra records on the tag and anything hidden in the blob: every byte of the blob is
   fixed by the seed and the password. A tag written by SeedTag 0.4.2 or earlier has a random salt and nonce (28
   bytes), which nothing can tell apart from a hidden secret: `verify` then prints *NOT VERIFIED: salt and nonce are
   random* and exits with 3, and only `--old-tag`, for a tag you know is that old, lets such a tag pass (*OPENS (old
   tag: salt and nonce can't be checked)*). A tag written by a later version must give *OK (derived)*; if `verify`
   says *random*, don't trust the tag. A poisoned app could still hide a secret, such as the seed encrypted for an
   attacker who later reads the tag, in places this check doesn't see:
   - **The generated passphrase.** The generated passphrase comes from the app's random generator, and a poisoned app
     could generate a passphrase that the attacker can work out. A password you made yourself (dice and the BIP39
     list, say) rules that out.
   - **The rest of the tag's memory.** An NFC app shows the message that holds the backup, not the memory after the
     message or the tag's lock and settings bytes. `seedtag.py check` checks the whole memory of an NTAG213, 215 or
     216, from a memory dump ([Recovering on a computer](#recovering-on-a-computer)); on other tags, a message that
     looks right doesn't prove the rest of the tag is clean.

   Against the passphrase, only the build itself helps: an APK whose source and build you can check
   ([Signing a release](#signing-a-release)), and a tag kept out of strangers' reach.

The start page reminds you of this (*Safest on a spare phone*, in the checklist *Before you start*, explains the risk
under *Learn more*, and so does the About page), says whether airplane mode is on and whether Wi-Fi or Bluetooth is
still on, and warns when USB or wireless debugging is on. SeedTag warns about debugging in every task too, and about a
phone that isn't offline wherever words or a password are typed or shown, at every level. In that checklist, red means
something is wrong right now (not offline, debugging on) and amber is advice that's always true, so the red keeps
standing out. Android lets the app see those settings without any permission; the app can't see mobile data, but
airplane mode switches mobile data off. These warnings also update while SeedTag is open, not only when you come back
to SeedTag: a radio that switches itself back on shows right away.

### How careful to be: four levels

Not everyone needs everything below. [SAFETY-LEVELS.md](SAFETY-LEVELS.md) splits the advice into four levels, each
with a printable tick-list, and each including everything from the levels below it. The levels are advice only:
SeedTag encrypts, writes and checks the backup the same way at every level and blocks nothing, so what protects you is
doing what the list says.

| Level | Following the level guards against | Assumes |
|---|---|---|
| **1. Basic** (the app's default) | A lost or found tag, a tag someone rewrote, a forgotten password, a dead phone | Your phone and the SeedTag app are trustworthy |
| **2. Careful** | Also: snooping apps on your phone, people around you | The app is genuine |
| **3. Paranoid** | Also: a fake or tampered SeedTag build, data hidden on the tag, a radio receiver nearby picking up the password that protects the tag | Your computer can be kept offline |
| **4. Maximum** | Also: losing a whole place (fire, flood), the app or Android disappearing, mistakes noticed only years later | You'll rehearse the recovery |

Two things change on the way up: from **Paranoid** on, you make your own passphrase with coins or dice instead of the
generated one (a generated passphrase is only as trustworthy as the app that made the passphrase; the sheet says how),
and you make the tag read-only for good instead of keeping the protection against changes SeedTag gives every suitable
tag. The red warnings about live problems show at every level. The procedure below is roughly the Maximum level, step
by step.

**In the app**, set the **Safety advice level** slider in *Before you start* on the start page (the chosen level holds
for every task; SeedTag starts at Basic every time and, as with everything else, doesn't keep your choice). The slider
runs from a red **No advice** through yellow (Basic) and green to blue (Maximum). No advice turns the advice off: the
checklist then keeps only what the steps are (SeedTag still warns you when something is wrong), the password step
gives no level advice, and *Backup done* lists no next steps. Under the slider, *Each level in detail, on GitHub*
opens this repository's SAFETY-LEVELS.md in the browser (asking first if a password or words would be cleared by
leaving SeedTag; on a phone kept offline, read SAFETY-LEVELS.md on another device). The level changes only what
SeedTag advises, and how it rates a password of BIP39 words (below):

- **The checklist** gives the chosen level's advice: from Careful on, a SeedTag whose certificate you checked, the
  spare phone, privacy and the apps you don't need turned off; from Paranoid on, a spare phone, not just the advice to
  use a spare phone. Red warnings about what's wrong right now don't depend on the level.
- **The password step**, from Paranoid on, recommends your own passphrase made with coins or dice (the steps are
  under *Learn more*), and rates a password of BIP39 words as made that way, about 11 bits a word, since SeedTag
  can't tell how the words were chosen. At Basic and Careful such words count as picked by hand.
- **Next steps** on *Backup done* lists the chosen level's steps, in order: showing the words once (from Careful on),
  an original NXP chip, the computer tool's check and the memory-dump check (with the `seedtag.py` commands under
  technical details), read-only (Paranoid, Maximum), a second or third tag, the heir sheet, the yearly check and a
  recovery drill. Checking the tag right after writing and protecting the tag against changes aren't on the list: Back
  up does both at every level.

### Recommended procedure

The safest way to use SeedTag, from start to finish:

1. **Prepare a spare phone while the phone can still go online.** Install all system updates, then factory-reset the
   phone. In setup, skip Wi-Fi and don't add a Google account (if the setup wizard insists on Wi-Fi, do the updates
   before the reset instead). Take the SIM out. From now on the spare phone never goes online.
2. **Install SeedTag without adb.** On a computer, check the APK: `python3 -I -S seedtag.py apk-cert seedtag.apk`
   prints the APK's SHA-256, to compare with the release notes, and says *OK* only for a file signed with SeedTag's
   release key and unchanged since (certificate SHA-256 `29370bf9…`, see [Signing a release](#signing-a-release);
   `apksigner verify --print-certs` shows the same). Get SeedTag only from this project's GitHub releases: SeedTag
   isn't in any app store, so a listing there isn't SeedTag. Copy the APK to the phone over USB file transfer or an SD
   card, install SeedTag with the Files app, then turn *Install unknown apps* off again for that app. Leave Developer
   options off.
3. **Practise with a throwaway seed and a spare tag**, for example a [Trezor test
   phrase](https://github.com/trezor/python-mnemonic/blob/master/vectors.json): back up, check the tag, show the words
   and make the spare tag read-only, so you know every screen and what making a tag read-only does.
4. **The real backup**, in a private room with no cameras: airplane mode on, Wi-Fi and Bluetooth off, NFC on.
   - **Back up my seed phrase** with the generated passphrase, or with your own from coins or dice
     ([SAFETY-LEVELS.md](SAFETY-LEVELS.md)), which no app had a hand in. Write the passphrase down twice and label
     both copies "SeedTag password"; type *Repeat password* from a written copy. Hold the tag again each time SeedTag
     asks: SeedTag checks the backup, protects the tag against changes and tests the protection. Note the seed ID and
     the tag check code from *Backup done*.
   - **Show the seed phrase on a tag** once and compare every word with your paper copy of the seed. This catches a
     mistyped word that still passes the checksum, which Back up can't. Then go back to the start page.
5. **Check the tag off the phone** ([Using it safely](#using-it-safely), point 5). Read the tag with any NFC reader
   app, on any phone: the tag holds only ciphertext. The tag should hold one Text record and nothing else, though such
   an app shows only that message, not the rest of the tag's memory (*Using it safely*, point 5). Save the Base64 text
   unchanged into a file, move the file to an offline computer (a live USB system is ideal) and run `python3 -I -S
   seedtag.py verify <FILE>`: `verify` must print the same seed ID, and say the text is exactly what SeedTag writes.
6. **Make the tag read-only last.** Only after steps 4 and 5 pass, check the tag once more in **Check a tag** and tap
   **Make tag read-only** (permanent; SeedTag removes the protection against changes first), see [Using
   it](#using-it), step 5. Then tap **Close SeedTag** and restart the phone.
7. **Make at least two tags** this way and keep the tags in different places, out of strangers' reach (a metal box or
   shielding sleeve), cool and dry, and away from wireless chargers and induction hobs ([Storing a
   tag](#choosing-a-tag)). Keep your paper or metal copy of the seed too, somewhere else again
   ([Seedcoy](#hiding-the-seeds-own-copy-seedcoy) can disguise that copy). Keep the written password and the tags in
   different places, the password together with a copy of `seedtag.py` (printed or on a USB stick).
8. **Keep the phone** offline in a drawer, with SeedTag on it, for the yearly check: that means typing the password
   again, and the spare phone is the safest place for that. SeedTag stores nothing, and powering the phone off clears
   the phone's memory. If the phone is ever going to go online or be given away, factory-reset the phone first. Every
   five years or so, use the spare phone to write a fresh set of tags.

### What the tag is for: keeping, losing, inheriting

A tag holds your seed, encrypted. **The tag and the password are two halves:** either alone gives nothing, both
together are the seed, for you or for whoever has both. A tag isn't a replacement for your seed's own copy on paper or
metal; a tag is a second way to get the seed back, which a thief can't use without the password. Anyone who finds the
paper or metal copy can use that copy: [Seedcoy](#hiding-the-seeds-own-copy-seedcoy) can disguise the copy.

| If this is lost or destroyed | What happens | What to do |
|---|---|---|
| One tag | The other tags, or the seed's copy, still work. Nobody can open the lost tag without the password. | Write a new tag from another tag (**Check a tag**, then **Write a copy to another tag**). |
| One tag, stolen | The thief can try passwords offline, without limit. A generated 7-word passphrase is out of reach; a password of your own may not be. | With a generated passphrase, make a new tag. With your own password, move the funds to a new seed. |
| The written password, every copy | **Every tag is useless at once**, since all tags share the password, and SeedTag can't erase the tags either: removing the protection needs the password. | Keep **two copies of the password in two places, never with a tag.** If both are gone, make new tags with a new password from the seed's copy. Unless you know the copies were destroyed, assume that someone found the copies: someone with a copy and a tag has the seed, so move the funds to a new seed. Destroy the old tags (cut through the antenna and chip). |
| The written password, seen or stolen | With any tag, that's the seed. | Move the funds to a new seed. |
| The seed's paper or metal copy | The tags and the password still give the seed back. Whoever found the copy has the seed. | Found by someone: move the funds. Lost: write a new copy from **Show the seed phrase on a tag**. |
| A whole place (fire, flood, burglary) | Whatever was kept there. | Spread the pieces so no place holds a tag and the password, and losing any one place loses nothing: say, two tags and two copies of the password, each somewhere else. |
| You | Your heirs need a tag, the password, the app or `seedtag.py`, and to know what all this is. | Fill in the [heir sheet](HEIR-SHEET.md) (below). |

**For your heirs:** an unlabelled piece of plastic means nothing to anyone. Print [HEIR-SHEET.md](HEIR-SHEET.md) and
fill it in by hand: what the tag is, where the tags and the password copies are, the seed ID and tag check codes, the
wallet, where to get the wallet and the wallet's passphrase (a "25th word", if any, which isn't on the tag), the
SHA-256 of `seedtag.apk` and `seedtag.py` (from the release notes, pasted in before you print) and the exact commands.
The heir sheet holds no secret (never write the password or the words on the sheet), but says where the pieces are, so
keep the sheet where your heirs will find it and strangers won't: with your will, or with someone you trust.

**What a tag doesn't do:** nothing here helps against someone who forces you to open the tag. SeedTag has no decoy or
duress password.

### Hiding the seed's own copy: Seedcoy

Whoever finds your seed's paper or metal copy has your seed. [Seedcoy](https://github.com/zivke/seedcoy), another
free, open-source, offline app by SeedTag's author, can help with that: with a password, Seedcoy turns your seed
phrase into another valid seed phrase of the same length, and the same password turns the disguised phrase back. You
keep the disguised words on paper or metal instead of the real words. Whoever finds the disguised words sees an
ordinary wallet, which can hold a small decoy amount.

Seedcoy is optional, and has a price: **the disguised copy needs a password too**, so the copy no longer saves you if
you lose everything but the words. If you use Seedcoy:
- **Use another password than the tags'.** If you lose a password used for both, you lose the tags and the disguised
  copy at once, and the seed too. Keep Seedcoy's password written down twice, never with the disguised words or a tag.
- **Back up the real phrase with SeedTag**, not the disguised phrase, and compare the tag with your real written seed
  first.
- **Unmask the disguised words once from what you wrote down**, and compare every word, before you destroy the real
  copy.
- **Tell your heirs.** To your heirs, the disguised words look like the real seed, with an almost empty wallet. Don't
  list the disguised words as the seed's words on SeedTag's heir sheet: fill in Seedcoy's own heir sheet, and follow
  that sheet's advice on where to keep the sheet.

Seedcoy is in beta, as SeedTag is. Read [Seedcoy's README](https://github.com/zivke/seedcoy#readme) first; the README
also says how to get Seedcoy and what Seedcoy doesn't protect against.

## Using it

**Read every instruction on screen carefully before you actually do anything**, including the *Learn more* details.
Some steps, such as overwriting a tag or making a tag read-only, can't be undone.

**The start page.** SeedTag opens on the start page: what SeedTag does, the promises (*No internet*: your phone
doesn't allow SeedTag to use the internet; *Never opens by itself*; *Nothing saved*: leaving SeedTag clears
everything), whether airplane mode is on, and *What do you want to do?*, with the four tasks: **Back up my seed
phrase**, **Check a tag** (the words stay hidden), **Show the seed phrase on a tag** and, set apart because erasing
destroys, **Erase a tag**. Below the tasks come *Before you start* (the safety advice level and that level's
checklist, see [How careful to be](#how-careful-to-be-four-levels)), **Find where to hold the tag** (opens the
NFC-spot finder), **Show technical details** and **About SeedTag**. A task opens full screen with the task's name at
the top and **←** back to the start page; going back with words or a password entered asks first, then clears both.
Red warnings about a problem right now (another app's overlay, debugging on, an app with accessibility access, NFC
off) show on the start page and in every task; *not offline* shows where words or a password are typed or shown.

**Show technical details** is for experts. The switch is off each time SeedTag starts, at every level, and never
saved. Off, SeedTag says what matters in plain words: *This tag works*, room for a 24-word phrase, *Protected against
changes*. On, results also list the chip, the NDEF space, the tag's message and the write password's settings, quiet
*Technical* boxes add the format, the checks SeedTag ran and the `seedtag.py` commands for the level, what stays in
memory until SeedTag ends (*Closing SeedTag*), how erasing works and how SeedTag guards the screen, and a failed tap
shows the technical cause. Without technical details, SeedTag only says what to do: when you're done, **Close
SeedTag** (✕) and restart the phone. The seed ID and the tag check code show from Careful on, or with technical
details. The app mentions checking the app's certificate (apksigner, SHA-256) only from Careful on, and SeedTag on a
computer (`seedtag.py`) only from Paranoid on.

**Have the NFC tag ready before you start, but hold the tag to the phone only when the app asks.** You don't need to
hold the tag while you read or type: the app can only read or write the tag while you hold the tag there. When asked,
hold the tag flat against the back of the phone, over the phone's NFC spot (usually near the middle or the top), and
keep the tag still until the app says the scan is done. As soon as the phone finds the tag, the phone buzzes once and
*Ready to scan* turns into *Tag found*, with what's being done and, for writing, erasing or making a tag read-only,
the current step (Erase takes six). While a tag is being written there's no Cancel: the write can't be stopped
halfway, and moving the tag away is what would leave the job half-done (Cancel comes back if a step hangs for 15
seconds). If the tag moves away too early, just hold the tag there again. A thick or metal case can block the signal.
Small tags and rings have a small NFC symbol: put the side with the symbol right against the spot. Not sure where the
spot is? **Find where to hold the tag** on the start page, or *Not sure where to hold the tag? Find your NFC spot*
under each task's first step, opens a finder (*Where to hold the tag*): first the finder checks that NFC is on, then
you slide a tag or any contactless card over the back of the phone until the phone vibrates and says *Tag detected*,
and whether SeedTag can use that tag and how long a backup fits. The finder doesn't write to the tag or read the tag's
contents. The phone vibrates when the tag has been handled: a short confirmation for success, a "rejected" buzz when
something went wrong (both follow the phone's touch-feedback setting).

1. **Back up my seed phrase**: first hold the tag you'll use to the phone. The app only looks, and changes or deletes
   nothing: whether the tag works, whether the tag is read-only, blank or already holds data, and how long a backup
   fits. A 24-word backup needs 111 bytes of NDEF space, 12 words need 91. If the chip isn't an original NXP chip but
   works the same way (an NTAG21x lookalike), SeedTag says so right here, *This isn't an original chip*: protecting
   such a chip against changes, which SeedTag does to every suitable tag, may ruin the chip. **Protect the tag** keeps
   the protection (choose this only if you have another copy of your seed); **I understand, leave the tag
   unprotected** explains what that means before you choose. If the tag holds a SeedTag backup that's protected
   against changes, **Type the old backup's password** lets the new backup replace the old backup: the old password
   removes the protection while SeedTag writes the new backup. Without the old password, use another tag. Then choose
   how many words your phrase has (12, 15, 18, 21 or 24; lengths the tag can't hold are grayed out), enter the words
   with the in-app keypad (tap a suggestion to accept each word, or type the word out in full: SeedTag takes a full
   word right away, unless a longer word starts the same way, as *action* does with *act*), check the words, then set
   a password. Words already entered are hidden by default; tap **Show words** to check the words. A wrong word: tap
   the wrong word and type just that word again (**Keep the word**, or tapping the word again, keeps the old word).
   **Clear** asks before removing all words. **Check your words** then shows the whole phrase: compare every word with
   your written seed, in order, and tap **All words match** (only works while the words are shown), or tap a wrong
   word to type that word again. The checksum catches most typos, but a wrong word that's another BIP39 word gets
   through about once in 16 times with 12 words (once in 256 with 24), and nothing after this step would notice: every
   later check compares the tag with what you entered. Only English BIP39 phrases are supported (not Electrum, SLIP-39
   (Shamir) or Monero phrases), and only the words are stored: if your wallet also uses a **BIP39 passphrase** (a
   "25th word", set in the wallet), SeedTag doesn't store the wallet's passphrase, so back up that passphrase
   separately. The wallet's passphrase has nothing to do with SeedTag's own password. **Generate a 7-word passphrase**
   is recommended (≈77 bits). Write the passphrase down twice and label both copies *SeedTag password*: the passphrase
   is made of the same BIP39 words as a seed phrase, so you or your heirs could easily mistake an unlabeled copy for a
   seed phrase. Keep the password and the tag in different places. Then tap **I've written the passphrase down**: the
   passphrase is hidden, and you type the passphrase into *Repeat password* from your written copy, so a mistake in
   the copy is caught before anything is written. So that the check can't be got around, the generated passphrase
   can't be edited and the field has no **Show**; **Show the passphrase again** clears *Repeat password*, to be typed
   from the copy once more; and **Type my own password instead** clears the passphrase (after asking) for a password
   of your own. **Generate a different passphrase** asks before replacing a passphrase you may already have written
   down. Tap *Encrypt & write*, then hold the tag to the phone. The password is typed on the app's own keyboard, which
   suggests BIP39 words as you type. Tapping a suggestion completes the word, and the space after the word goes in
   when you type the next letter (a space you type yourself counts as that one), so the last word never ends with a
   stray space. Only the generated passphrase is rated *Strong*. A password you type yourself always needs a
   confirmation before writing: SeedTag can't recognise a well-known phrase (`correct horse battery staple`, a quote,
   a name and a date), so SeedTag's estimate is only an upper bound, shown as "≈N bits at most". The generated
   passphrase counts 11 bits per word; BIP39 words you choose yourself count about 6 each, words that follow each
   other in the list almost nothing, and repeats (a word, a token or the whole pattern) count once, whatever the case
   or punctuation. A password that starts or ends with a space, or has two spaces in a row, is refused: a written copy
   rarely shows such spaces, and only the exact spaces would decrypt the tag. If the tag already has data, the app
   asks before overwriting the data (on NFC Forum Type 2 tags, such as NTAG and MIFARE Ultralight, a tag that reads as
   empty is double-checked in its raw data first, so a bad read isn't taken for an empty tag). The backup is read back
   after writing, through Android and, on Type 2 tags, once more straight from the memory: Android's own read-back
   takes the message's length from the read before the write, so only the raw read would show a length the tag got
   wrong. **Then two more taps**, the tag taken away before each. On the first, SeedTag reads the tag afresh and
   compares the tag with the backup, clears the old data after the backup (below), and protects the tag against
   changes: SeedTag stores a write password made from your backup's password and switches the write password on. The
   second tap tests the protection: the tag must refuse a change without the password and accept a change with the
   password (the test writes back what's already there, so nothing changes). Take the tag a hand's width away for two
   seconds before the second tap: the chips tested so far apply the protection only after being away from the phone,
   so if the tag was too close, SeedTag asks for the test again. Only a chip that accepts the change three times loses
   the protection again, and SeedTag says so (*The protection didn't work on this tag*). You don't check the tag
   yourself afterwards: *Backup done* says what was checked and whether the tag is protected. Every scan that follows
   a write or a check takes only that same tag; SeedTag refuses another tag, even a copy of the same backup, and
   changes nothing. If you stop before the last tap, *Backup written, not checked yet* or *Protection on, not tested
   yet* has **Check the tag** to go on (if SeedTag cleared the password meanwhile, after you left Back up, say,
   **Check a tag** finishes the job with **Protect the tag against changes** or **Test the protection**). Android
   writes only the backup and leaves the rest of the tag's memory unchanged: the end of a longer, older backup, or
   anything another app wrote there before, such as a seed in plain text. So on the tap after the write, on Type 2
   tags (NTAG, MIFARE Ultralight, and compatible chips from other makers, which Android doesn't always offer as MIFARE
   Ultralight), Back up also overwrites the memory after the backup with zeros, up to the end of the data area and
   never the lock or configuration pages at the end, and reads the zeros back. If the tag moves away meanwhile,
   *Backup done* says so, and *Clear old data* finishes the job. On other tags Back up can't clear old data, and
   *Backup done* says that old data may still be there: use a new tag if the tag ever held anything nobody should
   read. SeedTag formats a blank, unformatted tag while writing the backup. *Backup done* then lists the next steps
   for your level, the seed ID and tag check code (from Careful on), and **Write a copy to another tag** (below).
2. **Check a tag**: type the password from your written copy (not from memory, so the copy is checked too) and scan.
   The app reads the tag, decrypts the backup and checks the seed's checksum: *Your password opens the backup, and the
   24-word seed phrase is complete.* The words stay hidden. Right after a backup, **Check a tag** also says whether
   the tag holds the same seed you just wrote; later, compare the seed ID with the seed ID shown after the backup.
   Check every tag again every now and then (say once a year) to make sure the tag still reads. **Check a tag** also
   says whether the tag is protected against changes, with **Protect the tag against changes** for an unprotected tag
   (written by an older SeedTag, say). SeedTag reads the protection from the chip itself: only SeedTag's own settings
   count, and anything else (a protection cut short, or another app's password on the tag's settings alone) shows as
   *Only partly*. Before a test, SeedTag says *On, but not tested*, since the tag doesn't show whose password is set.
   **Test the protection** proves, with one more scan, that the password is yours and that the tag refuses changes
   without that password; SeedTag puts a half-on protection right first, which takes one scan more. **Check a tag**
   also has **Make tag read-only** (step 5). If the password is wrong, the app tries the password again without extra
   spaces, then in lower case, and tells you if one of those worked, so you can correct your written copy. If the
   password still doesn't open the tag, the app says what to check, in order: compare the password with your copy
   (**Show**); whether this is the right tag; then SeedTag on a computer, which tells a damaged tag from a wrong
   password. For a password made of words, the app also says which words, by position, aren't on the word list, the
   likeliest typos in a generated passphrase. **Check a tag** and **Show the seed phrase on a tag** also say whether
   the tag's message is exactly what SeedTag writes: one Text record, language `en`, the Base64 text and nothing else.
   If not (another record, another language code, spaces in the text…), both say what's different. That's expected for
   a tag you wrote with another app, from `seedtag.py encrypt` say. Otherwise, whatever wrote the tag wasn't a genuine
   SeedTag and may have hidden your seed on the tag: treat the seed as exposed and move your funds to a new seed. This
   check covers the message only, not the rest of the tag's memory, and here SeedTag checks SeedTag: the independent
   check is `seedtag.py` ([Using it safely](#using-it-safely), point 5).
3. **Show the seed phrase on a tag**: the same as **Check a tag**, but the words are shown. From Careful on, show the
   words once after a backup and compare every word with your paper copy of the seed: comparing catches a mistyped
   word that still passes the checksum. The words are only the seed's words: if your wallet also used a passphrase of
   its own (a "25th word"), the wallet's passphrase isn't on the tag, and the wallet opens empty without that
   passphrase. A wallet can also look empty when the funds are under another account or address type: check the
   wallet's settings before you assume anything is lost. The app and `seedtag.py decrypt` say this next to the words.
4. Optionally (from Paranoid on, always) check the tag with `seedtag.py` on an offline computer.
5. **Protection.** Back up protects every suitable tag against changes (an NTAG213, 215 or 216, and chips from other
   makers that work the same way, after *This isn't an original chip*): no phone can rewrite or erase the backup
   without your password, nor make the tag read-only, and reading stays open to any phone. The protection is a write
   password made from your backup's password, so the write password isn't stored anywhere: whoever can decrypt the tag
   can remove the write password, with SeedTag or with `seedtag.py tag-key` and any NFC app. The protection also
   closes the gap below: nobody else can set a password on the tag. But the write password has only 32 bits, and goes
   to the tag unencrypted when SeedTag sets, tests or removes the protection. Special radio equipment close by could
   record the write password then, and whoever has the write password and later gets hold of the tag, or of a copy,
   could change or erase the backup (but not open the backup). So do this at home, not in public. SeedTag removes the
   protection whenever an action needs that (erasing the tag, writing a new backup over the old backup, making the tag
   read-only), with the backup's password. Switching the protection off for a backup, or removing the write password
   by hand, is for experts: with **Show technical details** on, Back up's password step has the switch *Protect the
   tag against changes*, and **Check a tag** has **Remove write password**. Switching the protection off asks first
   and says what that means: anyone with a phone could then change or erase the backup, or lock the tag with another
   password.
   - **Make tag read-only** (in **Check a tag**, after the tag was checked with the backup's password): permanent.
     Read-only stops the backup from being overwritten or erased, and takes the place of the protection, which SeedTag
     removes first. On an NTAG213, 215 or 216 (and lookalikes, after a warning), SeedTag itself makes the tag
     read-only: SeedTag sets the lock bits of the data pages and the read-only mark, and freezes the chip's settings,
     so nobody can put a password on the tag either. Then SeedTag reads every part back and says whether the tag is
     read-only for good. If the tag moves away halfway, what's done stays done: hold the tag again and SeedTag
     finishes the rest. On other chips Android makes the tag read-only, and SeedTag can't check the lock bits: someone
     who gets hold of such a tag can still lock the tag against reading (see [Choosing a tag](#choosing-a-tag)).
   - **Write a copy to another tag** (on *Backup done* and in **Check a tag**): the same backup on a second tag, to
     keep somewhere else. SeedTag writes the tag's text unchanged, so no words are needed and the same password opens
     both. Identical copies are fine: two copies give away nothing more than one tag does. (Two backups of the same
     seed with the same password come out identical anyway: the salt and nonce are worked out from the seed and
     password.) The copy gets the same last taps as a backup: read back, old data cleared, protected against changes
     (with the same question for a chip that isn't original). A tag that already holds this backup is recognised and
     left alone. The read-only state isn't copied: make the copy read-only separately if your level asks for
     read-only.
6. **Erase a tag**, to retire a tag or reuse it. Scan the tag first (the app only looks, and changes or deletes
   nothing): the app shows what's on the tag, a SeedTag backup, other data or nothing, and whether the tag can be
   erased at all (a read-only tag can't). For a backup you can **Check the password first**: the app decrypts the
   backup from the first scan (no second scan), shows the seed ID and whether this is the backup from this session, so
   you know you're erasing the right backup. Without the password, SeedTag can tell that the tag holds a backup, but
   not which backup. Or **Erase without checking**. Erasing a protected backup needs the backup's password, which
   removes the protection while SeedTag erases the tag; SeedTag can't erase a tag protected with a password SeedTag
   can't work out. Either way the app asks, then you hold the same tag to the phone again: the app refuses another
   tag, and the same tag if the content has changed. If the tag moves away during the overwriting, tap the same tag
   again to finish: on a tag with a fixed UID the app recognises the same tag even though the old data is already
   partly gone or damaged (on a tag whose UID changes with every tap, tap **Cancel** and scan the tag again). A scan
   shows a tag with damaged data as *Damaged data*, which can be erased. Erasing first overwrites the tag's whole NDEF
   area with zeros and reads that back, then leaves the tag empty and unprotected. Writing an empty message alone
   wouldn't do: on NTAG and MIFARE Ultralight tags an empty message only rewrites the first few bytes, and the rest of
   the old ciphertext stays in the chip, readable by any app that reads the chip's memory directly. On Type 2 tags the
   app then also reads the data area page by page, zeroes anything left after the empty message, and checks that
   everything is zero; *Tag erased* says whether that check was done. On Type 4 and Type 5 tags, what the app checks
   is the NDEF area as Android reports it: on those, and on chips that move data around internally, the app can't see
   whether old copies remain elsewhere in the memory. A Type 2 tag that's set up for NFC data but holds no NDEF
   message at all, which Android can't use, gets *Prepare this tag?* on Back up's and Erase's scan: SeedTag writes an
   empty message (three bytes where the tag's data ends) and reads the message back, then you scan the tag again.
   **Erasing clears only the tag.** Someone who copied the backup earlier (any phone can do that in a second) still
   has that copy, and can open the copy with a known or guessed password. So if you think the tag may have been copied
   and your password may be known or isn't strong, erasing doesn't protect you: move your funds to a new seed. You
   don't have to erase an old backup to write a new backup (with a new password, say): Back up overwrites the old
   backup, after asking you. Erasing first would only leave the tag with no backup at all for a while.

**Check a tag** and **Show the seed phrase on a tag** are two steps, like Back up: type the password and scan, then
the result. Once the tag has been decrypted, the password field and keyboard are gone; **Check another tag** or **Read
another tag** starts again from an empty password. Writing a new backup clears both tasks too, so neither ever shows
anything from before the new backup. Going back to the start page clears the words typed in Back up, a password typed
in any task, and hides shown words; if there's anything to lose, the app asks first. The words then need another scan
to be seen again.

When a screen goes on below what's visible, for example above the word keypad or the password keyboard, the bottom
edge fades out and a small round **↓** button scrolls further; the top edge fades when there's more above.

Leaving the app (home button, Recents, screen off) clears everything typed or decrypted from the app; nothing is ever
saved on the phone. When another app's window only partly covers SeedTag (an assistant, say), SeedTag is paused rather
than left: while SeedTag holds words or a password, *SeedTag is in the background* hides the screen, SeedTag doesn't
read tags (a tag tapped then goes to the phone's other apps), and the idle timeout still clears everything after four
minutes. Some copies stay in the phone's memory until Android ends SeedTag's process, which can take days ([Security
notes](#security-notes), *What's wiped from memory*). **Close SeedTag** ends the process: the ✕ at the top right, on
every screen but About, and a button at the end of Back up (*Backup done*) and of the other tasks' results. SeedTag
asks first (**Close SeedTag** / **Stay**), saying what will be lost, such as the seed ID of the backup you just wrote,
so note the seed ID first. Then SeedTag clears everything, disappears from Recents and ends the process. **Close
SeedTag** waits while a tag is being read or written. Copies outside SeedTag (the screen's graphics memory) and freed
memory stay until reused, so restart the phone when you're done anyway. So that a screen timeout doesn't wipe a
half-typed phrase, the screen stays on while words, a password or restored words are on the phone. Instead, SeedTag
has its own timeout: after 3 minutes without a touch SeedTag asks *Still there?* (with a buzz), with the screen behind
the question blurred (covered before Android 12), and clears everything a minute later unless you tap **Keep**, which
brings back whatever message was open. Clearing also closes every question still open (*Erase this tag?*, *Make tag
read-only?*, …) and forgets Erase a tag's scan, so whoever picks up the phone later can't answer an open question. The
power button still turns the screen off, and that clears everything. Back on the Words and Password steps does what
the **Back** button there does (going back from the password asks first, since going back clears the password).
Anywhere else, Back asks before leaving while something would be lost. So do the links to Settings (*Turn on NFC*, the
accessibility banner, *Open Developer options*): Settings is a separate app, so going there clears everything too. To
turn NFC on without leaving, use the NFC button in quick settings. A phone that lacks the Settings screen a link
points to gets the main Settings screen instead. Behind these questions, and behind *Ready to scan* and the progress
dialog (while encrypting, for example), the screen is blurred as well (covered before Android 12).

**ⓘ** (About) in the top bar shows the version, what the app does with your data (nothing leaves the phone), the
encryption used and the license, with links to the source code and to donate. Links open in the browser, and only
when tapped; leaving SeedTag clears everything typed in it.

### With a screen reader

SeedTag works with TalkBack. Every key on SeedTag's keypads is a button with a name (*Delete*, *Shift* and whether
Shift is on, *Digits and symbols*, *Space*, …), and a result is announced when it appears (*Verified*, *Backup done*,
how many words are entered). What's spoken is what the screen shows, nothing more:

- A hidden password is read only as its length (*12 characters, hidden*), and a hidden seed word as *Word 3, hidden*.
  The screen reader reads shown words and passwords out, as well as every restored word and every key you touch while
  typing.
- Announcements never contain a seed word, a password or a code. Announcements go to every accessibility service
  that's on, not only the screen reader.
- While a question is open (*Still there?*, the Back questions, *Ready to scan*), only the question can be read.

**Use headphones.** Anyone near the phone can hear the words. And whatever TalkBack reads goes through the phone's
text-to-speech engine, which may be another company's app: use the phone's own, check under *Settings ›
Accessibility › Text-to-speech output*, and keep the phone offline.

Moving a finger over the screen to explore keeps SeedTag's timeout from running out, as a touch does. A double-tap
that TalkBack turns into a button press doesn't, and neither do swipes between items or a keyboard: an accessibility
app could send those without you, and keep your words in memory. So if you only swipe and double-tap, *Still there?*
can come up while you work; answer **Keep** and carry on.

## Choosing a tag

Any tag Android can read and write as NDEF works. The app uses the generic NDEF API and listens for NFC-A, -B, -F and
-V. Back up checks the tag's size before anything is typed, and every write checks the size again. A blank (not yet
NDEF-formatted) Type 2 tag doesn't state a size, so the app works the size out from the chip's memory for MIFARE
Ultralight, Ultralight C, EV1 and AES, NTAG203 and NTAG21x; for any other blank tag the size is only known once the
tag is formatted. Tested hardware: NXP NTAG21x (NTAG213 and NTAG215).

**Space needed** (the NDEF message: what the app and Android call the tag's NDEF space, and what Back up's size check
compares; in the chip's raw memory, the TLV wrapper around the message takes 3 bytes more):

| Words | Base64 on tag | NDEF bytes |
|---|---|---|
| 12 | 84 chars | 91 |
| 15 | 88 chars | 95 |
| 18 | 92 chars | 99 |
| 21 | 100 chars | 107 |
| 24 | 104 chars | 111 |

**Data retention matters most.** A seed backup has to last. Cheap Type 2 chips (NTAG21x, Ultralight C/EV1) are rated
for 10 years (at 22 °C), others for 25–60. Check the datasheet of the exact chip you buy: older revisions can differ
(MIFARE Ultralight C was rated for 5 years before the current datasheet). Treat a 10-year tag as one copy among
several, and check the tag every now and then.

**Storing a tag.** What kills a tag is mostly physical:
- **Heat.** The retention figures are rated at 22 °C; a hot place (an attic, a car, a windowsill, next to a
  radiator) shortens them. Keep tags cool and dry.
- **Wireless chargers and induction hobs.** Both make a strong alternating magnetic field (a charger at about 100–200
  kHz, a hob at about 20–100 kHz), which induces a voltage in the tag's antenna coil. On a charger that can be enough
  to destroy the chip: the Qi standard has a whole part on detecting and protecting tags and cards, which not every
  charger has. A hob works the same way, with kilowatts where a charger has tens of watts at most. Keep tags away from
  both, and from other strong magnetic fields.
- **Bending.** In a paper sticker or a thin card, the antenna or its connection to the chip can break when bent. PVC
  cards, epoxy and coin tags last better (see *Buying one* below); don't keep a sticker in a wallet.
- **Time.** Write a fresh set of tags every five years or so, from your seed words, and check the new tags; then
  retire the old tags (erase the old tags, or destroy a read-only tag). A read-only tag can never be rewritten, so
  making a tag read-only also means the tag can't be refreshed: the data only gets older.

Writing itself barely wears a tag: NXP rates NTAG21x and Ultralight C for 100,000 writes (older Ultralight C
datasheets said 10,000), and a backup or an erase takes a handful.

**Tag families** (manufacturer figures, checked November 2026; check the datasheet of your chip):

| Tag | Type / Android tech | User memory | 24 words? | Retention | Built-in write protection |
|---|---|---|---|---|---|
| MIFARE Ultralight C ¹ | Type 2, NfcA | 144 B | ✓ | 10 y | 3DES key, mutual auth; can restrict writes only (strong) |
| MIFARE Ultralight AES | Type 2, NfcA | 144 B | ✓ | not on NXP's product page | AES-128 mutual auth (strong) |
| MIFARE Ultralight EV1 (MF0UL21) | Type 2, NfcA | 128 B | ✓ (tight) | 10 y | 32-bit password (weak) |
| NTAG212 | Type 2, NfcA | 128 B | ✓ (tight) | 10 y | 32-bit password (weak) |
| NTAG213 *(tested)* / 215 / 216 | Type 2, NfcA | 144 / 504 / 888 B | ✓ | 10 y | 32-bit password, sent in clear (weak) |
| NTAG 424 DNA | Type 4, IsoDep | 416 B (256 B NDEF file) | ✓ | 50 y | AES-128 keys, per-file access rights (strong) |
| MIFARE DESFire EV3 ² | Type 4, IsoDep | 2–16 KB | ✓ | 25 y | AES keys, per-file access rights (strong) |
| ICODE SLIX2 | Type 5, NfcV | 316 B | ✓ | 50 y | 32-bit read/write passwords (weak) |
| ICODE SLIX | Type 5, NfcV | 112 B | ✗ (≈18 words max) | 50 y | none, only permanent block locks |
| ST25TV (02K … 64K) ³ | Type 5, NfcV | 64 B – 8 KB | depends on model | 40–60 y | 32- or 64-bit area passwords (medium) |
| FeliCa Lite-S | Type 3, NfcF | 224 B | ✓ | not published | per-block write-with-MAC using a card key |

¹ NXP marks Ultralight C *not recommended for new designs*; its replacement is Ultralight AES. It's still sold.
² DESFire EV2 (also 25 y) is *not recommended for new designs*; EV3 replaces it.
³ Retention and password scheme differ by model: ST25TV02K is rated for 60 y with 32- or 64-bit passwords,
ST25TV16K/64K for 40 y with 64-bit passwords (ST25TV16K is *not recommended for new designs*).

Of these write protections, SeedTag uses only the NTAG21x's 32-bit password, as the protection against changes Back up
sets on every suitable tag, on writes only (the payload is encrypted either way); the Ultralight C's 3DES key will
follow after a test on a real Ultralight C. **Make tag read-only** is the other protection against overwriting.
Android's own read-only function leaves the chip's password settings open on NTAG21x and Ultralight C tags, and on an
NTAG215 or 216 without NXP's Lock Control TLV Android writes the lock bits for pages 16 on to the wrong page, so most
of the data stays writable. Someone holding a tag with open settings for a few seconds can set a read password, and no
phone can read the backup again. Nothing leaks, but that copy is lost. So on NTAG21x chips SeedTag doesn't use
Android's function: SeedTag sets the lock bits the datasheet gives, freezes the settings (CFGLCK, with no page behind
a password) and reads everything back. The write password Back up sets also covers those settings, and SeedTag removes
the write password again whenever an action needs that. Guessing the write password means trying billions of passwords
with the tag held to a reader, but the write password isn't strong: think of the protection as a lock against
strangers with a phone, not against someone who keeps the tag. So keep the tag out of strangers' reach (a metal box or
a shielding sleeve also stops anyone from reading the tag from a distance), don't carry the tag around, and keep other
copies of the seed. Only NXP NTAG21x tags (NTAG213 and NTAG215) have been tested with SeedTag: try any other tag with
your phone (back up, check, show the words) before relying on it. **Make tag read-only** uses Android's own read-only
function on every chip but NTAG21x, which phones usually only offer for Type 1 and 2 tags (NTAG, MIFARE Ultralight):
on the Type 4 and 5 tags above (NTAG 424 DNA, DESFire, ICODE, ST25TV) expect **Make tag read-only** to be refused
(untested). If a tag is already read-only, the app says so; on an NTAG21x the app checks whether that's for good (and
finishes a **Make tag read-only** cut short), on other chips the app can't tell whether that's permanent. SeedTag's
own **Make tag read-only** has been tried on an NTAG215 lookalike only, not yet on an NXP chip, an NTAG213 or an
NTAG216. A tag mounted on metal needs an on-metal version.

**Avoid:**

- Original MIFARE Ultralight, NTAG210 and Ultralight EV1 MF0UL11: 48 bytes, too small even for 12 words.
- MIFARE Classic: not an NFC Forum type. Android support for MIFARE Classic is optional, so many phones can't read
  such a tag at all, and the Crypto1 security is broken. Back up warns about a MIFARE Classic tag (on a phone that can
  read the tag), and suggests another tag.
- Type 1 (Topaz): rarely sold any more. The original Topaz has only 96 bytes; Topaz 512 is big enough but
  untested with SeedTag.

**Buying one.** Online marketplaces (Temu, AliExpress, Amazon, …) sell these cheaply. Search for the exact
chip, plus the form factor you want:

```
NTAG213 NFC card PVC              (the tested chip; holds 24 words)
NTAG216 NFC card PVC
NTAG215 NFC sticker
NTAG216 anti-metal NFC tag
MIFARE Ultralight C NFC card      (also listed as MF0ICU2)
NTAG424 DNA NFC tag
ICODE SLIX2 NFC label
NTAG216 NFC ring
```

- Only buy a listing that names the chip, e.g. "Chip: NTAG216". "13.56 MHz IC card", "NFC compatible" or
  "S50" without a chip name is usually MIFARE Classic 1K.
- Skip "UID changeable", "Gen1a", "CUID" or "magic card" (such tags exist for NTAG and Ultralight too, not only
  Classic: the extra commands may mean that read-only isn't permanent), and "NTAG21x compatible" (unknown clones whose
  memory and retention aren't documented).
- For durability prefer PVC cards, epoxy tags or coin tags over paper stickers.
- A cheap listing can carry a chip from another maker, sold as the real chip. Check every NTAG before writing a
  backup: in NFC Tools' READ tab, the tag type names the chip (*NXP - NTAG213*, not just *Mifare Ultralight*), the
  serial number starts with `04` (NXP's code), and NFC Tools says **Signature Valid** (NXP's signature over the serial
  number, which another maker's chip can't carry). NXP's free **NFC TagInfo** app shows the same. A tag that fails any
  of these still works with SeedTag, but nobody documents how long the tag keeps data: use such a tag for practice,
  not for the backup. Buy a few, test one with a throwaway phrase first, and prefer sellers who name the chip maker.

**Idea: an NFC ring.** An epoxy or ceramic ring with an NTAG215/216 inside (search `NTAG216 NFC ring`) keeps the
encrypted backup on you, and looks like jewellery, not a seed backup. Things to know:

- The antenna is small, so the ring has to sit right on the phone's NFC spot, and works at a shorter range. Check that
  your phone reads the ring reliably before trusting the ring.
- Look for rings that say 13.56 MHz / NTAG. Many "dual-chip" rings also carry a 125 kHz chip (T5577, EM4305) that the
  phone can't see, and some only have the 125 kHz chip. Fitness "smart rings" aren't NFC tags at all.
- Worn every day, a ring gets knocked about and is easier to lose. Treat the ring as an extra copy, never the only
  copy. Losing the ring doesn't expose the seed as long as the password is strong.

## Format v1

[FORMAT.md](FORMAT.md) has the full description, enough to write your own decoder: the record on the tag, what readers
accept, the test vectors, and what every later format keeps so that older versions still recognise a SeedTag backup.
In short:

```
blob  = 0x01 | salt[16] | nonce[12] | AES-256-GCM(entropy)[len+16]
key   = Argon2id(UTF-8(NFKD(password)), salt, t=3, m=65536 KiB, p=1, v1.3, len=32)
AAD   = 0x01
entropy = raw BIP39 entropy, 16/20/24/28/32 bytes (12–24 words; checksum recomputed on decode)
tag   = one NDEF Text record, lang "en", standard Base64 of blob (104 chars for 24 words)
```

The *seed ID* is the first 4 bytes of `SHA-256("seedtag-fp" ‖ entropy)`. The seed ID isn't secret, and lets you
confirm two backups or a recovery match without showing the words. The same seed always gives the same seed ID,
whatever the tag or password. The seed ID is SeedTag's own: wallets often show a fingerprint too (of the wallet's
master key), but a wallet's fingerprint is a different number and never matches the seed ID.

Nobody can turn the seed ID back into the seed, and the seed ID doesn't help anyone guess the tag's password. The seed
ID only helps someone who already knows *most* of the seed: with two words of a 24-word phrase missing, the BIP39
checksum leaves about 16,000 candidates, and the seed ID picks out the right one in under a second. For a wallet that
has been used, the wallet's public addresses already allow the same, more slowly. So writing the seed ID on the tag's
label is fine, but don't keep the seed ID next to a partly readable copy of the seed.

## Recovering on a computer

`tools/seedtag.py` is a single file (with the official wordlist embedded, SHA-256 `2f5eed53…dbda`) and needs Python
3.8 or later and the `cryptography` package, for AES-GCM. Argon2id comes from `cryptography` ≥ 44; if your
`cryptography` is older, or was built without Argon2id, `seedtag.py` uses `argon2-cffi` for the key derivation instead
(same bytes; `pip install argon2-cffi`), and says which package did the work.

Without either package, `decrypt` and `verify` still work with a built-in Argon2id and AES-GCM in plain Python,
written from their specifications (RFC 9106; FIPS 197 and NIST SP 800-38D), not copied from another library, and
tested against the same vectors: about a minute per password tried (a password that needs the spaces or capitals
retry takes two or three), and around 90 MB of memory. `encrypt` needs `cryptography`. To make sure only
`seedtag.py`'s own code runs, even where packages are installed, start it with `python3 -I -S seedtag.py …`: a
poisoned package then can't see the password or the words. `--builtin` (for `decrypt` and `verify`) also uses only
the built-in code, but in the same Python, where installed packages are still loaded.

If an installed package fails (a broken install, or a future version that changed how the package is called),
`seedtag.py` says so and goes on with the next one, down to the built-in code, so a recovery doesn't depend on any
package working. If something else still goes wrong, `seedtag.py` suggests `python3 -I -S seedtag.py decrypt
--builtin`.

**Keep a copy of `seedtag.py` with your written password**, printed or on a USB stick. With `seedtag.py` and any
Python 3.8 or later, recovering a tag needs neither this app, nor this website, nor any package. The packages'
installers (`pip download cryptography`) only make `seedtag.py` faster. Keep the app's file (`seedtag.apk`) and
`seedtag.apk.sha256` next to `seedtag.py`: whoever recovers the seed can check the app's file with `seedtag.py
apk-cert` and install the app on any NFC phone.

```bash
pip install cryptography          # optional, much faster; before going offline
python3 seedtag.py verify  <BASE64>   # OK (derived) + seed ID, no words; random salt and nonce: exit 3 (--old-tag)
python3 seedtag.py check   <DUMP>     # anything on the tag besides the backup? (no password)
python3 seedtag.py decrypt <BASE64>   # prints the words
python3 seedtag.py decrypt --builtin <BASE64>   # the same with the built-in code only (slow)
python3 seedtag.py encrypt            # create a tag string on the computer instead
python3 seedtag.py apk-cert seedtag.apk   # is this app file the genuine SeedTag? (standard library only)
```

On Windows, type `py` instead of `python3`. `<BASE64>` is the tag's text, or a file that holds the text (saved from an
NFC app, say); leave `<BASE64>` out, and `seedtag.py` asks for the text.

`decrypt` prints the words and nothing else on standard output, then reminds you to close the terminal window: the
words stay in the window's scrollback until then, and `clear` doesn't always remove the words.

Like the app, `decrypt` and `verify` retry a wrong password without extra spaces, then in lower case, and say so if
that's what matched. `encrypt`, like Back up, refuses a password with leading, trailing or doubled spaces. `encrypt`
also warns, and asks before going on, if the app couldn't type the password: a character the app's keyboard doesn't
have (Cyrillic or an emoji, say) or more than 128 characters. Such a backup opens only with `seedtag.py`, never on a
phone.

To get the Base64 string off the tag without this app, read the tag with any NFC reader app (e.g. NFC Tools). The
string is ciphertext, so that's safe. Spaces and line breaks in the string, missing `=` at the end, `-` and `_` for
`+` and `/`, and an `en` in front (the record's language, which some apps show) are all accepted, by `seedtag.py` and
the app alike. A backup's text is 84, 88, 92, 100 or 104 characters long (12, 15, 18, 21 or 24 words), counting the
`=` at the end, and starts with `A`. If you type the text in by hand, a missing or extra character, or a wrong first
character, gets a separate message. A wrong character elsewhere can't be told from a wrong password by decrypting:
both end in "the password doesn't open this backup, or the tag's text is damaged". That's what the **tag check code**
is for: SeedTag shows the code on *Backup done*, under a **Check a tag** result and in **Erase a tag**'s scan (no
password needed there; from Careful on, or with technical details), as `1a2b-3c4d`, and `decrypt` and `verify` print
the code before asking for the password. Write the tag check code on the tag's label or next to your written password.
If the code printed isn't the tag's, the text has a typo and no password will open the backup. The tag check code
isn't secret: the code is worked out from the tag's text, as the seed ID is from the seed, and tells nothing about the
seed or the password. `encrypt` and `check` print the code too.

`decrypt` and `verify` also say, before asking for the password, whether the text is exactly what SeedTag writes: the
Base64 with the `=` at the end and nothing else, not even a space. Typing the text in or copying the text through
another program can change that, and the backup still opens. But if you saved the text from the tag unchanged (shared
from the NFC app straight into a file) and the text isn't exact, something other than SeedTag wrote or changed the
tag, and may have hidden data in the text ([Using it safely](#using-it-safely), point 5). A file's last line break
doesn't count.

`check` goes further: `check` reads a dump of the tag's whole memory and says whether anything is on the tag besides
the backup. Take the dump with NFC Tools, best as a Flipper Zero `.nfc` file:

1. Open NFC Tools and go to the **OTHER** tab.
2. Tap **Read memory**, then hold the tag to the phone's NFC spot.
3. Open the three-dots menu at the top right and choose **Export .nfc**.
4. Choose the file name and location, and tap **SAVE**.

Keep airplane mode on while you do this, and delete the file from the phone once the file is on the computer: the dump
holds the encrypted backup, and anything else the tag's memory had.

`check` also reads the memory as NFC Tools saves it in text form, a `.txt` file whose lines look like `[ 04:8D:B4:B5 ]
Addr. 00 : DATA`. That holds only the pages, not the chip's version, so `check` then can't tell a genuine NXP chip
from another maker's with the same layout: `check` says so, and the `.nfc` file is better.

Move the file to the computer and run `python3 -I -S seedtag.py check <FILE>`. `check` needs no password and takes no
time. For an NXP NTAG213, 215 or 216, `check` looks at every page: the chip's version and serial number (an NXP serial
number starts with `04`), the lock bits, the settings (no page behind a password but SeedTag's own write password,
nothing else changed from the factory), that the message is exactly a SeedTag backup and nothing else, and that every
byte after the message is zero. Chips from other makers with the same layout (an NTAG21x lookalike, possibly with one
page more) are checked the same way, with a warning. `check` prints a line for each point, and *Clean* or *NOT CLEAN*
(exit code 1). A tag made read-only by SeedTag's **Make tag read-only** is *OK*; other lock bits, such as a **Make tag
read-only** cut short or Android's, are a warning that says what's missing. What no dump can show: the chip's own
password and the password's reply always read as zero (6 bytes), and a genuine chip's signature isn't checked (NFC
Tools shows it). Other chips aren't supported yet. `decrypt` and `verify` take the same dump file in place of the
text.

`python3 -I -S seedtag.py tag-key <BASE64 or DUMP>` asks for the backup's password and prints the write password
SeedTag's protection against changes gives that tag (PWD and the reply, PACK), and how to remove the write password
with any NFC app that sends raw commands: `PWD_AUTH` (`1B`) with the PWD, then AUTH0 (byte 3 of page 29h, 83h or E3h)
set to `FF`. The write password reveals nothing about the seed or the backup's password, but anyone who has the write
password can change the tag, so keep the write password to yourself.

**What a clean NTAG213 looks like**, for checking a dump by eye (NFC Tools' *Read memory* shows the same pages).
Bytes are hex; `..` is a byte that differs from tag to tag.

| Page | What it is | Clean |
|---|---|---|
| 0–1 | Serial number, with a check byte | `04 .. .. ..` `.. .. .. ..` (any; `check` verifies the check bytes) |
| 2 | Check byte, NXP's internal byte, lock bits | `.. 48 00 00` (`.. 48 FF FF` once made read-only) |
| 3 | Capability container: NDEF, 144 bytes | `E1 10 12 00` (`E1 10 12 0F` once read-only) |
| 4–5 | NXP's lock-control block, then the message's start | `01 03 A0 0C` `34 03 LL D1` |
| 6 | Record header: one short Text record | `01 PP 54 02` |
| 7 on | `en`, then the Base64 text | `65 6E 41 ..`, then the text's characters |
| after the text | End marker, then zeros | `FE`, then `00` up to the end of page 39 |
| 40 | More lock bits, then a fixed byte | `00 00 00 BD` (`FF 0F 3F BD` once read-only) |
| 41–42 | Settings | `04 00 00 FF` and `00 05 00 00` (the last `FF`: no page needs a password; `03` with the protection against changes on; `40 05 00 00` once read-only: settings frozen) |
| 43–44 | The chip's password and its reply | always read as `00`: a dump can't show them |

`LL` is the message length and `PP` the text record's: `5B`/`57` for 12 words, `5F`/`5B` for 15, `63`/`5F` for
18, `6B`/`67` for 21, `6F`/`6B` for 24. The text starts with `A` (`41`). An empty tag reads `34 03 04 D8`
`00 00 00 FE` in pages 5–6 after Erase (an empty record), or `34 03 00 FE` new, then zeros. NTAG215 and 216 have the same
layout with a bigger data area (capability container `E1 10 3E 00` and `E1 10 6D 00`; the last five pages are
130–134 and 226–230), and may come without NXP's lock-control block, the message starting right at page 4.

## Warnings: other apps on the phone

SeedTag can only protect you from what happens inside SeedTag's own window, and only from some attacks (see the
[disclaimer](#disclaimer)). Other apps on the same phone can still get at your seed and password:

- **Fake-screen overlays.** An app allowed to *Display over other apps* can draw a fake keypad on top of SeedTag's
  keypad and record what you type. On **Android 12 and later**, SeedTag hides every such overlay while SeedTag is on
  screen. On **Android 8–11, SeedTag can't hide overlays.** There, open *Settings › Apps › Special app access ›
  Display over other apps* (the path varies by phone) and turn the permission off for every app you don't fully trust,
  or use a phone with Android 12+.
- **Tapjacking.** An overlay can let your taps through while hiding what's underneath, to make you confirm
  *Overwrite*, *Write anyway* or *Make read-only* without seeing the question. SeedTag ignores every tap that comes
  through another app's window, on every Android version, and shows a red banner saying so. On **Android 10 and 11**,
  where overlays can't be hidden, SeedTag also ignores taps while another app's window covers any part of SeedTag's,
  so an overlay can't hide a warning while leaving the button clear. Screen dimmers, blue-light filters and chat
  bubbles trigger the red banner too: turn those apps off while using SeedTag. If you can't tell which app is covering
  SeedTag, don't enter your seed.
- **Accessibility services.** A service with accessibility access can read everything on screen, including the
  restored words and every key you tap, and can tap for you. Neither overlay hiding nor screenshot blocking stops such
  a service. On **Android 14 and later**, SeedTag hides the screen from every accessibility service that isn't an
  *accessibility tool* (screen readers such as TalkBack keep working), but a malicious app installed from outside
  Google Play can claim to be an accessibility tool. On **Android 8–13, SeedTag can't hide anything.** On every
  version, SeedTag shows a red banner naming the installed apps that have accessibility access (preinstalled system
  services aren't listed; with technical details on, the banner adds the package names). An app chooses its own name,
  so the banner shows the name in quotes, on one line and cut to 30 characters: the name can't pass for SeedTag's own
  words. None of these apps is part of Android, whatever the app's name says, and malware often names itself after
  TalkBack or Google: open *Settings › Accessibility* and turn off every listed app before entering your seed. The
  phone's own screen reader or Select to Speak, when on, can read the words aloud and passes everything on to a
  text-to-speech app, which may be another company's: while words are on screen (Back up's words and their check,
  **Show the seed phrase on a tag**) or a password is typed, SeedTag says so in a neutral notice (**Hide** puts the
  notice away until SeedTag closes or accessibility is turned off). And an accessibility service's own overlay isn't
  hidden by overlay hiding, and doesn't make SeedTag ignore taps.
- **Split screen and pop-up windows.** Sharing the screen, another app is running too and could get a tag held to the
  phone. SeedTag shows *SeedTag shares the screen* and, until SeedTag fills the screen again, only checks tags: a tap
  that would write, erase, make read-only or protect a tag is refused in the *Ready to scan* window, which says why,
  and the scan waits.
- **Other apps' screens around SeedTag.** SeedTag always runs in a task of its own: no app can put its screens into
  SeedTag's task, or start SeedTag inside the other app's task, where Back would lead to a lookalike screen the other
  app put behind SeedTag. In *Recents*, SeedTag is always a card of its own; if Back from SeedTag ever leads to
  something asking for your seed or password, that screen isn't SeedTag.
- **Fake SeedTag apps.** Nothing inside SeedTag can protect you from a different app that looks like SeedTag. Install
  only an APK you built yourself or got from this project's GitHub releases (SeedTag isn't in any app store), and
  check the APK's signing certificate with `python3 -I -S seedtag.py apk-cert seedtag.apk` (or `apksigner verify
  --print-certs seedtag.apk`).

The safest setup is a spare phone that was factory-reset, has nothing else installed and stays offline.

## Security notes

- **The password is the whole security.** Anyone who holds a tag can read the tag, and the attack is offline password
  guessing. Argon2id at 64 MiB slows that down, but a weak password still falls. Use the generated passphrase.
- **A lost password can't be recovered.** Without the password nothing can decrypt the tag: not the app, not
  `seedtag.py`, not the developer. There's no reset or recovery of any kind. Keep the written password safe, and keep
  a copy of the seed itself somewhere else.
- **This is not your only backup.** NFC chips can fail. Keep a metal or paper copy of the seed somewhere separate.
- The phone is still a general-purpose, normally online device. Use a spare phone that's never online, or at least
  airplane mode with a restart before and after: see [Using it safely](#using-it-safely).
- **Password characters.** The app's keyboard has letters, digits, all ASCII symbols and common Latin accented letters
  (č, ć, đ, š, ž, é, ö, ß …). A password with any other character, such as Cyrillic or emoji, set with an earlier
  version or with `seedtag.py`, can't be typed in the app: decrypt that tag with `seedtag.py`. `seedtag.py encrypt`
  warns before making such a backup.
- **What's wiped from memory.** Passwords are kept in one char array that's edited in place and zeroed after use, never
  as text. Entropy, password bytes and the derived key are zeroed too. Seed words, typed or restored, point at the app's
  built-in word list instead of being copied, and the letters of the word being typed on the keypad are kept in a
  zeroed char array too (four letters are enough to identify any BIP39 word). On the JVM some things can't be wiped:
  - the password as text while **Show** is on, the generated passphrase while it's on screen, and a password with
    non-ASCII characters for a moment while it's normalised;
  - the letters of the word being typed, as text, while **Show words** is on (while the words are hidden, those
    letters are hidden too);
  - copies of the AES key inside Android's crypto code. SeedTag keeps Android's AES on purpose: it's
    hardware-accelerated and resistant to timing attacks, unlike a pure-Java AES whose key could be wiped;
  - text Compose has already drawn on screen;
  - the short value Argon2id starts from (a hash of the password and the salt, from which the key can be worked out),
    which Bouncy Castle doesn't clear. The 64 MiB it works in are cleared after every run.

  When the app is backgrounded, SeedTag drops every reference to what was typed or decrypted, but Android usually
  keeps the app's process in memory for a while (minutes to days), and the copies above stay in memory until
  overwritten. The copies can only be read with root access, a debugger or a forensic memory dump. **Close SeedTag**
  ends the process, and the copies go too (a force-stop, *Settings › Apps › SeedTag › Force stop*, does the same).
  What no app can clear: copies outside SeedTag's process, such as the screen's graphics memory, and freed memory
  until reused. So restart the phone when you're done too (the offline advice in [Using it safely](#using-it-safely)
  asks for that anyway).
- The Ultralight C's own 3DES access protection isn't used, and isn't needed: the payload is encrypted.

## Tests

- `Bip39Test`: all 24 official Trezor English vectors, random round-trips, checksum/unknown-word errors, prefix uniqueness.
- `SeedBoxTest`: vectors generated by `seedtag.py` with fixed salt/nonce. Kotlin (Bouncy Castle Argon2) and Python
  (OpenSSL Argon2) must produce identical bytes. Also covers wrong password, tampering, malformed input, Unicode
  normalisation, and the 137-byte size budget.
- `tools/test_seedtag.py`: the same vector files run through `seedtag.py`, plus a check that its embedded wordlist
  matches the app's. The vectors are run through each Argon2id backend (`cryptography`, `argon2-cffi`) on its own;
  a backend that isn't installed is reported as skipped. The dev container only has `argon2-cffi`; CI also runs the
  tests with `cryptography` installed from the hash-pinned `tools/requirements-ci.txt`, and there a skipped
  `cryptography` backend fails the run (`SEEDTAG_REQUIRE_BACKENDS=cryptography`). The vectors cover all five
  phrase lengths (12 to 24 words). The built-in Argon2id is checked against known answers from both packages and
  the built-in AES-GCM against the GCM specification and every vector; `SEEDTAG_SLOW_TESTS=1` (set in CI) also
  decrypts a vector with no package at all, at the real parameters (about a minute).
- `make test-cross` (not part of `make test`; about half a minute): a live cross-check beyond the fixed vectors.
  `tools/cross_test.py` seals random backups (every length, passwords with accents and characters outside the BMP)
  that the core's `CrossTest` opens, and the core seals its own for `seedtag.py` to open.

NFC itself has no automated tests: there's no emulator support. Test on a real phone with a real tag, using a
throwaway mnemonic.

## Disclaimer

SeedTag comes **without any warranty**, and its developer is not responsible for any loss or damage from using it,
including a lost seed or lost funds. You use it at your own risk (see also the [licenses](#license)).

SeedTag is **beta** software, still in development, and has only been tested with NXP NTAG21x tags (NTAG213 and NTAG215). Other tag
brands and types may not work as described: test every tag (back up, check it, show its words) before relying on it, and
always keep another copy of your seed phrase.

**Make sure yourself that there's no malware on the phone before you enter a seed.** SeedTag defends against some
attacks by other apps (see the warnings above), but it can't cover every possible one: if the phone is compromised,
so may be your seed. The app shows this before a seed is entered, and on its About page.

## Support

SeedTag is free and has no ads. If you've found it useful, you can support its development with a
[donation](https://github.com/zivke/.github/blob/main/DONATE.md).

## License

- The app and everything else in this repository: [GNU GPL v3 or later](LICENSE) (`GPL-3.0-or-later`). You may use,
  share and change it, but anything you distribute that's based on it must be released under the same license, with
  its source. The exceptions are below and in [THIRD-PARTY.md](THIRD-PARTY.md), which lists what SeedTag includes by
  others: AndroidX, Compose, Kotlin and the icons under `Apache-2.0`, Bouncy Castle and the BIP39 wordlist under
  `MIT`. The app shows all of these licences in full under *About › Open-source licences*; the texts are in
  [LICENSES/](LICENSES).
- The five icons in `app/src/main/res/drawable/ic_*.xml` (all but the launcher icon): Google's
  [Material Symbols](https://github.com/google/material-design-icons), `Apache-2.0`. Each file names its source
  commit and what was changed.
- `tools/seedtag.py`: [BSD Zero Clause](tools/seedtag.py) (`0BSD`, the full text is in the file's header), so
  anyone can always use it to recover a tag, for any purpose. The BIP39 wordlist embedded in it is BIP-0039's,
  under the MIT License (also free for any purpose), with its notice next to it.
- [FORMAT.md](FORMAT.md) and the vector files it describes (`seedtag-v1-vectors.tsv`, `blob-text.tsv`,
  `password-variants.tsv`; each has a `.license` file): `0BSD` too, so anyone can write a decoder, under any
  license. `bip39-vectors.tsv` is Trezor's reference set (python-mnemonic, MIT).

Each source file names its license in an `SPDX-License-Identifier` line; files that can't (docs, data, images)
are listed in [REUSE.toml](REUSE.toml), in the [REUSE](https://reuse.software) layout, and `make check` checks that
every file is covered. See [changelog.md](changelog.md) for changes.
