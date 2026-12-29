# Сборка Pasa Lift и публикация релиза на GitHub через gh.
# Полный релиз: make github-release GITHUB_VERSION=0.1.0
# Кэш Gradle и временные файлы отдельные от других приложений.

ROOT := $(abspath $(dir $(lastword $(MAKEFILE_LIST))))
JAVA17 := $(firstword $(wildcard /usr/lib/jvm/java-17-temurin-jdk /usr/lib/jvm/temurin-17-jdk /usr/lib/jvm/java-17-openjdk))
ifneq ($(JAVA17),)
export JAVA_HOME := $(JAVA17)
export PATH := $(JAVA_HOME)/bin:$(PATH)
endif

# Свой кэш переживает сессии и не пересекается с другими приложениями.
# Песочница агента часто подставляет пустой GRADLE_USER_HOME в /tmp.
override GRADLE_USER_HOME := $(HOME)/.cache/pasa-lift/gradle
export GRADLE_USER_HOME

TMPDIR := $(HOME)/.cache/pasa-lift/tmp
export TMPDIR
$(shell mkdir -p "$(GRADLE_USER_HOME)" "$(TMPDIR)")

ANDROID_HOME ?= $(HOME)/Android/Sdk
export ANDROID_HOME
export PATH := $(ANDROID_HOME)/platform-tools:$(PATH)
GRADLE := $(ROOT)/gradlew
VERSION_NAME := $(shell $(ROOT)/scripts/read-version.sh name)
VERSION_CODE := $(shell $(ROOT)/scripts/read-version.sh code)
GIT_TAG := $(shell $(ROOT)/scripts/read-version.sh tag)
DEBUG_APK := $(ROOT)/app/build/outputs/apk/debug/PasaLift.apk
RELEASE_APK := $(ROOT)/app/build/outputs/apk/release/PasaLift.apk

.PHONY: help key debug release test check version bump tag notes dist verify \
	install install-debug github-status publish github-release clean

help:
	@echo "Pasa Lift — локальные команды"
	@echo
	@echo "  make key            создать ключ подписи, если его ещё нет"
	@echo "  make debug          собрать debug APK"
	@echo "  make release        собрать подписанный release APK для GitHub"
	@echo "  make test           модульные тесты"
	@echo "  make check          тесты и debug-сборка"
	@echo "  make version        показать versionName, versionCode и тег"
	@echo "  make bump VERSION=0.1.1"
	@echo "                      поднять версию и versionCode"
	@echo "  make tag            создать локальный git-тег $(GIT_TAG), без push"
	@echo "  make notes          показать черновик заметок к релизу"
	@echo "  make dist           скопировать APK, SHA-256 и заметки в dist/"
	@echo "  make verify         проверить подпись release APK"
	@echo "  make github-status  проверить gh, вход и уже опубликованные релизы"
	@echo "  make github-release GITHUB_VERSION=0.1.0"
	@echo "                      версия, сборка, коммит, тег и релиз на GitHub"
	@echo "  make publish        проверить готовность к публикации на GitHub"
	@echo "  make publish CONFIRM=yes"
	@echo "                      отправить тег и создать релиз на GitHub"
	@echo "  make install        поставить release APK по кабелю"
	@echo "  make install-debug  поставить debug APK по кабелю"
	@echo "  make clean          очистить сборку"
	@echo
	@echo "Текущая версия: $(VERSION_NAME) ($(VERSION_CODE)), тег $(GIT_TAG)"
	@echo "Кэш Gradle: $(GRADLE_USER_HOME)"
	@echo "Полный релиз: make github-release GITHUB_VERSION=0.1.0"

key:
	@$(ROOT)/scripts/create-release-key.sh

debug:
	$(GRADLE) assembleDebug
	@echo "Готово: $(DEBUG_APK)"

release:
	@if [ ! -f "$(ROOT)/keystore.properties" ] || [ ! -f "$(ROOT)/keystore/pasa-lift-release.jks" ]; then \
		echo "Нет ключа подписи. Сначала выполните: make key"; \
		exit 1; \
	fi
	$(GRADLE) assembleRelease
	@$(ROOT)/scripts/prepare-dist.sh

test:
	$(GRADLE) testDebugUnitTest

check:
	$(GRADLE) testDebugUnitTest assembleDebug

version:
	@$(ROOT)/scripts/read-version.sh all

bump:
	@$(ROOT)/scripts/bump-version.sh "$(VERSION)" "$(CODE)"

tag:
	@if git -C "$(ROOT)" rev-parse "$(GIT_TAG)" >/dev/null 2>&1; then \
		echo "Тег $(GIT_TAG) уже существует."; \
		exit 1; \
	fi
	@if [ -n "$$(git -C "$(ROOT)" status --porcelain)" ]; then \
		echo "Есть незакоммиченные изменения. Сначала сохраните их в git, затем создайте тег."; \
		exit 1; \
	fi
	git -C "$(ROOT)" tag -a "$(GIT_TAG)" -m "Pasa Lift $(VERSION_NAME)"
	@echo "Создан локальный тег $(GIT_TAG). На GitHub он ещё не отправлен."
	@echo "Публикация: make publish CONFIRM=yes"

notes:
	@echo "Pasa Lift $(VERSION_NAME)"
	@echo
	@echo "Дневник тренировок и сборщик программ для силы."
	@echo "Файл: PasaLift.apk"
	@if [ -f "$(ROOT)/dist/PasaLift.apk.sha256" ]; then \
		echo "SHA-256: $$(cut -d ' ' -f 1 "$(ROOT)/dist/PasaLift.apk.sha256")"; \
	fi
	@echo
	@echo "## $(VERSION_NAME)"
	@echo
	@"$(ROOT)/scripts/changelog-section.sh" "$(VERSION_NAME)"

dist: release

verify:
	@APKSIGNER="$$(ls -1 "$(ANDROID_HOME)"/build-tools/*/apksigner 2>/dev/null | sort -V | tail -n 1)"; \
	if [ -z "$$APKSIGNER" ]; then echo "Не найден apksigner"; exit 1; fi; \
	if [ ! -f "$(RELEASE_APK)" ]; then echo "Нет $(RELEASE_APK)"; exit 1; fi; \
	"$$APKSIGNER" verify --print-certs "$(RELEASE_APK)"

github-status:
	@$(ROOT)/scripts/github-status.sh

publish:
	@$(ROOT)/scripts/publish-github.sh "$(CONFIRM)"

github-release:
	@if [ -z "$(GITHUB_VERSION)" ]; then \
		echo "Нужен параметр GITHUB_VERSION. Пример: make github-release GITHUB_VERSION=0.1.0"; \
		exit 1; \
	fi
	@$(ROOT)/scripts/github-release.sh "$(GITHUB_VERSION)"

install:
	@if [ ! -f "$(RELEASE_APK)" ]; then \
		echo "Нет $(RELEASE_APK). Сначала выполните: make release"; \
		exit 1; \
	fi
	adb install -r "$(RELEASE_APK)"

install-debug:
	@if [ ! -f "$(DEBUG_APK)" ]; then \
		echo "Нет $(DEBUG_APK). Сначала выполните: make debug"; \
		exit 1; \
	fi
	adb install -r "$(DEBUG_APK)"

clean:
	$(GRADLE) clean
	rm -rf "$(ROOT)/dist"
