#!/bin/sh
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 zivke
# Signs the release APK with the release key. Run it OUTSIDE the dev container, on the machine
# that holds the key, in the release clone (README, "Signing a release") checked out at the release
# tag: the key and its password never enter the container, and the script that handles them isn't
# one the container could edit.
#
#   tools/sign-release.sh (--expect <sha256> | --no-expect) [--run-commit <address>] [--no-verify-tag]
#                         [--no-remote-check] [--remote <name>] <keystore> [key alias]
#
# Before anything touches the key, it checks:
# - --expect: seedtag-unsigned.apk has this SHA-256. Usually the APK and the hash both come from the
#   GitHub Actions run of the release tag, so this only proves you have the file that run built; what
#   ties that run to your tag is GitHub's run page: the push of the tag, at this commit (--run-commit). A hash from a second, independent build (`make build` in a fresh
#   clone on another machine) proves more. It's required; --no-expect skips it, with a warning.
# - The clone has no uncommitted changes, and HEAD is exactly the tag v<versionName>. The tag is
#   signed with the key in this clone's user.signingkey (compared by fingerprint, not just "a key
#   git verify-tag accepts"), made outside the container, and carries the message "SeedTag X.Y.Z".
#   --no-verify-tag skips the signature check, with a warning, e.g. for a first try.
# - The tag on the remote (--remote, default origin) is still this one right now. That catches a tag
#   that was moved or deleted and not put back; it can't see one moved, built and restored.
#   --no-remote-check skips it, with a warning, e.g. offline.
# - The APK says it was built from HEAD (META-INF/version-control-info.textproto).
# - --run-commit: the address of the CI run's commit, copied from the page that opens when you click the commit in the
#   run page's header, is this repository's commit HEAD, all 40 characters. Not from the run's summary, which the
#   build writes itself. Without it there's a warning: right only if --expect is from your own independent build. It
#   can't see that you copied it from the right run, nor that the run was a push (RELEASING.md, section 4).
# - The permissions (check-apk.sh).
#
# Reads seedtag-unsigned.apk (downloaded from the tag's CI run), writes seedtag.apk and its checksum in
# seedtag.apk.sha256. apksigner asks for the keystore password. The result must be signed with the
# certificate whose SHA-256 is in tools/release-cert.sha256, or it's deleted. Needs git, unzip,
# ssh-keygen, sha256sum (or shasum) and the Android build-tools (apksigner, aapt2), from ANDROID_HOME
# or on PATH.
#
# Review what changed since the last release before running this with your key, in this clone:
# git diff <previous tag>..<this tag> (the source, and this script, check-apk.sh and the CI workflow).
set -eu

usage="usage: tools/sign-release.sh (--expect <sha256> | --no-expect) [--run-commit <address>] [--no-verify-tag] [--no-remote-check] [--remote <name>] <keystore> [key alias]"
EXPECT=""
NO_EXPECT=0
RUN_COMMIT=""
VERIFY_TAG=1
REMOTE_CHECK=1
REMOTE=origin
while [ $# -gt 0 ]; do
    case "$1" in
        --expect)
            EXPECT="$(printf '%s' "${2:?--expect needs the SHA-256 from the CI run, or of an independent build}" | tr 'A-F' 'a-f')"; shift 2
            ;;
        --no-expect)
            NO_EXPECT=1; shift
            ;;
        --run-commit)
            RUN_COMMIT="${2:?--run-commit needs the address of the commit the CI run built}"; shift 2
            ;;
        --no-verify-tag)
            VERIFY_TAG=0; shift
            ;;
        --no-remote-check)
            REMOTE_CHECK=0; shift
            ;;
        --remote)
            REMOTE="${2:?--remote needs a name}"; shift 2
            ;;
        --*)
            echo "Unknown option $1. $usage" >&2; exit 2
            ;;
        *) break ;;
    esac
done
KS="${1:?$usage}"
ALIAS="${2:-}"
if [ -z "$EXPECT" ] && [ "$NO_EXPECT" = 0 ]; then
    echo "Give --expect <SHA-256 from the CI run of the release tag>, or --no-expect. $usage" >&2
    exit 2
fi
IN="${IN:-seedtag-unsigned.apk}"
OUT="${OUT:-seedtag.apk}"
unset CDPATH
HERE="$(cd -- "$(dirname -- "$0")" && pwd)"
# Nothing from the environment decides which repository or config git uses; no hooks, no fsmonitor.
unset GIT_DIR GIT_WORK_TREE GIT_INDEX_FILE GIT_OBJECT_DIRECTORY GIT_ALTERNATE_OBJECT_DIRECTORIES \
    GIT_COMMON_DIR GIT_ATTR_SOURCE GIT_NAMESPACE GIT_CEILING_DIRECTORIES GIT_CONFIG GIT_CONFIG_PARAMETERS GIT_CONFIG_COUNT
git() { command git -c core.hooksPath=/dev/null -c core.fsmonitor=false "$@"; }

SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
# shellcheck disable=SC2012 # the SDK's folder names are version numbers
BUILD_TOOLS="${BUILD_TOOLS:-$(ls -d "$SDK"/build-tools/*/ 2>/dev/null | sort -V | tail -n 1)}"
BUILD_TOOLS="${BUILD_TOOLS%/}"
if [ -x "$BUILD_TOOLS/apksigner" ]; then
    APKSIGNER="$BUILD_TOOLS/apksigner"
elif command -v apksigner >/dev/null 2>&1; then
    APKSIGNER="$(command -v apksigner)"
else
    echo "Missing: apksigner (set ANDROID_HOME, or put the Android build-tools on PATH)" >&2; exit 1
fi
for tool in git unzip ssh-keygen; do
    command -v "$tool" >/dev/null 2>&1 || {
        echo "Missing: $tool" >&2; exit 1
    }
done
if command -v sha256sum >/dev/null 2>&1; then
    sha256() { sha256sum "$@"; }
elif command -v shasum >/dev/null 2>&1; then
    sha256() { shasum -a 256 "$@"; }
else
    echo "Missing: sha256sum or shasum" >&2; exit 1
fi

[ -f "$IN" ] || {
    echo "Missing: $IN (download it from the tag's CI run into $(pwd))" >&2; exit 1
}

# 1. The independent build.
got="$(sha256 "$IN" | cut -d' ' -f1)"
if [ -n "$EXPECT" ]; then
    if [ "$got" != "$EXPECT" ]; then
        echo "!! $IN has SHA-256 $got," >&2
        echo "!! but --expect is $EXPECT. Not signing." >&2
        echo "!! Find out what differs first (unzip both and diff -r, or diffoscope)." >&2
        exit 1
    fi
    echo ">> $IN has the expected SHA-256 ($got)"
else
    echo "!! --no-expect: $IN ($got) wasn't compared with any expected SHA-256." >&2
    echo "!! See \"Build integrity\" in README.md." >&2
fi

# 2. This clone: clean, at a release tag, signed by you. The apk files themselves are ignored by git.
REPO="$(git -C "$HERE" rev-parse --show-toplevel)"
if [ -n "$(git -C "$REPO" status --porcelain --untracked-files=no)" ]; then
    echo "!! $REPO has uncommitted changes (git status). Sign in the release clone, clean, at the release tag." >&2
    exit 1
fi
HEAD_SHA="$(git -C "$REPO" rev-parse HEAD)"
# The tag is v<versionName> of this commit, not whatever v* tag happens to point here too.
ver="$(git -C "$REPO" show HEAD:app/build.gradle.kts | sed -n 's/^[[:space:]]*versionName[[:space:]]*=[[:space:]]*"\([0-9]*\.[0-9]*\.[0-9]*\)"[[:space:]]*$/\1/p')"
[ "$(printf '%s\n' "$ver" | grep -c .)" = 1 ] || {
    echo "!! Can't read one versionName X.Y.Z from app/build.gradle.kts at HEAD." >&2
    exit 1
}
TAG="v$ver"
if [ "$(git -C "$REPO" rev-parse --verify --quiet "refs/tags/$TAG^{commit}")" != "$HEAD_SHA" ]; then
    echo "!! HEAD ($HEAD_SHA, versionName $ver) isn't the tag $TAG. Check out the release tag first." >&2
    exit 1
fi
if [ "$VERIFY_TAG" = 1 ]; then
    # Signed with the key in user.signingkey: its fingerprint, not just any key in allowed_signers.
    sk="$(git -C "$REPO" config --path user.signingkey || true)"
    case "$sk" in
        key::*) pub="${sk#key::}" ;;
        "ssh-"*" "* | "ecdsa-"*" "* | "sk-"*" "*) pub="$sk" ;;
        "") pub="" ;;
        *) pub="$(head -n 1 "$sk" 2>/dev/null || true)" ;;
    esac
    fp="$(printf '%s\n' "$pub" | ssh-keygen -lf - 2>/dev/null | awk '{ print $2 }')" || fp=""
    if [ -z "$fp" ]; then
        echo "!! No release signing key: set user.signingkey in $REPO to its public key (README," >&2
        echo "!! \"Signing a release\"), or pass --no-verify-tag." >&2
        exit 1
    fi
    vt="$(git -C "$REPO" verify-tag "refs/tags/$TAG" 2>&1 | LC_ALL=C tr -d '\000-\010\013-\037\177')" || true
    obj="$(git -C "$REPO" cat-file tag "refs/tags/$TAG" 2>/dev/null || true)"
    name="$(printf '%s\n' "$obj" | sed -n 's/^tag //p' | head -n 1)"
    msg="$(printf '%s\n' "$obj" | sed -n '/^$/{n;p;q;}')"
    if [ "$name" != "$TAG" ] || [ "$msg" != "SeedTag $ver" ] || ! printf '%s\n' "$vt" | awk -v f="$fp" '/^Good "git" signature/ && $NF == f { g = 1 } END { exit !g }'; then
        echo "!! $TAG isn't a tag signed with the release signing key $fp:" >&2
        printf '%s\n' "$vt" | sed 's/^/!!   /' >&2
        echo "!! Create release tags with tools/release-tag.sh outside the container (README.md), or pass --no-verify-tag." >&2
        exit 1
    fi
    echo ">> $TAG is signed with $fp"
else
    echo "!! --no-verify-tag: the signature on $TAG wasn't checked." >&2
fi
if [ "$REMOTE_CHECK" = 1 ]; then
    there="$(git -C "$REPO" ls-remote --tags "$REMOTE" "refs/tags/$TAG")" || {
        echo "!! Can't reach $REMOTE to check its $TAG; pass --no-remote-check to skip that." >&2
        exit 1
    }
    there="$(printf '%s\n' "$there" | awk -v r="refs/tags/$TAG" '$2 == r { print $1 }')"
    if [ "$there" != "$(git -C "$REPO" rev-parse "refs/tags/$TAG")" ]; then
        echo "!! $TAG on $REMOTE is ${there:-missing}, not the tag here: something moved or deleted it, so" >&2
        echo "!! the CI run may have built other code. Not signing." >&2
        exit 1
    fi
    echo ">> $TAG on $REMOTE is this tag"
else
    echo "!! --no-remote-check: $TAG on $REMOTE wasn't compared with this one." >&2
fi

# 3. The CI run was of this commit (board F2). The commit recorded in the APK (below) is written by that build, so it
# can't show that.
if [ -n "$RUN_COMMIT" ]; then
    url="$(git -C "$REPO" remote get-url "$REMOTE" 2>/dev/null || true)"
    slug="$(printf '%s\n' "$url" | sed -nE 's#^(https://github\.com/|git@github\.com:|ssh://git@github\.com/)([^/]+/[^/]+)/?$#\2#p' | sed 's/\.git$//')"
    if [ -z "$slug" ]; then
        echo "!! --run-commit: $REMOTE isn't a GitHub address this script knows (${url:-no such remote}). Not signing." >&2
        exit 1
    fi
    if [ "$RUN_COMMIT" != "https://github.com/$slug/commit/$HEAD_SHA" ]; then
        echo "!! The CI run's commit is $RUN_COMMIT," >&2
        echo "!! but $TAG is https://github.com/$slug/commit/$HEAD_SHA. Not signing." >&2
        echo "!! Give the whole address of the page that opens when you click the commit in the run page's header. If it is" >&2
        echo "!! that, the run built other code: don't use its APK." >&2
        exit 1
    fi
    echo ">> The CI run's commit is $TAG's, all 40 characters"
else
    echo "!! No --run-commit: if $IN is from a CI run, nothing here checked that the run was of $TAG (RELEASING.md, section 4)." >&2
fi

# 4. The APK was built from this commit.
built="$(unzip -p "$IN" META-INF/version-control-info.textproto 2>/dev/null | sed -n 's/^ *revision: "\([0-9a-f]*\)".*/\1/p')"
if [ "$built" != "$HEAD_SHA" ]; then
    echo "!! $IN was built from commit ${built:-(unknown)}, but $TAG is $HEAD_SHA. Not signing." >&2
    echo "!! If $IN is a newer release, check out its tag first (git checkout vX.Y.Z) and run again." >&2
    exit 1
fi
echo ">> $IN was built from $TAG ($HEAD_SHA)"

# 5. Permissions.
"$HERE/check-apk.sh" --unsigned "$IN" >/dev/null

rm -f "$OUT" "$OUT.sha256"
# The schemes spelled out rather than left to apksigner's defaults, which follow minSdk and the build-tools
# version (board B18): v2 and v3 as every release so far, no v1 (JAR signing: minSdk 26 doesn't need it), no
# separate v4 file. POSIX sh has no arrays (dash is /bin/sh on Debian and Ubuntu): the flags go in "$@".
set -- --v1-signing-enabled false --v2-signing-enabled true --v3-signing-enabled true --v4-signing-enabled false \
    --ks "$KS"
if [ -n "$ALIAS" ]; then
    set -- "$@" --ks-key-alias "$ALIAS"
fi
"$APKSIGNER" sign "$@" --out "$OUT" "$IN"
rm -f "$OUT.idsig"

# One signer, v2 and v3, and valid for every Android version SeedTag installs on (minSdk 26).
schemes="$("$APKSIGNER" verify -v --min-sdk-version 26 "$OUT" |
    grep -E '^(Verified using v[1-4] scheme|Number of signers)' || true)"
for want in 'v1 scheme (JAR signing): false' 'v2 scheme (APK Signature Scheme v2): true' \
    'v3 scheme (APK Signature Scheme v3): true' 'Number of signers: 1'; do
    if ! printf '%s\n' "$schemes" | grep -qF "$want"; then
        rm -f "$OUT"
        echo "!! The signed APK doesn't have \"$want\" (apksigner verify -v --min-sdk-version 26). Deleted $OUT." >&2
        exit 1
    fi
done

expected="$(tr -d ' \n' <"$HERE/release-cert.sha256")"
actual="$("$APKSIGNER" verify --print-certs "$OUT" | sed -n 's/^Signer #1 certificate SHA-256 digest: //p')"
if [ "$actual" != "$expected" ]; then
    rm -f "$OUT"
    echo "!! Signed with certificate $actual, but the release certificate is $expected. Deleted $OUT." >&2
    exit 1
fi
# What the heir sheet has people run before they install it: a release it refuses would strand them (board F1). It
# accepts one layout only, so a new apksigner or AGP that adds a signature block shows up here.
if command -v python3 >/dev/null 2>&1; then
    if ! python3 -I -S "$HERE/seedtag.py" apk-cert "$OUT"; then
        rm -f "$OUT"
        echo "!! seedtag.py apk-cert refuses the signed APK (above), so nobody could check it. Deleted $OUT." >&2
        exit 1
    fi
else
    echo "!! No python3 here: before publishing, run python3 -I -S seedtag.py apk-cert $OUT somewhere. It must say OK." >&2
fi
"$HERE/check-apk.sh" "$OUT"
sha256 "$OUT" >"$OUT.sha256"
echo ">> $OUT is signed with the release key. Publish $OUT.sha256 and the certificate digest with it."
