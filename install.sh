#!/bin/sh
# Installs the PC side of Strawberry Remote for the current user and starts it with the graphical session.
# Ставит серверную часть пульта для текущего пользователя и запускает её вместе с графической сессией.
set -e
cd "$(dirname "$0")/server"
dest="$HOME/.local/share/strawberry-remote"
install -Dm755 strawberry_remote.py "$dest/strawberry_remote.py"
install -Dm644 themes.json "$dest/themes.json"
install -Dm644 strawberry-remote.service "$HOME/.config/systemd/user/strawberry-remote.service"
systemctl --user daemon-reload
systemctl --user enable --now strawberry-remote.service
echo "Strawberry Remote server is running (journalctl --user -u strawberry-remote -f for the log)."
