<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/hero-dark.png">
    <img src="docs/hero-light.png" alt="Strawberry Remote — now playing with the cover and the list of playlists on an Android phone" width="100%">
  </picture>
</p>

[English](README.md) · **Русский**

Сделано с [Claude Code](https://claude.com/claude-code): ИИ-агент Anthropic для программирования — мой напарник в этом проекте.

# Пульт Strawberry

Android-пульт для [Strawberry Music Player](https://github.com/strawberrymusicplayer/strawberry) на компьютере с
Linux, по локалке (или через WireGuard): что играет и обложка, перемотка, громкость, перемешивание/повтор, плейлисты и
их треки с поиском сразу по всем, переключение «Наушники ↔ Колонка». Кнопки громкости телефона меняют громкость на ПК.

Приложение сделано на Material 3 Expressive и берёт цвета из обоев телефона (Material You), светлое или тёмное вместе
с системой. Говорит по-английски и по-русски: следует языку телефона, или выбери язык для приложения в настройках
Android.

> **Это не официальный проект Strawberry.** Strawberry делает [Jonas Kvinge](https://github.com/jonaski) с
> контрибьюторами, в 2018 году он отделился от Clementine. Огромный респект им: это лучший музыкальный плеер и
> органайзер коллекции на Linux, и пульт появился только потому, что Strawberry так приятно пользоваться. Если он
> тебе нравится, [поддержи Strawberry](https://github.com/sponsors/jonaski).

## Как устроено

Небольшой сервер на ПК говорит со Strawberry через MPRIS (D-Bus), а плейлисты читает из его же базы (только чтение).
Телефон находит сервер широковещательным UDP-запросом и получает обновления вживую по HTTP (server-sent events).

Новый телефон подключается только после того, как ты разрешишь это на ПК: всплывает уведомление с кодом, и код должен
совпадать с тем, что на телефоне. Доверенные телефоны хранятся хэшами токенов в
`~/.config/strawberry-remote/devices.json`. По локалке всё идёт обычным HTTP, так что пользуйся в сети, которой
доверяешь (или через WireGuard).

## Компьютер

Нужен Python 3 с PyGObject (в Fedora и большинстве окружений GNOME/KDE уже есть), `pactl` для переключения выходов и
`notify-send` с демоном уведомлений, который умеет кнопки (GNOME, KDE, mako, dunst, swaync). Pillow по желанию: с ним обложки ужимаются
перед отправкой на телефон.

```sh
git clone https://github.com/konzumik/strawberry-remote
cd strawberry-remote
./install.sh                     # ставит в ~/.local/share/strawberry-remote и запускает пользовательскую службу systemd
```

Или вручную: `python3 -I server/strawberry_remote.py`. Остальные команды:

```sh
python3 -I server/strawberry_remote.py devices      # доверенные телефоны
python3 -I server/strawberry_remote.py revoke ИМЯ   # отозвать телефон
python3 -I server/strawberry_remote.py sinks        # выходы звука — для переключателя ниже
journalctl --user -u strawberry-remote -f           # лог службы
```

Порты: TCP 8790 (HTTP) и UDP 8791 (поиск). Фаервол Fedora Workstation их уже пропускает; в других системах открой их
для локальной сети.

**Переключатель «Наушники ↔ Колонка».** Переносит звук Strawberry между двумя выходами. Запусти `sinks`, впиши два
имени в `~/.config/strawberry-remote/config.json` и перезапусти сервер:

```json
{"outputs": {"phones": "alsa_output.…", "speaker": "alsa_output.…"}}
```

Без этого файла переключателя в приложении просто нет.

**Тема рабочего стола (по желанию).** По умолчанию приложение в системных цветах. Если рабочий стол держит активную
тему ссылкой `~/.config/hypr/themes/current` (в сборках Hyprland так часто делают), сервер заодно отдаёт палитру этой
темы из `server/themes.json`, а в настройках приложения (шестерёнка) можно переключить **Цвета** на **Тема ПК**: пульт
возьмёт цвета, шрифт и размытые обои темы и будет на лету следовать за её сменой. Теме, которой нет в `themes.json`,
достаётся палитра `haunted`; чтобы совпадало, допиши туда свою. Без этой ссылки сервер ничего не отдаёт, и приложение
просто остаётся в системных цветах.

Уведомления и вывод команд — на английском, или на русском, если локаль ПК русская.

## Телефон

Android 13 или новее. Собрать APK (нужны JDK 17+ и Android SDK):

```sh
cd android && ./gradlew dist     # → dist/StrawberryRemote-<версия>.apk
adb install -r ../dist/StrawberryRemote-*.apk
```

## Лицензия

GPL-3.0, потому что иконка клубники взята из Strawberry (GPL-3.0). Шрифт Tektur — под SIL Open Font License 1.1,
иконки — Material Icons (Apache-2.0); их лицензии лежат в [`licenses/`](licenses).
