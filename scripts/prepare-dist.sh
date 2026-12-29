#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
APK="$ROOT/app/build/outputs/apk/release/PasaLift.apk"
DIST="$ROOT/dist"
VERSION_NAME="$("$ROOT/scripts/read-version.sh" name)"
ANDROID_HOME="${ANDROID_HOME:-$HOME/Android/Sdk}"
APKSIGNER="$(ls -1 "$ANDROID_HOME"/build-tools/*/apksigner 2>/dev/null | sort -V | tail -n 1 || true)"

if [[ ! -f "$APK" ]]; then
  echo "Нет файла $APK. Сначала выполните make release." >&2
  exit 1
fi

if [[ -z "$APKSIGNER" ]]; then
  echo "Не найден apksigner в $ANDROID_HOME/build-tools" >&2
  exit 1
fi

"$APKSIGNER" verify --verbose "$APK" >/dev/null

mkdir -p "$DIST"
cp -f "$APK" "$DIST/PasaLift.apk"
(
  cd "$DIST"
  sha256sum PasaLift.apk > PasaLift.apk.sha256
)

CHANGELOG_SECTION="$("$ROOT/scripts/changelog-section.sh" "$VERSION_NAME")"
if [[ -z "$CHANGELOG_SECTION" ]]; then
  echo "В CHANGELOG.md нет раздела версии $VERSION_NAME." >&2
  exit 1
fi

{
  echo "Pasa Lift ${VERSION_NAME}"
  echo
  echo "Дневник тренировок и сборщик программ для силы."
  echo
  echo "Файл: PasaLift.apk"
  echo "Контрольная сумма: см. PasaLift.apk.sha256"
  echo
  echo "Установка:"
  echo "1. Скачайте PasaLift.apk."
  echo "2. Разрешите установку неизвестных приложений для программы, которой открываете файл."
  echo "3. Откройте APK и установите его."
  echo
  echo "Обновление ставится поверх уже установленного приложения, если APK подписан тем же ключом."
  echo
  echo "## ${VERSION_NAME}"
  echo
  printf '%s\n' "$CHANGELOG_SECTION"
} > "$DIST/RELEASE_NOTES.txt"

echo "Готово к выкладке, файлы лежат локально:"
echo "  $DIST/PasaLift.apk"
echo "  $DIST/PasaLift.apk.sha256"
echo "  $DIST/RELEASE_NOTES.txt"
echo
sha256sum "$DIST/PasaLift.apk"
