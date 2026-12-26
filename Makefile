# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 zivke

# SeedTag build helpers.
#
# In the devcontainer the Android SDK (ANDROID_HOME), Gradle cache and adb are
# already set up. The release key is not: `make build` makes an unsigned APK,
# signed outside the container with tools/sign-release.sh (see README.md).
# Outside the container, set ANDROID_HOME (or local.properties).
# Override any variable on the command line, e.g. `make run DEVICE=192.168.1.50:5555`.

PACKAGE   ?= rs.zivke.seedtag
ACTIVITY  ?= .MainActivity
APK          ?= seedtag.apk
UNSIGNED_APK ?= seedtag-unsigned.apk
TEST_APK     ?= seedtag-release-test.apk
DEBUG_APK    ?= seedtag-debug.apk
# Android's debug key (created by the first debug build), for build-test.
DEBUG_KS     ?= $(HOME)/.android/debug.keystore
ADB_PORT  ?= 5555
# Address for `make connect`. Set SEEDTAG_DEVICE_IP on the host to preset it.
DEVICE_IP ?=
# adb serial, only needed when more than one device is attached.
DEVICE    ?=

ADB       := adb $(if $(DEVICE),-s $(DEVICE))
# Dependency verification strict on every run (board C28): no property or flag elsewhere can make it lenient or
# switch it off. deps-metadata, which writes the checksums, runs without it.
GRADLE_RUN := ./gradlew --console=plain
GRADLE    := $(GRADLE_RUN) --dependency-verification=strict
OUT       := app/build/outputs/apk

# Files to format and lint, with new ones that aren't committed yet and without deleted ones (wildcard drops those).
FILES      = $(wildcard $(shell git ls-files --cached --others --exclude-standard $(1)))
KOTLIN_SRC = $(call FILES,'*.kt' '*.kts')
SHELL_SRC  = $(call FILES,'*.sh')

.DEFAULT_GOAL := build
.PHONY: build build-test debug test test-core test-py test-cross format lint check check-shell check-workflows deps-metadata check-deps wrapper-check \
        connect install install-test install-debug run run-test run-debug stop uninstall logcat clean help

# Every Gradle run first checks the wrapper jar against its pinned SHA-256 (the official wrapper
# jar of Gradle 8.14, which runs the 9.9.1 distribution set in gradle-wrapper.properties); the
# wrapper then checks the Gradle download (distributionSha256Sum)
# and Gradle checks every dependency (gradle/verification-metadata.xml).
wrapper-check:
	@sha256sum --quiet -c gradle/wrapper/gradle-wrapper.jar.sha256
	@python3 tools/check-deps.py --config >/dev/null

## build: unsigned release seedtag-unsigned.apk (R8 on); sign it outside the container with tools/sign-release.sh
# Always from scratch, as in CI: an incremental build on top of output from another Gradle home once
# produced a different classes.dex, which would fail sign-release.sh --expect.
build: wrapper-check
	@# Board C30: the APK records HEAD; built from a changed tree, it holds what HEAD doesn't.
	@if [ -n "$$(git status --porcelain 2>/dev/null)" ]; then \
		echo "!! ================================================================================"; \
		echo "!! Uncommitted changes: this APK records commit $$(git rev-parse --short HEAD) but holds them too."; \
		echo "!! Fine for trying it on a phone; never sign or publish it. Commit first for a release."; \
		echo "!! ================================================================================"; \
	fi
	$(GRADLE) clean :app:assembleRelease
	cp $(OUT)/release/app-release-unsigned.apk $(UNSIGNED_APK)
	tools/check-apk.sh --unsigned $(UNSIGNED_APK)

## build-test: the release build signed with the debug key (seedtag-release-test.apk), to try R8 output on the phone
build-test: build
	@test -f $(DEBUG_KS) || $(MAKE) debug
	apksigner sign --ks $(DEBUG_KS) --ks-pass pass:android --ks-key-alias androiddebugkey \
		--out $(TEST_APK) $(UNSIGNED_APK)
	rm -f $(TEST_APK).idsig
	tools/check-apk.sh $(TEST_APK)

## debug: seedtag-debug.apk signed with the debug key
debug: wrapper-check
	$(GRADLE) :app:assembleDebug
	cp $(OUT)/debug/app-debug.apk $(DEBUG_APK)
	tools/check-apk.sh --debug $(DEBUG_APK)

## test: crypto core on the JVM + seedtag.py against the same vectors (no device)
test: test-core test-py

## test-core: BIP39 + SeedBox unit tests (:core, plain JVM)
test-core: wrapper-check
	$(GRADLE) :core:test

## test-py: seedtag.py against the Trezor and SeedTag v1 vectors
test-py:
	python3 -W error tools/test_seedtag.py

## test-cross: live differential test, random backups sealed by seedtag.py and opened by the core, and back
test-cross: wrapper-check
	rm -rf build/cross && mkdir -p build/cross
	python3 -W error tools/cross_test.py seal build/cross/py.tsv
	SEEDTAG_CROSS_DIR=$(CURDIR)/build/cross $(GRADLE) :core:test --tests '*CrossTest*'
	python3 -W error tools/cross_test.py open build/cross/kt.tsv

## format: format all Kotlin, shell and Python code
format:
	@git rev-parse --is-inside-work-tree >/dev/null
	ruff check --fix --select I tools
	ruff format tools
	shfmt -w $(SHELL_SRC)
	ktlint --format $(KOTLIN_SRC)

## lint: check the formatting and look for mistakes, without changing anything (Android's own lint is in check)
lint:
	@git rev-parse --is-inside-work-tree >/dev/null
	ruff format --check tools
	ruff check tools
	shfmt -d $(SHELL_SRC)
	shellcheck $(SHELL_SRC)
	ktlint --relative $(KOTLIN_SRC)

## check: lint and the tests, the workflow and shell checks, plus Android's lint on the app
check: lint test check-workflows check-shell
	python3 tools/check-licenses.py
	python3 -W error tools/check-marks.py
	python3 -W error tools/check-plain.py
	$(GRADLE) :app:lintDebug

## check-shell: every #!/bin/sh script parses as POSIX sh (dash, Debian/Ubuntu's /bin/sh) and in bash's POSIX mode
check-shell:
	@for f in $$(git ls-files | xargs grep -l '^#!/bin/sh' 2>/dev/null); do \
		dash -n "$$f" && bash --posix -n "$$f" || { echo "!! $$f isn't POSIX sh"; exit 1; }; \
	done; echo ">> shell scripts parse as POSIX sh"

## check-workflows: the GitHub Actions files parse, declare permissions and pin every action by SHA
check-workflows:
	python3 tools/check-workflows.py

## deps-metadata: after changing a dependency, re-record every dependency's SHA-256, then cross-check it
# It runs in an empty Gradle home (downloading everything again), because a warm cache hides files a
# fresh machine needs: with a cached .pom, Gradle never fetches the .module that CI then fetches.
deps-metadata: wrapper-check
	@home="$$(mktemp -d)"; trap 'rm -rf "$$home"' EXIT; \
	GRADLE_USER_HOME="$$home" $(GRADLE_RUN) --no-daemon --write-verification-metadata sha256 \
	    help :core:test :app:assembleDebug :app:assembleRelease :app:lintDebug && \
	GRADLE_USER_HOME="$$home" python3 tools/check-deps.py

## check-deps: cross-check gradle/verification-metadata.xml against the repositories (needs network)
check-deps:
	python3 tools/check-deps.py

## connect: attach to the device over the network (make connect DEVICE_IP=192.168.1.50)
connect:
	@if [ -z "$(DEVICE_IP)" ]; then \
		echo ">> usage: make connect DEVICE_IP=<address of the device> [ADB_PORT=<port>]"; exit 1; \
	fi
	adb connect $(DEVICE_IP):$(ADB_PORT)
	adb devices

## install: install seedtag.apk, signed outside the container with tools/sign-release.sh
install:
	@test -f $(APK) || { echo ">> $(APK) is missing: make build, then sign it outside the container with tools/sign-release.sh"; exit 1; }
	tools/check-apk.sh $(APK)
	$(ADB) install -r $(APK)

## install-test: build and install seedtag-release-test.apk
install-test: build-test
	$(ADB) install -r $(TEST_APK)

## install-debug: build and install the debug APK
install-debug: debug
	$(ADB) install -r $(DEBUG_APK)

## run: install the signed release APK, then open the app
run: install
	$(ADB) shell am start -n $(PACKAGE)/$(ACTIVITY)

## run-test: install the debug-key-signed release build, then open the app
run-test: install-test
	$(ADB) shell am start -n $(PACKAGE)/$(ACTIVITY)

## run-debug: install the debug APK, then open the app
run-debug: install-debug
	$(ADB) shell am start -n $(PACKAGE)/$(ACTIVITY)

## stop: force-stop the app
stop:
	$(ADB) shell am force-stop $(PACKAGE)

## uninstall: remove the app from the device (needed when switching between the release key and the debug key)
uninstall:
	$(ADB) uninstall $(PACKAGE)

## logcat: follow the app's log output (the app must be running)
logcat:
	@pid=$$($(ADB) shell pidof -s $(PACKAGE) | tr -d '\r'); \
	if [ -z "$$pid" ]; then echo ">> $(PACKAGE) is not running"; exit 1; fi; \
	$(ADB) logcat --pid=$$pid

## clean: remove build output
clean: wrapper-check
	$(GRADLE) clean
	rm -f $(APK) $(APK).sha256 $(UNSIGNED_APK) $(TEST_APK) $(DEBUG_APK)

## help: list targets
help:
	@grep -hE '^## ' $(MAKEFILE_LIST) | sed 's/^## /  /'
