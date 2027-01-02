# Проверка на телефоне

Эта папка хранит локальные команды для повторной проверки Pasa Lift по USB. Код приложения сюда не кладётся.

## Что нужно перед сессией

1. Телефон подключён, отладка по USB включена, `adb devices` показывает `device`.
2. На телефоне стоит сборка `com.pasa.lift` с именем «Pasa Lift».
3. Телефон разблокирован. Если появился PIN, его вводит человек.

Debug и release сейчас ставятся одним пакетом `com.pasa.lift`. Не удаляйте установленное приложение ради проверки, если об этом не просили.

## Быстрый старт

```bash
cd /home/pasa/Hobby/PasaLift
python3 device-debug/pasa_adb.py prepare
python3 device-debug/pasa_adb.py status
python3 device-debug/pasa_adb.py dump
python3 device-debug/pasa_adb.py shot program
python3 device-debug/pasa_adb.py tab Программа
python3 device-debug/pasa_adb.py tab Каталог
python3 device-debug/pasa_adb.py tap "Жим лёжа"
python3 device-debug/pasa_adb.py restart
```

Скриншоты и XML складываются в `device-debug/out/`.

## Полезные системные проверки

```bash
adb shell pidof com.pasa.lift
adb shell dumpsys window | grep -E "isKeyguardShowing|mCurrentFocus"
adb shell dumpsys window windows | grep KEEP_SCREEN_ON
adb shell wm size
```

## Как смотреть экран

Сначала `dump`, потом `shot`. После нажатия вкладки или кнопки подождите около секунды: дерево доступности иногда обновляется раньше картинки.

`adb shell input text` кириллицу не вводит. Ищите элемент через dump и нажимайте по координатам.

Нижние вкладки всегда видны: «Профиль», «Каталог», «Программа». Открывайте их командой `tab`. Длинный список прокручивайте командой `scroll down` или `scroll up`. Не делайте длинный свайп от центра экрана вниз: он может открыть шторку или задеть системный жест.

`restart` закрывает приложение и открывает снова. Так проверяется, что незакрытая тренировка, профиль и каталог сохранились.

## Чего не делать без отдельной просьбы

- Не удаляйте программы, дневник, профиль, пользовательские упражнения и резервную копию.
- Не записывайте и не пропускайте текущую тренировку, если это не цель проверки.
- Не удаляйте установленное приложение.
- Не угадывайте PIN.
