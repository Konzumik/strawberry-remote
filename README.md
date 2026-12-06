<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/hero-dark.png">
    <img src="docs/hero-light.png" alt="Strawberry Remote — now playing with the cover and the list of playlists on an Android phone" width="100%">
  </picture>
</p>

**English** · [Русский](README.ru.md)

Built with [Claude Code](https://claude.com/claude-code) — Anthropic's AI coding agent is my pair programmer on this project.

# Strawberry Remote

An Android remote for [Strawberry Music Player](https://github.com/strawberrymusicplayer/strawberry) running on your
Linux PC, over the local network (or WireGuard): what's playing with the cover, seeking, volume, shuffle/repeat,
playlists and their tracks with search across all of them, and a headphones ↔ speaker switch. The phone's volume
keys change the volume on the PC.

The app is built with Material 3 Expressive and takes its colors from your phone's wallpaper (Material You), light
or dark with the system. It speaks English and Russian: it follows the phone's language, or pick one for the app in
Android settings.

> **This is not an official Strawberry project.** Strawberry is made by
> [Jonas Kvinge](https://github.com/jonaski) and its contributors, originally forked from Clementine in 2018. Huge
> respect to them: it's the best music player and collection organizer on Linux, and this remote exists only because
> Strawberry is so good to use. If you like it, [support Strawberry](https://github.com/sponsors/jonaski).

## How it works

A small server on the PC talks to Strawberry over MPRIS (D-Bus) and reads playlists from Strawberry's own database
(read-only). The phone finds the server with a UDP broadcast and gets live updates over HTTP (server-sent events).

A new phone gets in only after you allow it on the PC: a notification with a code pops up, and the code must match
the one on the phone. Trusted phones are stored as token hashes in `~/.config/strawberry-remote/devices.json`.
Traffic on the local network is plain HTTP, so use it on a network you trust (or over WireGuard).

## PC

Needs Python 3 with PyGObject (already there on Fedora and most GNOME/KDE desktops), `pactl` for the output switch and
`notify-send` with a notification daemon that supports actions (GNOME, KDE, mako, dunst, swaync). Pillow is optional: with it, covers are
resized before they go to the phone.

```sh
git clone https://github.com/konzumik/strawberry-remote
cd strawberry-remote
./install.sh                     # installs to ~/.local/share/strawberry-remote and starts a systemd user service
```

Or run it by hand: `python3 -I server/strawberry_remote.py`. Other commands:

```sh
python3 -I server/strawberry_remote.py devices      # trusted phones
python3 -I server/strawberry_remote.py revoke NAME  # remove a phone
python3 -I server/strawberry_remote.py sinks        # audio outputs, for the switch below
journalctl --user -u strawberry-remote -f           # log of the service
```

Ports: TCP 8790 (HTTP) and UDP 8791 (discovery). Fedora Workstation's firewall already allows them; elsewhere open
them for your local network.

**Headphones ↔ speaker switch.** It moves Strawberry's playback between two outputs. Run `sinks`, then put two of the
names into `~/.config/strawberry-remote/config.json` and restart the server:

```json
{"outputs": {"phones": "alsa_output.…", "speaker": "alsa_output.…"}}
```

Without this file the switch is simply hidden in the app.

**Desktop theme (optional).** By default the app uses the system colors. If your desktop keeps the active theme as a
`~/.config/hypr/themes/current` symlink (Hyprland setups often do), the server also shares that theme's palette from
`server/themes.json`, and in the app's settings (the gear icon) you can switch **Colors** to **Desktop theme**: the
remote then takes the theme's colors, font and blurred wallpaper and follows theme changes live. A theme that isn't
in `themes.json` gets the `haunted` palette; add your own entry there to match it. Without the symlink nothing is
shared and the app simply stays in the system colors.

Notifications and command output are in English, or in Russian when the PC's locale is Russian.

## Phone

Android 13 or newer. Build the APK (needs JDK 17+ and the Android SDK):

```sh
cd android && ./gradlew dist     # → dist/StrawberryRemote-<version>.apk
adb install -r ../dist/StrawberryRemote-*.apk
```

## License

GPL-3.0, because the strawberry icon comes from Strawberry (GPL-3.0). The Tektur font is under the SIL Open Font
License 1.1, the icons are Material Icons (Apache-2.0); their licenses are in [`licenses/`](licenses).
