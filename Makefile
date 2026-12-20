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

install apk: build install

run: deploy

test:
	$$env:JAVA_HOME = '$(JAVA_HOME_DIR)'; .\gradlew.bat :app:testProdDebugUnitTest --tests "com.music.bitchord.MonochromeSourceTest" --tests "com.music.bitchord.data.sources.TrackMatcher*"; if ($$LASTEXITCODE -ne 0) { exit $$LASTEXITCODE }

test-all:
	$$env:JAVA_HOME = '$(JAVA_HOME_DIR)'; .\gradlew.bat :app:testProdDebugUnitTest; if ($$LASTEXITCODE -ne 0) { exit $$LASTEXITCODE }

verify-apk:
	@Get-Item '$(APK)' | ForEach-Object { "$$($$_.LastWriteTime.ToString('yyyy-MM-dd HH:mm:ss')) | $$($$_.Length) bytes | $$($$_.FullName)" }
	$$env:JAVA_HOME = '$(JAVA_HOME_DIR)'; $$apksigner = Get-ChildItem -Recurse -Filter apksigner.bat "$(LOCALAPPDATA)\Android\Sdk\build-tools" | Select-Object -Last 1 -ExpandProperty FullName; & $$apksigner verify --print-certs '$(APK)'
