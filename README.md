# Pasa Lift

Android-приложение для дневника тренировок по фитнесу и пауэрлифтингу и для составления программ.

Приложение рассчитано на натурального любителя хорошего уровня. Цель — круглогодичная сила в отдельных движениях, не только в золотой тройке. Нагрузка задаётся через RPE, с ограничением частоты, объёма и интенсивности под естественное восстановление. Веса в килограммах, шаг 1.25 кг.

Сейчас есть доменный слой и экраны профиля, каталога, программы и дневника. Данные хранятся на устройстве. Согласованные требования лежат в `.cursor/rules/requirements.mdc` и `.cursor/rules/programming.mdc`. Как пользоваться приложением, написано в `GUIDE.md`.

Обязательный набор упражнений: классическая становая тяга, становая тяга сумо, румынская тяга, румынская тяга с Т-грифом, тяга с трэп-грифом, приседания с высоким грифом, приседания с низким грифом, приседания Хетфилда, приседания Зерчера, гакк-приседания, подтягивания прямым, обратным и нейтральным хватом, тяга верхнего блока, тяга к поясу с пола, жим лёжа, жим лёжа с паузой, отжимания на брусьях, жим ногами. Можно добавить свои упражнения, в том числе корпус. Обязательное упражнение можно выключить, удалить его нельзя.

## Сборка

Нужны JDK 17 и Android SDK 35.

```bash
cd /home/pasa/Hobby/PasaLift
make help
```

`make` и `./gradlew` выбирают JDK 17, если он стоит в `/usr/lib/jvm`. Кэш Gradle лежит в `~/.cache/pasa-lift/gradle`, временные файлы — в `~/.cache/pasa-lift/tmp`. Этот кэш не общий с другими приложениями, поэтому их сборки не мешают друг другу.

Debug-сборка для своего телефона:

```bash
make debug
make install-debug
```

Debug APK:

```text
app/build/outputs/apk/debug/PasaLift.apk
```

`make check` запускает тесты и debug-сборку. `make install-debug` ставит уже собранный debug APK по кабелю. Если файла ещё нет, сначала выполните `make debug`.

Release-сборка для GitHub подписывается постоянным ключом. Ключ создаётся один раз и в git не попадает:

```bash
make key
make release
```

`make key` записывает ключ в `keystore/pasa-lift-release.jks` и пароль в `keystore.properties`. Оба файла локальные. Сделайте их резервную копию вне компьютера: без этого ключа нельзя выпускать обновления поверх уже установленного приложения.

`make release` собирает APK, проверяет подпись и кладёт файлы в `dist/`:

```text
app/build/outputs/apk/release/PasaLift.apk
dist/PasaLift.apk
dist/PasaLift.apk.sha256
dist/RELEASE_NOTES.txt
```

`make release` GitHub не публикует. Он только готовит локальные файлы.

Другие полезные команды:

```bash
make version
make bump VERSION=0.1.1
make tag
make notes
make verify
make check
make github-status
make github-release GITHUB_VERSION=0.1.0
make publish
make publish CONFIRM=yes
make install
```

`make bump` поднимает `versionName` и увеличивает `versionCode`. `make tag` создаёт локальный git-тег вида `v0.1.0` и не отправляет его на GitHub.

Релиз на GitHub отправляется одной командой. Параметр `GITHUB_VERSION` обязателен:

```bash
sudo dnf install gh
gh auth login
make github-release GITHUB_VERSION=0.1.0
```

`make github-release` проверяет версию, при необходимости поднимает `versionName` и `versionCode`, запускает тесты, собирает подписанный APK, коммитит изменения, создаёт тег, отправляет коммит и тег на GitHub и создаёт релиз с `PasaLift.apk`, SHA-256 и заметками из раздела текущей версии в `CHANGELOG.md`.

`make publish` без `CONFIRM=yes` только проверяет готовность и ничего не выкладывает. `make publish CONFIRM=yes` отправляет уже созданный тег и релиз, но сам не поднимает версию и не делает коммит.
