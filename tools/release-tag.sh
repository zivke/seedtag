#!/bin/sh
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 zivke
# Creates, signs, verifies and pushes a release tag, showing everything first and asking before each
# step that changes anything. Run it on the HOST, in the release clone (~/seedtag-release), never in the
# dev container or in the folder it mounts (README, "Signing a release").
#
#   tools/release-tag.sh [--dry-run] [--commit <rev>] [--remote <name>] [--bootstrap <vX.Y.Z | commit>]
#
#   --commit     what to tag: the release commit (default: <remote>/main). The version comes from versionName
#                in that commit, and its parent must have an older one.
#   --remote     default origin
#   --dry-run    all the checks and the review, then stop before creating the tag
#   --bootstrap  only for the first signed release: review against <vX.Y.Z> although it isn't signed with
#                your release key, and run although the checkout isn't such a tag (read this script first).
#                You confirm that tag's commit from evidence of your own, e.g. the APK you signed. If that
#                evidence shows another commit than the tag (the APK was built later), give the commit's
#                full 40-character SHA instead of the tag.
#
# Everything on GitHub is treated as untrusted (the dev container can push as you), so:
# - It fetches only main, never tags. The previous release, the start of the review, is the newest vX.Y.Z
#   tag in the history of the commit that is signed with your release key; others are listed and ignored.
# - "Signed" means signed with the key in user.signingkey (its fingerprint), with the tag's own name and
#   the message "SeedTag X.Y.Z" inside. gpg.ssh.allowedSignersFile must list only that key, so that a plain
#   git verify-tag, which you run by hand after a fresh clone (README), accepts nothing else either.
# - The script that runs is the one checked out here, and that must be a release tag signed with your key:
#   a new version of this script shows up in the review instead of running unreviewed. Never pull main here.
# - Commit messages and diffs are shown with control characters removed or marked (<CR>, <C1>, <bidi>,
#   <inv> for invisible characters), so they can't redraw the terminal or hide code.
# - git runs without hooks or fsmonitor, and refs are always given in full (refs/tags/…, refs/remotes/…).
#
# Steps:
#  1. This clone: not a container, clean, checked out at a signed release, signing set up (gpg.format ssh,
#     a signing key that isn't in the SSH agent and is the only key in gpg.ssh.allowedSignersFile, both
#     files outside the clone). Warns about git config and environment that choose programs git runs.
#  2. Fetch main (objects checked with fsck). Show the commit to tag, its version and the previous release;
#     refuse if the tag exists, the commit isn't on <remote>/main or isn't the one that set the version (its
#     parent has it already), the version isn't newer, the changelog has no section for it, versionCode
#     didn't go up, it contains a submodule, or a .gitattributes in it
#     sets a filter or a bare diff attribute.
#  3. Review, each part on request in your pager: the commits, the changelog section, everything except the
#     app's source code and docs, the whole diff. Refuses undiffable (binary) changes except art/*.png and
#     the Gradle wrapper jar, whose checksum you paste from gradle.org, and a diff with NUL bytes (a binary
#     shown as text). A changed gradle-wrapper.properties must name a release on services.gradle.org, and you
#     paste its checksum too; warns about bidirectional-text, invisible and other control characters, and shows
#     added lines (outside *.md) with letters that look like Latin ones.
#  4. Type the tag name to create the signed tag; it must verify with your key.
#  5. Confirm to push the tag (only the tag); otherwise offer to delete it again.
#  6. Optionally check out the tag; print the next steps (CI run of exactly this commit, sign-release.sh).
set -eu

# Cleared: what lets the environment choose the repository, its objects, attributes, extra config and diff
# programs. Not cleared: the programs git and ssh run and the config files git reads (GIT_SSH, GIT_SSH_COMMAND,
# GIT_PROXY_COMMAND, GIT_ASKPASS, SSH_ASKPASS, SSH_ASKPASS_REQUIRE, GIT_EXEC_PATH, GIT_CONFIG_GLOBAL,
# GIT_CONFIG_SYSTEM; step 1 warns if they're set), and PATH, HOME, the pager and the SSH agent, which come from
# your shell as for any command.
unset GIT_DIR GIT_WORK_TREE GIT_INDEX_FILE GIT_OBJECT_DIRECTORY GIT_ALTERNATE_OBJECT_DIRECTORIES \
    GIT_COMMON_DIR GIT_ATTR_SOURCE GIT_NAMESPACE GIT_CEILING_DIRECTORIES GIT_CONFIG GIT_CONFIG_PARAMETERS GIT_CONFIG_COUNT \
    GIT_EXTERNAL_DIFF GIT_DIFF_OPTS
# No hooks (fetch, tag, push and checkout would run them) and no fsmonitor program.
git() { command git -c core.hooksPath=/dev/null -c core.fsmonitor=false "$@"; }

unset CDPATH
usage="usage: tools/release-tag.sh [--dry-run] [--commit <rev>] [--remote <name>] [--bootstrap <vX.Y.Z | commit>]"
DRY=0
REV=""
REMOTE=origin
BOOT=""
while [ $# -gt 0 ]; do
    case "$1" in
        --dry-run)
            DRY=1; shift
            ;;
        --commit)
            REV="${2:?--commit needs a revision}"; shift 2
            ;;
        --remote)
            REMOTE="${2:?--remote needs a name}"; shift 2
            ;;
        --bootstrap)
            BOOT="${2:?--bootstrap needs the previous release: its tag vX.Y.Z or its full commit SHA}"; shift 2
            ;;
        -h | --help)
            awk 'NR > 3 && /^#/ { sub(/^# ?/, ""); print; next } NR > 3 { exit }' "$0"; exit 0
            ;;
        *)
            echo "Unknown argument $1. $usage" >&2; exit 2
            ;;
    esac
done

if [ -t 1 ]; then
    B="$(printf '\033[1m')"
    R="$(printf '\033[31m')"
    G="$(printf '\033[32m')"
    Y="$(printf '\033[33m')"
    N="$(printf '\033[0m')"
else
    B=""
    R=""
    G=""
    Y=""
    N=""
fi
say() { printf '%s\n' "$*"; }
ok() { printf '%s✓%s %s\n' "$G" "$N" "$*"; }
warn() { printf '%s!%s %s\n' "$Y" "$N" "$*"; }
die() {
    printf '%s✗ %s%s\n' "$R" "$*" "$N" >&2; exit 1
}
step() { printf '\n%s== %s%s\n' "$B" "$*" "$N"; }
# The answer has to be typed: y or yes.
ask() {
    printf '%s%s%s [y/N] ' "$B" "$1" "$N"
    read -r answer || answer=""
    case "$answer" in y | Y | yes | YES) return 0 ;; *) return 1 ;; esac
}
must() { ask "$1" || die "Stopped. Nothing was changed${2:-}."; }
# Text from the repository (commit messages, names, diffs) goes through this before it reaches the
# terminal, which is assumed to be UTF-8. C0 controls except tab and newline are removed, and so are byte
# sequences iconv rejects as UTF-8 (stray continuation bytes, truncated sequences; glibc lets a few
# out-of-range ones through, which a UTF-8 terminal shows as replacement characters). Then, nothing removed
# can join its neighbours into a new control: a CR at a line's end goes (CRLF files), any other CR is shown as <CR> (code after
# it is a new line to compilers but not on screen), C1 controls (U+0080-U+009F) as <C1>,
# bidirectional-text controls and marks as <bidi>, and invisible or blank characters as <inv>.
# Bidirectional controls and marks: U+200E, U+200F, U+202A-202E, U+2066-2069, U+061C.
BIDI_RE='\342\200[\216\217\252-\256]|\342\201[\246-\251]|\330\234'
# Invisible or blank: U+00AD, U+034F, U+115F, U+1160, U+180E, U+200B-200D, U+2028, U+2029, U+2060-2065,
# U+206A-206F, U+2800, U+3164, U+FEFF, U+FFA0, tag characters U+E0000-E007F.
INV_RE='\302\255|\315\217|\341\205[\237\240]|\341\240\216|\342\200[\213-\215\250\251]|\342\201[\240-\245\252-\257]|\342\240\200|\343\205\244|\357\273\277|\357\276\240|\363\240[\200\201][\200-\277]'
# Letters that look like Latin ones: IPA (U+0250-02AF), U+0340-05BF (Greek, Cyrillic, Armenian), fullwidth
# forms (U+FF00-FF7F), mathematical letters (U+1D000-1DFFF).
LOOK_RE='\311[\220-\277]|\312[\200-\257]|[\315-\326][\200-\277]|\357[\274\275][\200-\277]|\360\235[\200-\277][\200-\277]'
clean() {
    LC_ALL=C tr -d '\000-\010\013\014\016-\037\177' | iconv -c -f UTF-8 -t UTF-8 2>/dev/null |
        LC_ALL=C awk -v bidi="$BIDI_RE" -v inv="$INV_RE" '{ sub(/\r$/, ""); gsub(/\r/, "<CR>"); gsub(/\302[\200-\237]/, "<C1>")
            gsub(bidi, "<bidi>"); gsub(inv, "<inv>"); print }'
}
is_release() { printf '%s\n' "$1" | grep -qxE 'v[0-9]+\.[0-9]+\.[0-9]+'; }
short() { git rev-parse --short "$1"; }
subject() { git log -1 --no-color --format="${2:-%h %s}" --date=short "$1" | clean; }

TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT
# What an interrupt leaves behind, updated around the steps that change something.
state="Nothing was changed."
interrupted() {
    printf '\n%s\n' "${R}✗ Interrupted. $state$N" >&2; exit 130
}
trap interrupted INT TERM HUP
PG="$(git var GIT_PAGER 2>/dev/null || echo less)"
# page <command…>: runs it into a file (so a failure is noticed, and quitting the pager early doesn't kill
# the script), then shows it cleaned in your pager.
page() {
    "$@" >"$TMP/page" || die "Failed: $*"
    trap '' INT
    if clean <"$TMP/page" | LESS="${LESS-FRX}" sh -c "$PG"; then :; else
        case $? in 126 | 127)
            warn "The pager ($PG) didn't start; here it is without one."
            clean <"$TMP/page"
            ;;
        esac
    fi
    trap interrupted INT
}

# ---- 1. this clone ---------------------------------------------------------------------------------
step "1. This clone"
[ -t 0 ] || die "Run it in a terminal: it asks before every step."
[ "$(printf 'a\342\200\256\302\302\233\233\033[1mb\rc\342\200\217d\342\200\213e\330\234f\357\273\277g\363\240\201\201h\r\n' | clean)" \
    = "a<bidi><C1>[1mb<CR>c<bidi>d<inv>e<bidi>f<inv>g<inv>h" ] ||
    die "This system's tr, iconv or awk ($(command -v awk)) can't filter bytes as needed; try others on PATH."
if [ -f /.dockerenv ] || [ -f /run/.containerenv ] || [ -n "${REMOTE_CONTAINERS:-}${CODESPACES:-}${DEVCONTAINER:-}" ]; then
    die "This looks like a container. Run it on the host, in the release clone (README, \"Signing a release\")."
fi
case "$0" in /*) self="$0" ;; *) self="$PWD/$0" ;; esac
ROOT="$(git rev-parse --show-toplevel 2>/dev/null)" || die "Not in a git repository."
cd "$ROOT"
case "$ROOT" in /workspaces/*) die "$ROOT is a dev container path. Use the separate release clone." ;; esac
[ "$(git hash-object --no-filters -- "$self" 2>/dev/null)" = "$(git rev-parse --verify --quiet HEAD:tools/release-tag.sh)" ] ||
    die "$0 isn't tools/release-tag.sh as committed at HEAD in $ROOT. Run that one: cd $ROOT && tools/release-tag.sh"
[ -f tools/sign-release.sh ] && [ -f app/build.gradle.kts ] || die "$ROOT isn't a SeedTag clone."
git --version | awk '{ split($3, v, "."); exit !(v[1] > 2 || (v[1] == 2 && v[2] >= 34)) }' ||
    die "git 2.34 or later is needed for SSH signatures ($(git --version))."
is_sha() { printf '%s\n' "$1" | grep -qxE '[0-9a-f]{40}'; }
[ -n "$BOOT" ] && ! is_release "$BOOT" && ! is_sha "$BOOT" && die "--bootstrap needs a vX.Y.Z tag or a full 40-character commit SHA, not $BOOT."
say "Clone:          $ROOT"
say "Pager:          $PG"
[ -z "$(git status --porcelain --untracked-files=no)" ] || die "Uncommitted changes (git status). The release clone must be clean."
# shellcheck disable=SC2010 # hook names are plain, and git runs no others
hooks="$(ls "$(git rev-parse --git-common-dir)/hooks" 2>/dev/null | grep -v '\.sample$' || true)"
# shellcheck disable=SC2116,SC2086 # unquoted on purpose: one line, whatever hooks there are
[ -z "$hooks" ] || warn "Hooks in .git/hooks: $(echo $hooks). They don't run here, but a fresh clone has none: check them."
command git config --get-regexp '^(core\.hookspath|core\.sshcommand|gpg\.ssh\.program|gpg\.program|remote\..*\.pushurl|url\..*\.(push)?insteadof|core\.gitproxy|core\.askpass|core\.attributesfile|remote\..*\.(uploadpack|receivepack))$' \
    >"$TMP/cfg" || true
[ ! -s "$TMP/cfg" ] || warn "Set in git config, choosing programs git runs or where it fetches and pushes:
$(clean <"$TMP/cfg" | sed 's/^/  /')
  Expected only if you set them yourself."
envset=""
for v in GIT_SSH GIT_SSH_COMMAND GIT_PROXY_COMMAND GIT_ASKPASS SSH_ASKPASS SSH_ASKPASS_REQUIRE GIT_EXEC_PATH \
    GIT_CONFIG_GLOBAL GIT_CONFIG_SYSTEM; do
    eval "isset=\${$v+x} val=\${$v-}"
    # shellcheck disable=SC2154 # eval sets val
    [ -z "$isset" ] || envset="$envset
  $v=$val"
done
[ -z "$envset" ] || warn "Set in the environment, choosing programs git or ssh run (one may be handed the signing
  key's passphrase) or the config files git reads:$(printf '%s\n' "$envset" | clean)
  Expected only if you set them yourself. A VS Code terminal sets GIT_ASKPASS: use a plain terminal."

[ "$(git config gpg.format || true)" = ssh ] || die "gpg.format isn't ssh here: git config gpg.format ssh"
# outside_clone <file> <setting>: the file must not be in this clone, where a checkout could replace it.
outside_clone() {
    [ ! -L "$1" ] || die "$2 ($1) is a symbolic link, which could point into this clone. Use the file itself."
    _d="$(cd -P -- "$(dirname -- "$1")" && pwd -P)" || die "Can't find the folder of $2 ($1)."
    case "$_d/" in "$(pwd -P)"/*) die "$2 ($1) is inside this clone, where a checkout (step 6) could
  replace it. Keep it outside the clone." ;; esac
}
sk="$(git config --path user.signingkey || true)"
case "$sk" in
    "") die "No user.signingkey: git config user.signingkey \"\$HOME/.keys/seedtag-signing.pub\"" ;;
    key::* | "ssh-"*" "* | "ecdsa-"*" "* | "sk-"*" "*) die "user.signingkey is a literal key: git can sign with that only through the SSH
  agent, which must not hold it. Set it to the path of the .pub file next to the private key." ;;
    *)
        [ -f "$sk" ] || die "user.signingkey file $sk doesn't exist."
        pub="$(head -n 1 "$sk")"
        ;;
esac
case "$pub" in ssh-* | ecdsa-* | sk-*) ;; *) die "user.signingkey must be the public key (the .pub file), not $sk." ;; esac
outside_clone "$sk" user.signingkey
material="$(printf '%s\n' "$pub" | awk '{ print $2 }')"
fp="$(printf '%s\n' "$pub" | ssh-keygen -lf - 2>/dev/null | awk '{ print $2 }')" || fp=""
[ -n "$material" ] && [ -n "$fp" ] || die "ssh-keygen can't read the public key in user.signingkey."
say "Signing key:    $fp ($sk)"
agent="$(ssh-add -L 2>/dev/null)" && st=0 || st=$?
case "$st" in
    0)
        if printf '%s\n' "$agent" | awk '{ print $2 }' | grep -qxF "$material"; then
            die "The signing key is loaded in the SSH agent, which VS Code forwards into the dev container: the
  container could sign tags with it. Remove it (ssh-add -d $sk) and let git read the key file. If the agent
  refuses, it's probably GNOME's, which offers every key in ~/.ssh that has a .pub next to it: move the key pair
  out of ~/.ssh (e.g. to ~/.keys/), point user.signingkey at the new path, and log out and in (RELEASING.md)."
        fi
        ok "The signing key isn't among the $(printf '%s\n' "$agent" | wc -l | tr -d ' ') key(s) in the SSH agent (${SSH_AUTH_SOCK:-})."
        ;;
    1) ok "The SSH agent (${SSH_AUTH_SOCK:-}) holds no keys." ;;
    *) warn "No SSH agent reachable from this shell (SSH_AUTH_SOCK=${SSH_AUTH_SOCK:-unset}), so the one VS Code
  forwards can't be checked from here. In a terminal of the desktop session: ssh-add -l must not list $fp." ;;
esac
asf="$(git config --path gpg.ssh.allowedSignersFile || true)"
[ -n "$asf" ] || die "No gpg.ssh.allowedSignersFile: git verify-tag (and sign-release.sh) can't check the tag."
[ -f "$asf" ] || die "gpg.ssh.allowedSignersFile $asf doesn't exist."
outside_clone "$asf" gpg.ssh.allowedSignersFile
# Every entry must be the signing key: git verify-tag accepts any key in the file.
signers="$(awk -v m="$material" '
    { sub(/\r$/, "") }
    /^[[:space:]]*(#|$)/ { next }
    { k = ""; for (i = 2; i < NF; i++) if ($i ~ /^(ssh-|ecdsa-|sk-)/) { k = $(i + 1); break }
      if (k == m) good++; else bad = bad " " NR }
    END { printf "%d%s\n", good, bad }' "$asf")"
good="${signers%% *}"
bad="${signers#"$good"}"
[ "$good" -gt 0 ] || die "$asf doesn't list the signing key$([ -z "$bad" ] || printf ', only other keys (line(s)%s)' "$bad"):
  git verify-tag would reject the tag."
[ -z "$bad" ] || die "$asf also lists other keys (line(s)$bad). git verify-tag accepts any of them, so use a
  file that lists only the release signing key, set in this clone (README, \"Signing a release\")."

ok "$asf lists only this key."

# signed_release <tag>: a vX.Y.Z tag object of that name, signed with the signing key.
signed_release() {
    is_release "$1" || return 1
    [ "$(git cat-file -t "refs/tags/$1" 2>/dev/null)" = tag ] || return 1
    git cat-file tag "refs/tags/$1" >"$TMP/tagobj" 2>/dev/null || return 1
    [ "$(sed -n 's/^tag //p' "$TMP/tagobj" | head -n 1)" = "$1" ] || return 1
    [ "$(sed -n '/^$/{n;p;q;}' "$TMP/tagobj")" = "SeedTag ${1#v}" ] || return 1
    git verify-tag "refs/tags/$1" 2>&1 | awk -v f="$fp" '/^Good "git" signature/ && $NF == f { g = 1 } END { exit !g }'
}
here="$(git rev-parse HEAD)"
head_tag=""
for t in $(git tag --points-at HEAD); do
    if signed_release "$t"; then head_tag="$t"; fi
done
if [ -n "$head_tag" ]; then
    ok "Checked out:    $head_tag, signed with your key: this script is from that release."
elif [ -n "$BOOT" ]; then
    warn "Checked out:    $(subject HEAD), not a release tag signed with your key (--bootstrap).
  This copy of the script is what runs next to your signing key: read it before going on."
    must "Have you read tools/release-tag.sh as checked out here?"
else
    die "Checked out:    $(subject HEAD), not a vX.Y.Z tag signed with $fp, so this copy of the
  script isn't from a reviewed release. Check out the last release (git checkout vX.Y.Z); for the first
  signed release, read the script and use --bootstrap <previous release tag>."
fi

# ---- 2. what to tag ----------------------------------------------------------------------------------
step "2. What to tag"
git check-ref-format "refs/remotes/$REMOTE/main" || die "Bad remote name $REMOTE."
url="$(git remote get-url "$REMOTE")" || die "No remote $REMOTE."
purl="$(git remote get-url --push "$REMOTE")"
main_ref="refs/remotes/$REMOTE/main"
old="$(git rev-parse --verify --quiet "$main_ref^{commit}" || true)"
say "Fetching main from $REMOTE ($url), no tags…"
git -c fetch.fsckObjects=true fetch --no-tags --no-recurse-submodules "$REMOTE" "+refs/heads/main:$main_ref" ||
    die "The fetch failed (see above). Nothing was changed. An fsck error means $REMOTE/main holds a malformed
  object: stop and find out why."
new="$(git rev-parse --verify "$main_ref^{commit}")"
if [ -n "$old" ] && ! git merge-base --is-ancestor "$old" "$new"; then
    warn "$REMOTE/main was rewritten: it no longer contains $(short "$old"), which it had before this fetch.
  Unless you force-pushed main yourself, stop and find out why."
    must "Go on anyway?"
fi
REV="${REV:-$main_ref}"
sha="$(git rev-parse --verify --quiet "$REV^{commit}")" || die "$REV isn't a commit."
git merge-base --is-ancestor "$sha" "$main_ref" || die "$sha isn't on $REMOTE/main. Push main first (from VS Code)."

# gradle_value <commit> <name>: the value on the one line of app/build.gradle.kts that mentions <name>.
gradle_value() {
    git show "$1:app/build.gradle.kts" >"$TMP/gradle" || die "No app/build.gradle.kts at $(short "$1")."
    _n="$(grep -c "$2" "$TMP/gradle" || true)"
    [ "$_n" = 1 ] || die "app/build.gradle.kts at $(short "$1") mentions $2 on $_n lines, expected exactly one."
    sed -n "s/^[[:space:]]*$2[[:space:]]*=[[:space:]]*\"\{0,1\}\([0-9.]*\)\"\{0,1\}[[:space:]]*\$/\1/p" "$TMP/gradle"
}
ver="$(gradle_value "$sha" versionName)"
code="$(gradle_value "$sha" versionCode)"
is_release "v$ver" || die "versionName at $(short "$sha") isn't X.Y.Z (or not on a line of its own)."
case "$code" in '' | *[!0-9]*) die "versionCode at $(short "$sha") isn't a number (or not on a line of its own)." ;; esac
# The release commit itself: a later commit on main has the same version and changelog, so every other check
# would pass for it too, and a pushed tag can't be moved.
pv=""
if git rev-parse --verify --quiet "$sha^" >/dev/null; then pv="$(gradle_value "$sha^" versionName)"; fi
if [ "$pv" = "$ver" ]; then
    rel="$(git log -1 --format=%H -G versionName "$sha" -- app/build.gradle.kts)"
    die "$(short "$sha") isn't the commit that set versionName to $ver: its parent has $ver already. Tag the
  release commit: --commit <its full SHA>. The newest commit that changed versionName is
    $(subject "$rel" '%H %s')"
fi
TAG="v$ver"
# remote_tag <tag>: the object id of refs/tags/<tag> on the remote (exact match), empty if it has none.
# Use only in a plain assignment, so that its die stops the script.
remote_tag() {
    _o="$(git ls-remote --tags "$REMOTE" "refs/tags/$1")" || die "Can't reach $REMOTE (git ls-remote failed)."
    printf '%s\n' "$_o" | awk -v r="refs/tags/$1" '$2 == r { print $1 }'
}
there="$(remote_tag "$TAG")"
if git rev-parse --verify --quiet "refs/tags/$TAG" >/dev/null; then
    if [ -z "$there" ] && signed_release "$TAG" && [ "$(git rev-parse "refs/tags/$TAG^{commit}")" = "$sha" ]; then
        die "You created $TAG here already (signed with your key, at $(short "$sha")) and didn't push it. Push it
  (git push $REMOTE refs/tags/$TAG) and go on with step 6 by hand, or delete it (git tag -d $TAG) and run again."
    fi
    die "A tag $TAG exists in this clone already. If you didn't create it here, something else did (it may
  have come with the clone): don't check it out or sign it. Delete it (git tag -d $TAG) and start again."
fi
[ -z "$there" ] || die "$TAG already exists on $REMOTE. If you didn't push it from this clone, something else did: don't use it."

# The previous release: the newest vX.Y.Z tag in the history of $sha signed with the key, or --bootstrap's
# tag or commit. prev is its name for messages, prev_sha its commit, pver its version.
prev=""
ignored=""
sprev=""
for t in $(git tag --list 'v[0-9]*' --sort=-v:refname --merged "$sha"); do
    if signed_release "$t"; then
        sprev="$t"; break
    fi
    if [ -z "$prev" ]; then
        if [ "$t" = "$BOOT" ]; then prev="$t"; else ignored="$ignored $t"; fi
    fi
done
if [ -n "$BOOT" ]; then
    [ -z "$sprev" ] || die "$sprev is a release signed with your key: --bootstrap is only for the first signed release."
    if is_sha "$BOOT"; then
        [ "$(git cat-file -t "$BOOT" 2>/dev/null)" = commit ] || die "--bootstrap $BOOT: no such commit here."
        git merge-base --is-ancestor "$BOOT" "$sha" || die "--bootstrap $BOOT isn't in the history of $(short "$sha")."
        prev_sha="$BOOT"
        prev="$(short "$BOOT")"
        ignored=""
        pver="$(gradle_value "$prev_sha" versionName)"
        is_release "v$pver" || die "versionName at $prev isn't X.Y.Z."
    else
        [ -n "$prev" ] || die "--bootstrap $BOOT: no such tag in the history of $(short "$sha")."
    fi
else
    prev="$sprev"
    [ -n "$prev" ] || die "No vX.Y.Z tag signed with $fp in the history of $(short "$sha").
  For the first signed release, use --bootstrap <previous release tag or commit>."
fi
if [ -z "${prev_sha:-}" ]; then
    prev_sha="$(git rev-parse "refs/tags/$prev^{commit}")"
    pver="${prev#v}"
fi
say "Commit:         $(subject "$sha" '%H%n                %s (%an, %ad)')"
say "Version:        $ver (versionCode $code) → tag $B$TAG$N"
say "Previous:       $prev → $prev_sha ($pver, $(subject "$prev_sha" %ad))"
[ -z "$ignored" ] || warn "Ignored (not vX.Y.Z, or not signed with your key):$(printf '%s' "$ignored" | clean)"
if [ -n "$BOOT" ]; then
    warn "$prev isn't a release signed with your key (--bootstrap) and came from GitHub, so nothing here proves
  it's the release you made: GitHub's tag page and the commit date can be forged too. Check the commit against
  evidence the container couldn't change, e.g. the $pver APK you signed or installed:
    apksigner verify --print-certs <apk> | grep SHA-256      (your release certificate's digest)
    unzip -p <apk> META-INF/version-control-info.textproto   (revision: the commit)
  or the commit hash you noted when you released it. If the evidence shows another commit, stop and run
  again with --bootstrap <that commit's full SHA>."
    printf '%sIf your evidence shows %s, type its first 12 characters (anything else stops):%s ' "$B" "$prev_sha" "$N"
    read -r typed || typed=""
    [ "$typed" = "$(printf '%.12s' "$prev_sha")" ] || die "Stopped. Nothing was changed."
fi
awk -v a="$ver" -v b="$pver" 'BEGIN { split(a, x, "."); split(b, y, ".")
    for (i = 1; i <= 3; i++) if (x[i] + 0 != y[i] + 0) exit !(x[i] + 0 > y[i] + 0); exit 1 }' ||
    die "$ver isn't newer than $prev ($pver)."

pcode="$(gradle_value "$prev_sha" versionCode)"
case "$pcode" in '' | *[!0-9]*) die "Can't read $prev's versionCode." ;; esac
[ "$code" -gt "$pcode" ] || die "versionCode $code isn't higher than $prev's ($pcode)."
section="$(git show "$sha:changelog.md" | awk -v v="$ver" '
    index($0, "## [" v "] - ") == 1 { f = 1; print; next }
    f && /^## \[/ { exit }
    f')"
[ -n "$section" ] || die "changelog.md at $(short "$sha") has no '## [$ver] - YYYY-MM-DD' section."
# A filter in .gitattributes would run a program on checkout (step 6, sign-release.sh's clone).
git ls-tree -r "$sha" >"$TMP/tree" || die "Can't list the files of $(short "$sha")."
subs="$(awk -F'\t' '$1 ~ /^160000 / { print $2 }' "$TMP/tree" | clean)"
[ -z "$subs" ] || die "$(short "$sha") contains submodule(s), whose content this review can't show:
$(printf '%s\n' "$subs" | sed 's/^/  /')"
# Any case, quoted or not, and ignoring non-ASCII characters, which some file systems drop from names.
LC_ALL=C awk -F'\t' '{ p = tolower($2); sub(/^"/, "", p); sub(/"$/, "", p); gsub(/\\[0-7][0-7][0-7]/, "", p)
    gsub(/[\200-\377]/, "", p)
    if (p ~ /(^|\/)\.gitattributes$/) { split($1, m, " "); print m[3] "\t" $2 } }' "$TMP/tree" >"$TMP/attrs"
while IFS="$(printf '\t')" read -r oid a; do
    git cat-file blob "$oid" >"$TMP/attr" || die "Can't read $(printf '%s' "$a" | clean) at $(short "$sha")."
    # Comment lines don't count; git ignores them too.
    grep -v '^[[:space:]]*#' "$TMP/attr" >"$TMP/attrc" || true
    if grep -qiE '(^|[[:space:]])filter=' "$TMP/attrc"; then
        die "$(printf '%s' "$a" | clean) at $(short "$sha") sets a filter (filter=…): checking it out would run that filter's program."
    fi
    if grep -qE '(^|[[:space:]])diff([[:space:]]|$)' "$TMP/attrc"; then
        die "$(printf '%s' "$a" | clean) at $(short "$sha") sets a bare diff attribute: it forces files to be diffed as
  text, which would let a binary file pass the next release's review."
    fi
done <"$TMP/attrs"
ok "$TAG doesn't exist yet; $prev → $ver; versionCode $pcode → $code; changelog has [$ver]; no filters."
ahead="$(git rev-list --count "$sha..$main_ref")"
[ "$ahead" = 0 ] || warn "$REMOTE/main has $ahead commit(s) after $(short "$sha"); they won't be in $TAG."
if [ "$here" = "$sha" ]; then
    warn "What's checked out is the commit being released: this run uses the new script itself, unreviewed."
elif ! git diff --quiet "$here" "$sha" -- tools/release-tag.sh; then
    warn "tools/release-tag.sh changes in $TAG. This run uses the checked-out one; review the new one in step 3."
fi

# ---- 3. review ---------------------------------------------------------------------------------------
step "3. Review $prev..$TAG"
DIFF="--no-color --no-ext-diff --no-textconv"
# shellcheck disable=SC2086
git diff $DIFF --no-renames --numstat "$prev_sha" "$sha" >"$TMP/numstat"
bin="$(awk -F'\t' '$1 == "-" { print $3 }' "$TMP/numstat")"
badbin="$(printf '%s\n' "$bin" | grep -vxE '(art/[^/]+\.png|gradle/wrapper/gradle-wrapper\.jar)?' | clean || true)"
[ -z "$badbin" ] || die "No diff can show what changed in these files: they're binary, or marked so in
  .gitattributes (-diff, binary). Find out why first (git diff --text $prev $(short "$sha") -- <file>):
$(printf '%s\n' "$badbin" | sed 's/^/  /')"
[ -z "$bin" ] || warn "Binary changes, not shown as text: $(printf '%s\n' "$bin" | clean | tr '\n' ' ')"
sha256() { if command -v sha256sum >/dev/null 2>&1; then sha256sum; else shasum -a 256; fi | awk '{ print $1 }'; }
# paste_sum <sha256> <what>: you paste <what>, looked up outside this repository; it must be <sha256>. Two
# tries; the hash is shown only after two wrong ones, to search gradle.org's page for.
paste_sum() {
    printf '%s\n' "$1" | grep -qxE '[0-9a-f]{64}' || die "No SHA-256 to compare $2 with."
    for _try in 1 2; do
        printf '%sPaste %s (an empty answer stops):%s ' "$B" "$2" "$N"
        read -r typed || typed=""
        [ "$(printf '%s' "$typed" | tr -d '[:space:]' | tr 'A-F' 'a-f')" != "$1" ] || return 0
        [ -n "$typed" ] || die "Stopped. Nothing was changed."
        [ "$_try" = 1 ] || break
        warn "That doesn't match. Check that you copied the right entry (Gradle version, kind of checksum)."
    done
    die "That isn't $2 for $(short "$sha") ($1). Stopped. Nothing was changed."
}
JAR=gradle/wrapper/gradle-wrapper.jar
if printf '%s\n' "$bin" | grep -qxF "$JAR" && git cat-file -e "$sha:$JAR" 2>/dev/null; then
    git cat-file blob "$sha:$JAR" >"$TMP/jar" || die "Can't read $JAR at $(short "$sha")."
    jarsum="$(sha256 <"$TMP/jar")"
    printf '%s\n' "$jarsum" | grep -qxE '[0-9a-f]{64}' || die "Can't compute the SHA-256 of $JAR (sha256sum or shasum)."
    gver="$(git show "$sha:gradle/wrapper/gradle-wrapper.properties" 2>/dev/null |
        sed -n 's#^distributionUrl=.*/gradle-\([0-9][0-9.]*\)-[a-z]*\.zip.*#\1#p' | clean)"
    warn "$JAR changed. It is code that runs in the CI build, and no diff can show it.
  Look up the \"Wrapper JAR Checksum\" for Gradle ${gver:-<version in gradle-wrapper.properties>} at
  https://gradle.org/release-checksums/ in a browser (not from this repository). If the jar was generated
  by another Gradle version, it must match that version's entry there; if it matches none, don't release."
    paste_sum "$jarsum" "the jar's checksum"
    ok "$JAR matches the checksum you pasted."
fi
# The Gradle distribution: all the code CI's build runs. Its URL must be a release on services.gradle.org, and
# distributionSha256Sum must be the one gradle.org publishes for it.
PROPS=gradle/wrapper/gradle-wrapper.properties
if awk -F'\t' -v p="$PROPS" '$3 == p { f = 1 } END { exit !f }' "$TMP/numstat" && git cat-file -e "$sha:$PROPS" 2>/dev/null; then
    git show "$sha:$PROPS" | tr -d '\r' >"$TMP/props" || die "Can't read $PROPS at $(short "$sha")."
    [ "$(grep -c distributionUrl "$TMP/props")" = 1 ] && [ "$(grep -c distributionSha256Sum "$TMP/props")" = 1 ] ||
        die "$PROPS at $(short "$sha") must have exactly one distributionUrl and one distributionSha256Sum line."
    dver="$(sed -nE 's#^distributionUrl=https\\?://services\.gradle\.org/distributions/gradle-([0-9]+(\.[0-9]+)*)-(bin|all)\.zip$#\1 \3#p' "$TMP/props")"
    dsum="$(sed -nE 's#^distributionSha256Sum=([0-9a-f]{64})$#\1#p' "$TMP/props")"
    [ -n "$dver" ] || die "distributionUrl at $(short "$sha") isn't a Gradle release on https://services.gradle.org/distributions/:
  $(grep distributionUrl "$TMP/props" | clean)"
    [ -n "$dsum" ] || die "distributionSha256Sum at $(short "$sha") isn't a SHA-256 in lower case."
    case "${dver#* }" in bin) dkind="Binary-only (-bin) ZIP Checksum" ;; *) dkind="Complete (-all) ZIP Checksum" ;; esac
    warn "$PROPS changed. CI's build will download and run Gradle ${dver% *} (${dver#* }). Look up its
  \"$dkind\" at https://gradle.org/release-checksums/ in a browser (not from this repository)."
    paste_sum "$dsum" "that checksum"
    ok "distributionSha256Sum matches the checksum you pasted for Gradle ${dver% *}."
fi
if awk -F'\t' '$3 == "gradle/verification-metadata.xml" { f = 1 } END { exit !f }' "$TMP/numstat"; then
    warn "gradle/verification-metadata.xml changed: the checksums CI accepts for every dependency it downloads. In
  the build diff, check that each changed entry belongs to a dependency change you made (make deps-metadata)."
fi
# shellcheck disable=SC2086
git diff $DIFF "$prev_sha" "$sha" >"$TMP/diff"
# A file diffed as text although it's binary ('diff' attribute in the checked-out .gitattributes): clean
# would drop its NUL bytes, and numstat counted it as text above.
nul="$(LC_ALL=C tr -cd '\000' <"$TMP/diff" | wc -c | tr -d ' ')"
if [ "$nul" != 0 ]; then
    git -c core.quotePath=false diff --name-only --no-renames "$prev_sha" "$sha" >"$TMP/names"
    while IFS= read -r f; do
        for r in "$prev_sha" "$sha"; do
            if git cat-file blob "$r:$f" 2>/dev/null | od -An -tx1 | grep -q ' 00'; then printf '%s %s\n' "$(short "$r")" "$f"; fi
        done
    done <"$TMP/names" >"$TMP/nulfiles"
    die "The diff contains NUL bytes: a binary file is being shown as text (a 'diff' attribute in
  .gitattributes?). Files with NUL bytes (commit, file):
$(clean <"$TMP/nulfiles" | sed 's/^/  /')"
fi
# One pass over the added lines. File names come only from the diff headers (diff --git, then +++): an added
# line can itself start with "++ b/…".
LC_ALL=C awk -v bidi="$BIDI_RE" -v inv="$INV_RE" -v look="$LOOK_RE" '
    /^diff --git / { h = 1; next }
    h && /^\+\+\+ / { f = substr($0, 5); h = 0; next }
    /^@@ / { h = 0 }
    h || !/^\+/ { next }
    $0 ~ bidi { print "bidi\t" f }
    $0 ~ inv { print "inv\t" f }
    { sub(/\r$/, "") }
    /[\001-\010\013\014\016-\037\177]|\r|\302[\200-\237]/ { print "ctl\t" f }
    $0 ~ look && f !~ /\.md"?$/ { print "look\t" f "\t" substr($0, 2, 150) }
' "$TMP/diff" >"$TMP/scan"
# found <kind>: the files with added lines of that kind, cleaned and indented.
found() { awk -F'\t' -v k="$1" '$1 == k { print $2 }' "$TMP/scan" | sort -u | clean | sed 's/^/  /'; }
bidi="$(found bidi)"
[ -z "$bidi" ] || warn "Bidirectional-text control characters (they can make code read differently than it runs) in:
$bidi"
inv="$(found inv)"
[ -z "$inv" ] || warn "Invisible characters in added lines of these files (shown as <inv>; they can hide in names
  and strings):
$inv"
ctl="$(found ctl)"
[ -z "$ctl" ] || warn "Control characters (escape sequences, a carriage return inside a line: what follows it is
  a new line to compilers and shells, but not on screen) in added lines of these files. They're shown as <CR>
  and <C1>, or removed:
$ctl"
# The lines themselves, since one letter is enough (a Cyrillic a for a Latin one); at most 5 per file.
look="$(awk -F'\t' '$1 == "look" { f = $2; if (++n[f] <= 5) { sub(/^look\t[^\t]*\t/, ""); print "  " f ": " $0 } }
    END { for (f in n) if (n[f] > 5) print "  … and " n[f] - 5 " more in " f }' "$TMP/scan" | clean)"
[ -z "$look" ] || warn "Letters that look like Latin ones (Greek, Cyrillic, fullwidth, …) in added lines outside *.md.
  In code they make a name or string look like another:
$look"

say "$(git rev-list --count "$prev_sha..$sha") commits,$(git diff --shortstat "$prev_sha" "$sha")."
# Everything but the app's source code and harmless docs: what builds, checks, signs and configures. Tests stay in:
# CI runs them in the same tree before it builds the APK. Docs are left out by name (board F32): CLAUDE.md, .claude,
# RELEASING.md and HEIR-SHEET.md steer the agent, the owner or an heir, and a new document is shown.
focus() {
    "$@" -- . ':(exclude)app/src/main/java' ':(exclude)core/src/main/kotlin' ':(exclude)art' \
        ':(exclude)README.md' ':(exclude)changelog.md' ':(exclude)TODO.md' ':(exclude)FORMAT.md' \
        ':(exclude)SAFETY-LEVELS.md' ':(exclude)THIRD-PARTY.md' ':(exclude)reports'
}
unseen=""
# shellcheck disable=SC2086
if ask "Show the commits?"; then
    page git log $DIFF --stat --format='%n%h %s%n%an, %ad' --date=short "$prev_sha..$sha"
else unseen="$unseen, the commits"; fi
if ask "Show the changelog section for $ver?"; then
    page printf '%s\n' "$section"
else unseen="$unseen, the changelog"; fi
say "Changed since $prev, except the app's source code and most docs (app/src/main/java, core/src/main/kotlin, art/, README, changelog,
TODO, FORMAT, SAFETY-LEVELS, THIRD-PARTY, reports/):"
# shellcheck disable=SC2086
focus git diff $DIFF --stat "$prev_sha" "$sha" >"$TMP/stat" || die "git diff --stat failed."
clean <"$TMP/stat" | sed 's/^/  /'
# shellcheck disable=SC2086
if ask "Show those diffs (what builds, checks, signs and configures the release)?"; then
    page focus git diff $DIFF "$prev_sha" "$sha"
else unseen="$unseen, the build and release diffs"; fi
if ask "Show the whole diff?"; then
    page cat "$TMP/diff"
else unseen="$unseen, the whole diff"; fi
if [ -z "$unseen" ]; then
    must "Reviewed: is everything from $prev to $(short "$sha") what you meant to release?"
else
    warn "You didn't view: ${unseen#, }."
    printf '%sType reviewed if everything from %s to %s is what you meant to release (anything else stops):%s ' \
        "$B" "$prev" "$(short "$sha")" "$N"
    read -r typed || typed=""
    [ "$typed" = reviewed ] || die "Stopped. Nothing was changed."
fi

# ---- 4. tag ------------------------------------------------------------------------------------------
step "4. Create the signed tag"
msg="SeedTag $ver"
say "Will run:  git tag -s -m \"$msg\" $TAG $sha"
say "Signed with $fp; git may ask for the key's passphrase."
if [ "$DRY" = 1 ]; then
    ok "--dry-run: stopping here. Nothing was changed (only $REMOTE/main was fetched)."; exit 0
fi
printf '%sType %s to create it (anything else stops):%s ' "$B" "$TAG" "$N"
read -r typed || typed=""
[ "$typed" = "$TAG" ] || die "Stopped. Nothing was changed."
state="$TAG may exist in this clone: check with git tag -l $TAG, delete it with git tag -d $TAG."
git tag -s -m "$msg" "$TAG" "$sha" || die "git tag failed (see above); no tag was created."
vt="$(git verify-tag "refs/tags/$TAG" 2>&1 | clean)" || true
signed_release "$TAG" || {
    git tag -d "$TAG" >/dev/null
    die "$TAG doesn't verify with $fp (deleted it again):
$vt"
}
[ "$(git rev-parse "refs/tags/$TAG^{commit}")" = "$sha" ] || {
    git tag -d "$TAG" >/dev/null
    die "$TAG doesn't point at $sha (deleted it again)."
}
ok "$(printf '%s\n' "$vt" | grep -m1 '^Good' || echo "$TAG verifies with $fp")"
say "  $TAG → $(subject "$sha")"
state="$TAG exists in this clone, not pushed. Push it (git push $REMOTE refs/tags/$TAG) or delete it (git tag -d $TAG)."

# ---- 5. push -----------------------------------------------------------------------------------------
step "5. Push the tag"
say "Will run:  git push $REMOTE refs/tags/$TAG   (only the tag, to $purl; it starts the CI build)"
if ! ask "Push $TAG to $REMOTE ($purl)?"; then
    if ask "Delete the local tag $TAG again?"; then git tag -d "$TAG"; else say "Kept $TAG locally. Push it later: git push $REMOTE refs/tags/$TAG"; fi
    exit 0
fi
state="$TAG exists in this clone and may have been pushed: check with git ls-remote --tags $REMOTE refs/tags/$TAG."
git push "$REMOTE" "refs/tags/$TAG:refs/tags/$TAG" ||
    die "The push failed; $TAG is still in this clone. Retry: git push $REMOTE refs/tags/$TAG, or delete it: git tag -d $TAG"
there="$(remote_tag "$TAG")"
[ "$there" = "$(git rev-parse "refs/tags/$TAG")" ] ||
    die "$REMOTE doesn't show $TAG as pushed. Check with: git ls-remote --tags $REMOTE"
ok "$TAG is on $REMOTE."
state="$TAG is signed and pushed."

# ---- 6. next -----------------------------------------------------------------------------------------
step "6. Next"
if ask "Check out $TAG here now, for sign-release.sh?"; then
    GIT_LFS_SKIP_SMUDGE=1 git -c filter.lfs.smudge= -c filter.lfs.process= -c filter.lfs.required=false \
        -c advice.detachedHead=false checkout --quiet "refs/tags/$TAG"
    ok "HEAD is $TAG."
fi
repo="$(printf '%s\n' "$url" | sed -nE 's#^(https://github\.com/|git@github\.com:|ssh://git@github\.com/)([^/]+/[^/]+)/?$#\2#p' | sed 's/\.git$//')"
[ -n "$repo" ] && say "CI:  https://github.com/$repo/actions"
say "Wait for the run of $TAG, and use it only if GitHub's own run page (not the summary text, which the
build writes) says all of this (RELEASING.md, section 4):
  - Triggered via push. If it was re-run, look at attempt #1.
  - Its commit, all 40 characters: click it in the header and compare the address of the page that opens,
    not by eye: sign-release.sh --run-commit does it. It must be exactly
      https://github.com/${repo:-<owner>/<repo>}/commit/$sha
  - It's the only run for $TAG. Several, or none: stop. A missing run proves nothing.
  - Settings, Actions, Runners lists no self-hosted runner.
That page is the only link between your tag and the APK: no script can read it for you. Copy the SHA-256 from the run's summary and download its seedtag-unsigned.apk into $ROOT. Then:"
say "  git checkout $TAG   # if not done above"
if [ "$REMOTE" = origin ]; then rarg=""; else rarg=" --remote $REMOTE"; fi
say "  tools/sign-release.sh$rarg --expect <SHA-256 from the CI run> --run-commit <address of its commit> /path/to/your-key.jks"
