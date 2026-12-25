ifeq ($(OS),Windows_NT)
SHELL := powershell.exe
.SHELLFLAGS := -NoProfile -ExecutionPolicy Bypass -Command

JAVA_HOME_DIR ?= C:\Program Files\Java\jdk-21.0.12
ABI ?= arm64-v8a
ADB ?= $(LOCALAPPDATA)\Android\Sdk\platform-tools\adb.exe
APK := app\build\outputs\apk\prod\release\app-prod-$(ABI)-release.apk

.PHONY: help clean-apk build build-all install deploy run test test-all verify-apk

help:
	@Write-Host "BitChord Android targets:"
	@Write-Host "  make deploy      - Clear old release APKs, build $(ABI) release APK, and adb install -r"
	@Write-Host "  make build       - Build signed non-testOnly $(ABI) release APK"
	@Write-Host "  make build-all   - Build all ABIs + universal release APK"
	@Write-Host "  make install     - Install $(APK) to connected device via adb"
	@Write-Host "  make test        - Run Monochrome & TrackMatcher unit tests"
	@Write-Host "  make test-all    - Run full prodDebug unit test suite"
	@Write-Host "  make verify-apk  - Print APK timestamp, size, and apksigner certificate"
	@Write-Host "  make clean-apk   - Remove outputs/ and intermediates/ prod release APKs"

clean-apk:
	@if (Test-Path "app\build\outputs\apk\prod\release") { Remove-Item -Recurse -Force "app\build\outputs\apk\prod\release" }; if (Test-Path "app\build\intermediates\apk\prod\release") { Remove-Item -Recurse -Force "app\build\intermediates\apk\prod\release" }

build: clean-apk
	$$env:JAVA_HOME = '$(JAVA_HOME_DIR)'; .\gradlew.bat :app:assembleProdRelease '-Pabi=$(ABI)'; if ($$LASTEXITCODE -ne 0) { exit $$LASTEXITCODE }

build-all: clean-apk
	$$env:JAVA_HOME = '$(JAVA_HOME_DIR)'; .\gradlew.bat :app:assembleProdRelease; if ($$LASTEXITCODE -ne 0) { exit $$LASTEXITCODE }

install:
	& '$(ADB)' install -r '$(APK)'; if ($$LASTEXITCODE -ne 0) { exit $$LASTEXITCODE }

deploy: build install

run: deploy

test:
	$$env:JAVA_HOME = '$(JAVA_HOME_DIR)'; .\gradlew.bat :app:testProdDebugUnitTest --tests "com.music.bitchord.MonochromeSourceTest" --tests "com.music.bitchord.data.sources.TrackMatcher*"; if ($$LASTEXITCODE -ne 0) { exit $$LASTEXITCODE }

test-all:
	$$env:JAVA_HOME = '$(JAVA_HOME_DIR)'; .\gradlew.bat :app:testProdDebugUnitTest; if ($$LASTEXITCODE -ne 0) { exit $$LASTEXITCODE }

verify-apk:
	@Get-Item '$(APK)' | ForEach-Object { "$$($$_.LastWriteTime.ToString('yyyy-MM-dd HH:mm:ss')) | $$($$_.Length) bytes | $$($$_.FullName)" }
	$$env:JAVA_HOME = '$(JAVA_HOME_DIR)'; $$apksigner = Get-ChildItem -Recurse -Filter apksigner.bat "$(LOCALAPPDATA)\Android\Sdk\build-tools" | Select-Object -Last 1 -ExpandProperty FullName; & $$apksigner verify --print-certs '$(APK)'
else
SHELL := /bin/bash

JAVA_HOME_DIR ?= $(shell if [ -n "$$JAVA_HOME" ]; then echo "$$JAVA_HOME"; elif [ -d /usr/lib/jvm/java-21-openjdk ]; then echo /usr/lib/jvm/java-21-openjdk; elif [ -d /home/linuxbrew/.linuxbrew/opt/openjdk@21 ]; then echo /home/linuxbrew/.linuxbrew/opt/openjdk@21; else dirname $$(dirname $$(readlink -f $$(command -v javac 2>/dev/null) 2>/dev/null) 2>/dev/null) 2>/dev/null; fi)
ANDROID_SDK_DIR ?= $(shell if [ -n "$$ANDROID_HOME" ]; then echo "$$ANDROID_HOME"; elif [ -n "$$ANDROID_SDK_ROOT" ]; then echo "$$ANDROID_SDK_ROOT"; elif [ -d "$$HOME/Android/Sdk" ]; then echo "$$HOME/Android/Sdk"; fi)
ABI ?= arm64-v8a
ADB ?= $(shell command -v adb 2>/dev/null || ([ -n "$(ANDROID_SDK_DIR)" ] && echo "$(ANDROID_SDK_DIR)/platform-tools/adb") || echo adb)
APK := app/build/outputs/apk/prod/release/app-prod-$(ABI)-release.apk

.PHONY: help doctor clean-apk build build-all install deploy run test test-all verify-apk

help:
	@echo "BitChord Android targets (Linux):"
	@echo "  make doctor      - Check java/javac, ANDROID_HOME, adb, and connected devices"
	@echo "  make deploy      - Clear old release APKs, build $(ABI) release APK, and adb install -r"
	@echo "  make build       - Build signed non-testOnly $(ABI) release APK"
	@echo "  make build-all   - Build all ABIs + universal release APK"
	@echo "  make install     - Install $(APK) to connected device via adb"
	@echo "  make test        - Run Monochrome & TrackMatcher unit tests"
	@echo "  make test-all    - Run full prodDebug unit test suite"
	@echo "  make verify-apk  - Print APK timestamp, size, and apksigner certificate"
	@echo "  make clean-apk   - Remove outputs/ and intermediates/ prod release APKs"

doctor:
	@echo "JAVA_HOME_DIR : $(if $(JAVA_HOME_DIR),$(JAVA_HOME_DIR),<missing>)"
	@echo "ANDROID_SDK   : $(if $(ANDROID_SDK_DIR),$(ANDROID_SDK_DIR),<missing>)"
	@echo "ADB           : $(ADB)"
	@command -v java >/dev/null && java -version 2>&1 | head -n 1 || echo "java          : MISSING"
	@command -v javac >/dev/null && javac -version 2>&1 | head -n 1 || echo "javac         : MISSING"
	@command -v adb >/dev/null && adb version | head -n 1 || echo "adb           : MISSING"
	@if command -v adb >/dev/null; then adb devices -l; fi

clean-apk:
	rm -rf app/build/outputs/apk/prod/release app/build/intermediates/apk/prod/release

build: clean-apk
	@test -n "$(JAVA_HOME_DIR)" || { echo "Error: JDK 21 not found. Install java-21-openjdk-devel or set JAVA_HOME_DIR." >&2; exit 1; }
	@test -d "$(ANDROID_SDK_DIR)" || { echo "Error: Android SDK not found. Set ANDROID_HOME or install SDK to ~/Android/Sdk." >&2; exit 1; }
	JAVA_HOME="$(JAVA_HOME_DIR)" ANDROID_HOME="$(ANDROID_SDK_DIR)" ANDROID_SDK_ROOT="$(ANDROID_SDK_DIR)" ./gradlew :app:assembleProdRelease -Pabi=$(ABI)

build-all: clean-apk
	@test -n "$(JAVA_HOME_DIR)" || { echo "Error: JDK 21 not found. Install java-21-openjdk-devel or set JAVA_HOME_DIR." >&2; exit 1; }
	@test -d "$(ANDROID_SDK_DIR)" || { echo "Error: Android SDK not found. Set ANDROID_HOME or install SDK to ~/Android/Sdk." >&2; exit 1; }
	JAVA_HOME="$(JAVA_HOME_DIR)" ANDROID_HOME="$(ANDROID_SDK_DIR)" ANDROID_SDK_ROOT="$(ANDROID_SDK_DIR)" ./gradlew :app:assembleProdRelease

install:
	@command -v "$(ADB)" >/dev/null || [ -x "$(ADB)" ] || { echo "Error: adb not found. Install android-tools or Android SDK platform-tools." >&2; exit 1; }
	"$(ADB)" install -r "$(APK)"

deploy: build install

run: deploy

test:
	@test -n "$(JAVA_HOME_DIR)" || { echo "Error: JDK 21 not found. Install java-21-openjdk-devel or set JAVA_HOME_DIR." >&2; exit 1; }
	@test -d "$(ANDROID_SDK_DIR)" || { echo "Error: Android SDK not found. Set ANDROID_HOME or install SDK to ~/Android/Sdk." >&2; exit 1; }
	JAVA_HOME="$(JAVA_HOME_DIR)" ANDROID_HOME="$(ANDROID_SDK_DIR)" ANDROID_SDK_ROOT="$(ANDROID_SDK_DIR)" ./gradlew :app:testProdDebugUnitTest --tests "com.music.bitchord.MonochromeSourceTest" --tests "com.music.bitchord.data.sources.TrackMatcher*"

test-all:
	@test -n "$(JAVA_HOME_DIR)" || { echo "Error: JDK 21 not found. Install java-21-openjdk-devel or set JAVA_HOME_DIR." >&2; exit 1; }
	@test -d "$(ANDROID_SDK_DIR)" || { echo "Error: Android SDK not found. Set ANDROID_HOME or install SDK to ~/Android/Sdk." >&2; exit 1; }
	JAVA_HOME="$(JAVA_HOME_DIR)" ANDROID_HOME="$(ANDROID_SDK_DIR)" ANDROID_SDK_ROOT="$(ANDROID_SDK_DIR)" ./gradlew :app:testProdDebugUnitTest

verify-apk:
	@ls -lh --time-style=full-iso "$(APK)"
	@apksigner=$$(find "$(ANDROID_SDK_DIR)/build-tools" -name apksigner -type f 2>/dev/null | sort -V | tail -n 1); \
	test -n "$$apksigner" || { echo "Error: apksigner not found under $(ANDROID_SDK_DIR)/build-tools." >&2; exit 1; }; \
	JAVA_HOME="$(JAVA_HOME_DIR)" "$$apksigner" verify --print-certs "$(APK)"
endif
