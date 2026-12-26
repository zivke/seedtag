# Releasing SeedTag

Every step from the version bump to the published APK. Why each step is there and what the scripts check is in the
README: [Signing a release](README.md#signing-a-release) and [Build integrity](README.md#build-integrity). Releases
are made only by the maintainer; nothing here runs automatically.

| Where | What happens there |
|---|---|
| Dev container | Changelog, version, release commit, `make build`, test builds for the phone. Push `main` with VS Code. **No tags, no signing keys.** |
| GitHub Actions | Builds the unsigned APK of `main` (by hand) and of every pushed `v*` tag, and shows its SHA-256 (`build.yml`). Runs the tests on every branch push but docs-only ones, and weekly on `main` (`test.yml`, nothing built). |
| Release clone on the host (`~/seedtag-release`) | Review, signed tag, push of the tag, signing the CI-built APK, publishing. Cloned once; after that, never `git pull` there: `release-tag.sh` fetches `main` itself and shows it to you before anything is checked out. Never opened in a container. |
| Your phone | Release-candidate test, then the signed APK over the previous release. |

## Once: set up the host

**Tools on the host:**
- git 2.34 or later;
- OpenSSH's `ssh-keygen`;
- `unzip`, `iconv`, `awk`, `tr`, `sed` and a POSIX `sh` (all standard on Linux and macOS);
- `sha256sum`, or `shasum` on macOS;
- the Android SDK build-tools, for `apksigner` and `aapt2`, through `ANDROID_HOME` or on `PATH`, plus the JDK that
  `apksigner` needs;
- `adb`, to install on the phone;
- optionally `gh`, the GitHub CLI, to publish from the terminal.

**The Android release keystore:** the `.jks` file that signs every SeedTag APK. Its certificate digest is in
`tools/release-cert.sha256`, and the same in `seedtag.py` (`RELEASE_CERT_SHA256`, for `apk-cert`; the tests
check they agree):

```
29370bf9dc6a272f18b3fbac01837c262bcec4035de162dad4fc5175291ae82c
```

It stays on the host and never enters the container. Keep a backup somewhere else: without it, no update can ever be
installed over the app.

**The tag-signing key, its allowed-signers file and the release clone:**

```sh
# a signing key for releases only, with a passphrase; outside ~/.ssh (see below), never ssh-add it
mkdir -p ~/.keys && chmod 700 ~/.keys
ssh-keygen -t ed25519 -C "release signing" -f ~/.keys/seedtag-signing
# an allowed-signers file with only that key (git verify-tag accepts every key in it)
printf '%s namespaces="git" %s\n' "<your git email>" "$(cut -d' ' -f1,2 ~/.keys/seedtag-signing.pub)" \
    > ~/.ssh/release_allowed_signers

git clone https://github.com/zivke/seedtag.git ~/seedtag-release && cd ~/seedtag-release
git config gpg.format ssh
git config user.signingkey "$HOME/.keys/seedtag-signing.pub"
git config gpg.ssh.allowedSignersFile "$HOME/.ssh/release_allowed_signers"
git config tag.gpgSign true
```

Notes on this setup:
- **Local settings only:** all of these are set in the release clone, not with `--global`.
- **Keep the key out of every agent:** VS Code forwards the SSH agent into the container, so a key in it could sign a
  tag "as you" from there. Git reads the key file and asks for its passphrase instead. Make sure nothing loads it for
  you: `AddKeysToAgent` in `~/.ssh/config`, or a desktop keyring. GNOME's SSH agent (`SSH_AUTH_SOCK` under
  `/run/user/<uid>/gcr/` or `/keyring/`) offers every key in `~/.ssh` that has a `.pub` next to it and refuses
  `ssh-add -d`; that's why the key lives outside `~/.ssh`. Check with
  `ssh-add -L | grep -cF "$(cut -d' ' -f2 ~/.keys/seedtag-signing.pub)"`: it must print 0. `release-tag.sh` checks
  it too. A hardware key (`-t ed25519-sk`, a touch per signature) works too.
- **Other projects:** the same key and file can serve them, if they're released the same way, never from a container
  or CI.
- **On GitHub (Settings › SSH and GPG keys):** add `~/.keys/seedtag-signing.pub` as a **Signing Key**, so the tags
  show as verified. It grants no access.
- **Pushing from the host:** the release clone needs its own way to push the tag, HTTPS with your credential
  manager or an SSH login key.
- **Runners:** Settings › Actions › Runners lists no self-hosted runner. A job goes to any idle runner whose label
  matches, so one someone else added could build your tag (board F13): look at every release, before you push the tag
  and after its run (sections 3 and 4).

**After any fresh clone** of the release clone (a new machine, a deleted folder), it is on `main`, which the container
can write. Before running anything in `tools/`, check out the last release:

```sh
git verify-tag vX.Y.Z && git checkout vX.Y.Z
```

The first signed release is the exception (see below).

## 1. Prepare the release (dev container)

1. **Pick the version.** Read `## [Unreleased]` in `changelog.md` and apply the semver rules in CLAUDE.md
   (Conventions):
   - any `Added` entry is a MINOR release;
   - only fixes and changes are a PATCH;
   - something older versions can't read is a MAJOR (MINOR while 0.x).
2. **Test a release candidate on the phone.** `make build-test` builds the release build (R8 on), signed with the
   debug key; `make run-test` installs it. A phone with the release-signed app needs `make uninstall` first: the
   signatures differ. SeedTag stores nothing, so nothing is lost. Run:
   - the [short regression check](reports/2026-11-11-manual-test-plan.md#short-regression-check-for-every-release);
   - the test plan rows for what changed since the last release;
   - the **release blockers** below, every one.

   Record the results in the test plan, each with the date, the commit, the build type, the phone, the chip, the number
   of taps it took, and what differed from the row (board F14).

   **Release blockers** (board C16). These change chips for good or decide whether a backup is protected, so
   each must be ✔️ on two genuine NXP chips of every model it names (an NTAG213 and an NTAG215 at least) before a
   release that contains them; a ❌ or ⬜ here holds the release, whatever else passes:
   - 7.63 (make read-only on NXP chips);
   - 7.132–7.144 (protection by default: Back up, its last scan, copies);
   - 7.157–7.160 (the protection read from the chip, *Test the protection*, a cut-short switch-on repaired);
   - 7.161–7.163 (scans bound to the tag: a copy's last scan refuses the original);
   - 7.175 (a tampered tag refused by make read-only and protect) and 7.177 (a wipe during a protect scan);
   - 7.181, 7.182, 7.189 and 7.193–7.199 (the last taps, protection from page 2, a chip that couldn't be read, and
     what the fourth board changed in all of these);
   - 7.183 and 7.187 (typing words: they decide which seed is written).

   A result counts only if it was made with a release-test build of the code being released: a later change to
   `TagIo.kt`, `Protector.kt`, `ChipCheck.kt` or `TagFlow.kt` puts the rows that touch it back to ⬜.

   With this many unreleased changes, consider releasing in two steps: the start page and wording first,
   protection by default once its rows pass.
3. **The release commit.** Ask Claude for it, or do it yourself:
   - rename `[Unreleased]` to `[X.Y.Z] - YYYY-MM-DD`;
   - in `app/build.gradle.kts`, add 1 to `versionCode` and set `versionName` to `X.Y.Z`;
   - commit as "Release X.Y.Z";
   - `make build`, and note the SHA-256 it prints for `seedtag-unsigned.apk` and the commit it was built from (the
     release commit's full SHA).
4. **Push `main`** with VS Code's Source Control. Don't create or push any tag from the container. Push nothing
   after the release commit until its tag is pushed (step 3): step 2 builds the tip of `main`, and a later commit
   still has the same version and changelog.

## 2. Check CI before tagging

In the GitHub repository: Actions › build › **Run workflow** on `main`. When it's done, its summary shows the
SHA-256 of `seedtag-unsigned.apk` for the release commit.
- **Same as the container's `make build`:** the build is reproducible, so the tag's run will give the same hash.
- **Different:** stop and don't tag. Download the run's artifact, unzip both APKs and `diff -r` them (or use
  diffoscope), fix the cause, and make a new release commit.

## 3. Create and push the signed tag (release clone, host)

```sh
cd ~/seedtag-release
git describe --exact-match HEAD          # should name the last release tag
tools/release-tag.sh --dry-run --commit <release commit>   # every check and the review, no tag
tools/release-tag.sh --commit <release commit>             # the same, then: type the tag name, passphrase, push
```

`<release commit>` is the full SHA of the "Release X.Y.Z" commit from step 1. Without `--commit` the script tags the
tip of `main`; it refuses a commit whose parent already has the version, but name the commit anyway. Add
`--remote <name>` if the GitHub remote isn't `origin`. The script asks before every step. Read the review: it shows everything since the last signed release.
If the Gradle wrapper jar or `gradle-wrapper.properties` changed, it asks you to paste a checksum from
[gradle.org/release-checksums](https://gradle.org/release-checksums/): look it up in your browser. At
the end it offers to check out the new tag (say yes) and prints the commit to compare in the next step. If it stops,
its message says why and what to do.

**Just before you let it push the tag**, look at Settings › Actions › Runners on GitHub: no self-hosted runner.

**A changed `release-tag.sh` runs one release late.** The clone runs the copy from the last release tag, so changes
to the script are reviewed in the next release and first run in the one after. Until then, check by hand what the
new checks would have. **The first release after 0.4.2** is reviewed by 0.4.2's copy, which checks neither the
Gradle wrapper jar nor `gradle-wrapper.properties`, and that release changes the properties (Gradle 9.9). So look at
`git diff v0.4.2 <release commit> -- gradle/wrapper/ .gitattributes .gitmodules`:
- `distributionUrl` must point to `https://services.gradle.org/distributions/`, and `distributionSha256Sum` must be
  the checksum [gradle.org/release-checksums](https://gradle.org/release-checksums/) lists for that version and
  distribution (`-bin` or `-all`). Look it up in your browser.
- A changed `gradle-wrapper.jar` must match the "Wrapper JAR Checksum" there:
  `git show <release commit>:gradle/wrapper/gradle-wrapper.jar | sha256sum` (`shasum -a 256` on macOS).
- `.gitattributes`: 0.4.2's copy already refuses a filter; read anything else that changed.
- `.gitmodules`: there must be none. 0.4.2's copy doesn't yet refuse a submodule.

**Documents that steer someone** (board F32). Copies of the script up to 0.4.2's leave every `*.md` out of the short
review. A changed line there can steer the agent that writes the code, you, or an heir, so read
`git diff <last tag> <release commit> -- CLAUDE.md .claude RELEASING.md HEIR-SHEET.md`.

**What no copy of the script stops at**, in every release. The review's diff shows these, but nothing asks about
them, so check them yourself:
- **`gradle/verification-metadata.xml`, its `<configuration>` block** (the first dozen lines). A line there can turn
  checking off for whole groups of dependencies, and it's easy to miss among thousands of changed checksum lines.
  Compare the block on its own:
  `git show <rev>:gradle/verification-metadata.xml | sed -n '/<configuration>/,/<\/configuration>/p'` for the last
  release tag and for the release commit. Today it holds `verify-metadata` true, `verify-signatures` false, and
  trusts only `-javadoc` and `-sources` jars, which are never built into the APK.
- **`.devcontainer/Dockerfile` and `.devcontainer/lint-tools.txt`**: a changed base image digest
  (`FROM …@sha256:`), or a changed `CMDLINE_TOOLS_SHA256`, `ANDROID_JAR_SHA256`, `LAMBDA_STUBS_SHA256`,
  `AAPT2_SHA256`, `APKSIGNER_SHA256`, `APKSIGNER_JAR_SHA256`, `KTLINT_SHA256` or a hash in `lint-tools.txt`. The
  commit that changed one should say where the new value came from; check that it does. A new tools checksum should
  come with a new `CMDLINE_TOOLS_BUILD`, `ANDROID_PLATFORM`, `ANDROID_BUILD_TOOLS`, `KTLINT_VERSION` or tool
  version: a checksum that changed on its own is a red flag.

## 4. The tag's CI run

The pushed tag starts the workflow. Read this section from the release clone, now at the new tag. Open
`https://github.com/zivke/seedtag/actions/workflows/build.yml` by typing the address, and open the run of `vX.Y.Z`.
- **Event:** the header says *Triggered via push*. Not *pull request*, *manually* or anything else. If it was re-run,
  choose attempt #1 next to the run's name and read it there.
- **Commit, all 40 characters:** the 7 the header shows can be forged. Click them, copy the address of the page that
  opens, and give it to `sign-release.sh --run-commit` (section 5), which refuses any other commit or repository.
  Don't compare by eye, and don't use the summary's text or the artifact's name: the build writes those itself.
- **One run:** exactly one run for the tag. Several, or none, means stop.
- **GitHub's own machine:** Settings › Actions › Runners lists no self-hosted runner. Look before you push the tag and
  again now.
- **Download from this page only**, both the hash and the artifact.

What this leaves you trusting: GitHub, the two pinned actions, the downloads the build pins, and your own review of
the diff. A build of the tag on another machine, passed to `--expect`, removes GitHub from that list. Then:
- **Hash:** copy the SHA-256 from the summary. It should also equal the container's from step 1.
- **APK:** download the artifact (`seedtag-unsigned-<commit>.zip`) into the release clone and unzip it there; it
  holds `seedtag-unsigned.apk` and its `.sha256`.

## 5. Sign (release clone, host)

```sh
git describe --exact-match HEAD          # vX.Y.Z: the new tag
tools/sign-release.sh --expect <SHA-256 from the run> --run-commit '<address of its commit>' /path/to/release-key.jks
```

Leave `--run-commit` out only if the APK and its hash come from your own build on another machine; it then warns.

It checks the APK's SHA-256, the clone, the tag (signed with your key, unchanged on GitHub), the CI run's commit, the
commit the APK was built from and its permissions, all before `apksigner` asks for the keystore password. Then it signs with the
signature schemes named explicitly (v2 and v3; no v1, no v4 file), checks with `apksigner verify --min-sdk-version 26`
that the result has exactly those and one signer, refuses any certificate but the release one, runs
`seedtag.py apk-cert` on it (what the heir sheet has people run: it must say *OK*), and writes `seedtag.apk` and
`seedtag.apk.sha256`. If `apk-cert` refuses it, a new `apksigner` or AGP added something to the APK: find out what
before changing either.

## 6. Test the signed APK

Install it over the previous release on your phone, for example `adb install -r seedtag.apk` from the release
clone. It must install as an update: the same certificate as before. Run the short regression check again, on this
APK, and record it in the test plan.

## 7. Publish

For now, releases are published only as a **GitHub Release**. Publish from the release clone on the host, never
from the container: the files come from `sign-release.sh` there.

**With `gh`:**

```sh
cp tools/seedtag.py seedtag.py           # from the release clone, at the tag
sha256sum seedtag.apk seedtag.py         # both go into the notes
gh release create vX.Y.Z seedtag.apk seedtag.apk.sha256 seedtag.py --verify-tag --title "SeedTag X.Y.Z" --notes-file notes.md
```

`--verify-tag` refuses if the tag isn't on GitHub, so GitHub never creates a tag of its own.

**Or on the web:** Releases › Draft a new release:
1. Choose the existing tag `vX.Y.Z`. Never "create new tag".
2. Title: `SeedTag X.Y.Z`.
3. Notes: as below.
4. Attach `seedtag.apk`, `seedtag.apk.sha256` and `tools/seedtag.py`, then publish.

**The notes:**
- the changelog section, plus those of any versions that were never published (see below);
- the SHA-256 of `seedtag.apk`, from `seedtag.apk.sha256`, and of `seedtag.py`: both go on the heir sheet, which tells
  an heir to compare the two files with them before running either (board F9);
- the release certificate digest above, with "check it with `python3 -I -S seedtag.py apk-cert seedtag.apk` (or
  `apksigner verify --print-certs seedtag.apk`)" and "SeedTag isn't in any app store";
- the beta notice: it has been tested only with NXP NTAG21x tags (NTAG213 and NTAG215).

**Then check what GitHub serves.** Download `seedtag.apk` from the release page, run
`python3 -I -S seedtag.py apk-cert` on it (*OK*) and compare its SHA-256 with your `seedtag.apk.sha256`. The container has your GitHub credentials, so it could replace a release asset later. The
published hash and certificate digest are what let anyone, you included, notice that. Keep your copies of
`seedtag.apk` and `seedtag.apk.sha256`.

## 8. After the release

- **Stay at the new tag:** leave the release clone checked out at it. It's where the next review starts, and the copy
  of `release-tag.sh` the next release runs.
- **Test plan:** commit the results recorded in it.
- **Changelog:** new changes go under a fresh `## [Unreleased]` at the top of `changelog.md`.

## The first signed release (0.4.2)

Tags up to `v0.3.0` aren't signed; 0.4.0 and 0.4.1 were never tagged or published. So for 0.4.2:

1. **Set up the host** as above. The fresh release clone is on `main`, and that's correct this one time:
   `v0.3.0` doesn't contain `release-tag.sh`. Read `tools/release-tag.sh` there before running it.
2. **Find the commit 0.3.0 was built from.** Check the 0.3.0 APK you signed or installed, your own copy, not one from
   the container's folder:

   ```sh
   apksigner verify --print-certs seedtag-0.3.0.apk | grep 'SHA-256'           # the digest above
   unzip -p seedtag-0.3.0.apk META-INF/version-control-info.textproto          # revision: "…"
   ```

   The signed 0.3.0 APK in the dev folder records `a8bff1674849bda3c24223ce24b6b33c986d5ffd`. That's 17 commits after
   the `v0.3.0` tag (`38cb4db…`).
3. **Run with `--bootstrap`.** If your APK shows that commit too:

   ```sh
   tools/release-tag.sh --dry-run --bootstrap a8bff1674849bda3c24223ce24b6b33c986d5ffd \
       --commit a23c13eedcb5de02559b196bd894875f06f6789b
   tools/release-tag.sh --bootstrap a8bff1674849bda3c24223ce24b6b33c986d5ffd \
       --commit a23c13eedcb5de02559b196bd894875f06f6789b
   ```

   If it shows `38cb4db…`, use `--bootstrap v0.3.0` instead. The script shows the commit and asks you to type its
   first 12 characters, after checking it against your evidence. `a23c13e…` is the "Release 0.4.2" commit. The
   script that runs here is 0.4.2's, which doesn't yet refuse a later commit, so `--commit` is what makes sure the
   tag lands on it.
4. **Steps 4–8 as usual.** The release notes should include the 0.4.0 and 0.4.1 sections of the changelog: anyone
   updating comes from 0.3.0.
5. **From now on,** the clone sits at `v0.4.2`, signed with your key, and later releases need no `--bootstrap`.

## If something goes wrong

- **CI's hash differs from the container's:** don't sign. Compare the two APKs and find out why first.
- **`sign-release.sh` says the CI run's commit isn't the tag's:** first make sure you copied the address from the run
  page's header. If you did, that run built other code: don't use its APK, and find out who started it.
- **A wrong commit was tagged and pushed, or a release was published with a problem:** don't move, delete or reuse a
  tag that was pushed. Fix it on `main` and release the next PATCH version.
- **A script stops or is interrupted:** its message says what exists at that point (for example a local tag that
  wasn't pushed) and what to do.
- **`sign-release.sh` deleted its output:** it was signed with another certificate (check which keystore and alias
  you gave it), or not with exactly the schemes above and one signer (the message names what's missing: an old
  build-tools `apksigner` may not know v3).

## Other channels (not set up)

If SeedTag is published elsewhere later, these change the steps above:

- **Google Play:**
  - Play expects an Android App Bundle, so the build would need a bundle target.
  - With Play App Signing, Google signs what users install, so the certificate digest differs from the one above.
    A Play install and a GitHub APK can then never update each other, and the published digest has to say which
    channel it belongs to.
- **F-Droid:**
  - F-Droid builds from source and normally signs with its own key: the same split as with Play.
  - Because SeedTag's release build is reproducible, F-Droid can instead check its build against the APK signed
    here and ship that one, so one certificate covers both channels.
  - It needs F-Droid metadata in the repository and stable tags. Both already fit this flow.

Whatever the channel, the APK must come out of this flow (tag, CI, `sign-release.sh`) or an independent build of the
same tag, never out of the dev container.
