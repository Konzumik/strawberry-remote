#!/usr/bin/python3 -I
"""Strawberry Remote: the server for the Strawberry Remote phone app.

Talks to Strawberry over MPRIS (D-Bus), reads playlists from its database (read-only) and serves
everything to the phone over the local network: HTTP + an event stream (SSE). The phone finds the
server with a UDP broadcast. A new phone connects only after "Allow" in a notification on the PC;
trusted phones are kept in ~/.config/strawberry-remote/devices.json.

  strawberry_remote.py              run the server
  strawberry_remote.py devices      list trusted phones
  strawberry_remote.py revoke NAME  revoke a phone (by name or id)
  strawberry_remote.py sinks        audio outputs, for the switch in config.json
"""
import gi

gi.require_version("Gio", "2.0")
gi.require_version("GLib", "2.0")
from gi.repository import Gio, GLib  # noqa: E402

import hashlib  # noqa: E402
import hmac  # noqa: E402
import io  # noqa: E402
import json  # noqa: E402
import os  # noqa: E402
import re  # noqa: E402
import secrets  # noqa: E402
import socket  # noqa: E402
import sqlite3  # noqa: E402
import subprocess  # noqa: E402
import sys  # noqa: E402
import threading  # noqa: E402
import time  # noqa: E402
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer  # noqa: E402
from pathlib import Path  # noqa: E402
from urllib.parse import parse_qs, unquote, urlparse  # noqa: E402

VERSION = "1.0"
HTTP_PORT = 8790
DISCOVERY_PORT = 8791
DISCOVERY_ASK = b"STRAWBERRY-REMOTE-DISCOVER"

HOME = Path.home()
CONF_DIR = HOME / ".config" / "strawberry-remote"
DEVICES_FILE = CONF_DIR / "devices.json"
CONFIG_FILE = CONF_DIR / "config.json"
SERVER_ID_FILE = CONF_DIR / "server-id"
DB_FILE = HOME / ".local/share/strawberry/strawberry/strawberry.db"
THEMES_DIR = HOME / ".config/hypr/themes"
THEMES_JSON = Path(__file__).resolve().parent / "themes.json"

MPRIS_NAME = "org.mpris.MediaPlayer2.strawberry"
MPRIS_PATH = "/org/mpris/MediaPlayer2"
PLAYER = "org.mpris.MediaPlayer2.Player"
PLAYLISTS = "org.mpris.MediaPlayer2.Playlists"
PLAYLIST_PATH = "/org/strawberrymusicplayer/strawberry/PlaylistId/"



def load_sinks():
    """Выходы для переключателя «Наушники ↔ Колонка» — имена sink'ов из config.json:
    {"outputs": {"phones": "<sink>", "speaker": "<sink>"}}. Не настроено — переключателя нет."""
    try:
        outs = json.loads(CONFIG_FILE.read_text()).get("outputs", {})
    except (OSError, ValueError, AttributeError):
        return {}
    if isinstance(outs, dict) and all(isinstance(outs.get(k), str) and outs[k] for k in ("phones", "speaker")):
        return {"phones": outs["phones"], "speaker": outs["speaker"]}
    return {}


SINKS = load_sinks()

PAIR_TIMEOUT = 90  # секунд на «Разрешить» на ПК


def _russian():
    for var in ("LC_ALL", "LC_MESSAGES", "LANG"):
        v = os.environ.get(var)
        if v:
            return v.startswith("ru")
    return False


RU = _russian()


def tr(en, ru):
    """Сообщения для человека: английские, русские — если локаль русская."""
    return ru if RU else en


def log(*a):
    print(time.strftime("%H:%M:%S"), *a, flush=True)


# ─────────────────────────── доверенные телефоны ───────────────────────────


class Devices:
    """devices.json: {"devices": [{id, name, token_sha256, added, last_seen}]}. Токены хранятся только хэшем."""

    def __init__(self):
        self.lock = threading.Lock()
        self.mtime = None
        self.items = []

    def _load(self):
        try:
            m = DEVICES_FILE.stat().st_mtime_ns
        except FileNotFoundError:
            self.items, self.mtime = [], None
            return
        if m != self.mtime:
            try:
                self.items = json.loads(DEVICES_FILE.read_text()).get("devices", [])
            except (OSError, ValueError):
                self.items = []
            self.mtime = m

    def _save(self):
        CONF_DIR.mkdir(parents=True, exist_ok=True)
        tmp = DEVICES_FILE.with_suffix(".tmp")
        with open(os.open(tmp, os.O_WRONLY | os.O_CREAT | os.O_TRUNC, 0o600), "w") as f:
            json.dump({"devices": self.items}, f, ensure_ascii=False, indent=2)
        os.replace(tmp, DEVICES_FILE)
        self.mtime = DEVICES_FILE.stat().st_mtime_ns

    def check(self, token):
        """Имя телефона по токену или None. Файл перечитывается, если его поменяли (revoke)."""
        if not token:
            return None
        h = hashlib.sha256(token.encode()).hexdigest()
        with self.lock:
            self._load()
            for d in self.items:
                if hmac.compare_digest(d.get("token_sha256", ""), h):
                    if time.time() - d.get("last_seen", 0) > 600:
                        d["last_seen"] = int(time.time())
                        self._save()
                    return d["name"]
        return None

    def add(self, dev_id, name):
        token = secrets.token_urlsafe(32)
        with self.lock:
            self._load()
            self.items = [d for d in self.items if d.get("id") != dev_id]
            self.items.append({
                "id": dev_id, "name": name,
                "token_sha256": hashlib.sha256(token.encode()).hexdigest(),
                "added": time.strftime("%Y-%m-%d %H:%M"), "last_seen": int(time.time()),
            })
            self._save()
        return token

    def remove(self, key):
        with self.lock:
            self._load()
            before = len(self.items)
            self.items = [d for d in self.items if key not in (d.get("id"), d.get("name"))]
            if len(self.items) != before:
                self._save()
            return before - len(self.items)

    def all(self):
        with self.lock:
            self._load()
            return list(self.items)


DEVICES = Devices()


# ─────────────────────────────── MPRIS ───────────────────────────────


BUS = Gio.bus_get_sync(Gio.BusType.SESSION, None)


def dbus_call(iface, method, args=None, reply=None, timeout=3000):
    return BUS.call_sync(MPRIS_NAME, MPRIS_PATH, iface, method, args,
                         GLib.VariantType(reply) if reply else None,
                         Gio.DBusCallFlags.NO_AUTO_START, timeout, None)


def get_all(iface):
    r = dbus_call("org.freedesktop.DBus.Properties", "GetAll", GLib.Variant("(s)", (iface,)), "(a{sv})")
    return r.unpack()[0]


def set_prop(iface, name, variant):
    dbus_call("org.freedesktop.DBus.Properties", "Set", GLib.Variant("(ssv)", (iface, name, variant)))


def strawberry_running():
    r = BUS.call_sync("org.freedesktop.DBus", "/org/freedesktop/DBus", "org.freedesktop.DBus",
                      "NameHasOwner", GLib.Variant("(s)", (MPRIS_NAME,)), GLib.VariantType("(b)"),
                      Gio.DBusCallFlags.NONE, 2000, None)
    return r.unpack()[0]


def playlist_id(path):
    m = re.search(r"/PlaylistId/(\d+)$", path or "")
    return int(m.group(1)) if m else None


# ───────────────────────────── база Strawberry ─────────────────────────────


def norm_url(u):
    return unquote(u or "")


class Library:
    """Плейлисты из strawberry.db, только чтение. Кэш до изменения файла базы."""

    def __init__(self):
        self.lock = threading.Lock()
        self.stamp = None
        self.playlists = []
        self.tracks = {}

    def _db_stamp(self):
        st = []
        for suffix in ("", "-wal"):
            try:
                s = os.stat(str(DB_FILE) + suffix)
                st.append((s.st_mtime_ns, s.st_size))
            except FileNotFoundError:
                st.append(None)
        return tuple(st)

    def _refresh(self):
        stamp = self._db_stamp()
        if stamp == self.stamp:
            return
        con = sqlite3.connect(f"file:{DB_FILE}?mode=ro", uri=True, timeout=2)
        try:
            pls = con.execute("SELECT rowid, name FROM playlists WHERE name != '' ORDER BY ui_order").fetchall()
            q = """SELECT p.playlist,
                          COALESCE(NULLIF(p.title, ''), s.title, ''),
                          COALESCE(NULLIF(p.artist, ''), s.artist, ''),
                          COALESCE(NULLIF(p.album, ''), s.album, ''),
                          COALESCE(NULLIF(NULLIF(p.length, -1), 0), s.length, 0),
                          COALESCE(NULLIF(p.url, ''), s.url, '')
                   FROM playlist_items p LEFT JOIN songs s ON s.rowid = p.collection_id
                   ORDER BY p.playlist, p.rowid"""
            tracks = {pid: [] for pid, _ in pls}
            for pid, title, artist, album, length, url in con.execute(q):
                if pid not in tracks:
                    continue
                url = norm_url(url)
                if not title:
                    title = Path(urlparse(url).path).stem or tr("Untitled", "Без названия")
                tracks[pid].append({
                    "title": title, "artist": artist, "album": album,
                    "length": max(length, 0) / 1e9, "url": url,
                })
        finally:
            con.close()
        self.playlists = [{"id": pid, "name": name, "count": len(tracks[pid])} for pid, name in pls]
        self.tracks = tracks
        self.stamp = stamp

    def get_playlists(self):
        with self.lock:
            self._refresh()
            return self.playlists

    def get_tracks(self, pid):
        with self.lock:
            self._refresh()
            return self.tracks.get(pid, [])

    def index_of(self, pid, url):
        if pid is None or not url:
            return None
        url = norm_url(url)
        for i, t in enumerate(self.get_tracks(pid)):
            if t["url"] == url:
                return i
        return None

    def locate(self, url, prefer=()):
        """(id плейлиста, номер трека) для играющего файла: сначала в плейлистах из prefer, потом во всех."""
        if not url:
            return None, None
        names = {p["id"] for p in self.get_playlists()}
        for pid in [*prefer, *names]:
            if pid in names:
                i = self.index_of(pid, url)
                if i is not None:
                    return pid, i
        return None, None

    def name_of(self, pid):
        return next((p["name"] for p in self.get_playlists() if p["id"] == pid), None)

    def search(self, query, limit=150):
        """Поиск по названию, исполнителю и альбому во всех плейлистах."""
        words = query.lower().split()
        if not words:
            return []
        out = []
        for pl in self.get_playlists():
            for i, t in enumerate(self.get_tracks(pl["id"])):
                hay = f'{t["title"]} {t["artist"]} {t["album"]}'.lower()
                if all(w in hay for w in words):
                    out.append({"playlist": pl["id"], "playlist_name": pl["name"], "index": i,
                                "title": t["title"], "artist": t["artist"], "album": t["album"],
                                "length": t["length"]})
                    if len(out) >= limit:
                        return out
        return out


LIB = Library()


# ─────────────────────────────── звук ───────────────────────────────


def pactl_short(what):
    out = subprocess.run(["pactl", "list", "short", what], capture_output=True, text=True, timeout=3).stdout
    return [line.split("\t") for line in out.splitlines() if line.strip()]


def strawberry_inputs():
    """[(номер потока, номер sink)] всех потоков Strawberry. JSON у pactl ломается на кириллице — только short."""
    clients = {c[0] for c in pactl_short("clients") if len(c) > 2 and c[2] == "strawberry"}
    return [(i[0], i[1]) for i in pactl_short("sink-inputs") if len(i) > 2 and i[2] in clients]


def current_output():
    try:
        sinks = {s[0]: s[1] for s in pactl_short("sinks") if len(s) > 1}
        for _, sink in strawberry_inputs():
            name = sinks.get(sink)
            for key, sink_name in SINKS.items():
                if name == sink_name:
                    return key
    except (OSError, subprocess.SubprocessError):
        pass
    return None


def set_output(target):
    if not SINKS:
        return False
    inputs = strawberry_inputs()
    if target == "toggle":
        target = "speaker" if current_output() != "speaker" else "phones"
    for idx, _ in inputs:
        subprocess.run(["pactl", "move-sink-input", idx, SINKS[target]], timeout=3)
    return bool(inputs)


# ─────────────────────────────── тема ───────────────────────────────


def load_palettes():
    try:
        return json.loads(THEMES_JSON.read_text())
    except (OSError, ValueError):
        return {}


def theme_info():
    """Палитра темы Хайпра для приложения (режим «Тема ПК»). Нет темы Хайпра — None, приложение
    остаётся в системных цветах. Тема не из themes.json — палитра haunted."""
    try:
        name = os.readlink(THEMES_DIR / "current").rstrip("/").split("/")[-1]
    except OSError:
        return None
    pals = load_palettes()
    pal = pals.get(name) or pals.get("haunted")
    return {"name": name, **pal} if pal else None


def wallpaper_file():
    p = THEMES_DIR / "current" / "wallpaper"
    return p.resolve() if p.exists() else None


# ─────────────────────────────── состояние ───────────────────────────────


class State:
    def __init__(self):
        self.cond = threading.Condition()
        self.version = 0
        self.data = {}
        self.cover_path = None
        self.pending = False

    def refresh(self):
        new, cover = build_state()
        with self.cond:
            self.cover_path = cover
            # позиция меняется всегда — сравниваем без неё, чтобы не будить телефоны впустую
            def strip(d):
                return {k: v for k, v in d.items() if k != "position"}
            if strip(new) != strip(self.data) or abs(new.get("position", 0) - self.expected_position()) > 1.5:
                self.data = new
                self.data_time = time.monotonic()
                self.version += 1
                self.cond.notify_all()

    def expected_position(self):
        d = self.data
        if not d:
            return 0
        pos = d.get("position", 0)
        if d.get("status") == "Playing":
            pos += time.monotonic() - getattr(self, "data_time", time.monotonic())
        return pos

    def schedule(self, delay_ms=60):
        """Схлопывает пачку сигналов D-Bus в одно обновление."""
        if self.pending:
            return
        self.pending = True

        def run():
            self.pending = False
            threading.Thread(target=self.refresh, daemon=True).start()
            return False
        GLib.timeout_add(delay_ms, run)

    def snapshot(self):
        with self.cond:
            return self.version, dict(self.data)


def build_state():
    st = {"server": VERSION, "running": False, "theme": theme_info(), "output": current_output(),
          "outputs": bool(SINKS)}
    try:
        if not strawberry_running():
            return st, None
        p = get_all(PLAYER)
    except GLib.Error:
        return st, None
    md = p.get("Metadata", {}) or {}
    art = md.get("mpris:artUrl", "")
    cover = unquote(urlparse(art).path) if art.startswith("file://") else None
    if cover and not os.path.isfile(cover):
        cover = None
    url = md.get("xesam:url", "")
    # MPRIS ActivePlaylist у Strawberry — открытая вкладка, а не играющий плейлист. Играющий ищем по файлу трека:
    # сначала в том, что включали с пульта, потом во вкладке, потом во всех.
    tab = None
    try:
        active = dbus_call("org.freedesktop.DBus.Properties", "Get",
                           GLib.Variant("(ss)", (PLAYLISTS, "ActivePlaylist")), "(v)").unpack()[0]
        if active and active[0]:
            tab = playlist_id(active[1][0])
    except GLib.Error:
        pass
    pid, index = LIB.locate(url, [p for p in (LAST_PLAYLIST[0], tab) if p is not None])
    pl = {"id": pid, "name": LIB.name_of(pid)} if pid is not None else None
    track = None
    if md.get("mpris:trackid") or md.get("xesam:title"):
        track = {
            "id": md.get("mpris:trackid", ""),
            "title": md.get("xesam:title") or Path(urlparse(url).path).stem,
            "artist": ", ".join(md.get("xesam:artist", []) or []),
            "album": md.get("xesam:album", ""),
            "length": (md.get("mpris:length", 0) or 0) / 1e6,
            "cover": hashlib.sha1((cover or "").encode() + str(os.path.getmtime(cover) if cover else 0).encode()).hexdigest()[:12] if cover else None,
        }
    st.update({
        "running": True,
        "status": p.get("PlaybackStatus", "Stopped"),
        "position": (p.get("Position", 0) or 0) / 1e6,
        "volume": round(p.get("Volume", 0) or 0, 3),
        "shuffle": bool(p.get("Shuffle", False)),
        "loop": p.get("LoopStatus", "None"),
        "track": track,
        "playlist": pl,
        "index": index,
    })
    return st, cover


STATE = State()
LAST_PLAYLIST = [None]  # плейлист, который последним включали с пульта
PLAY_LOCK = threading.Lock()


# ─────────────────────────────── команды ───────────────────────────────


def activate_playlist(pid):
    dbus_call(PLAYLISTS, "ActivatePlaylist", GLib.Variant("(o)", (PLAYLIST_PATH + str(pid),)))
    LAST_PLAYLIST[0] = pid


def play_track(pid, idx):
    """Включить трек idx плейлиста pid так, чтобы перемешивание продолжилось от него.

    Strawberry при перемешивании держит свой случайный порядок; трек, выбранный посреди игры, попадает
    в этот порядок куда придётся (бывает последним — и дальше тишина). Если перед выбором остановить
    плеер, Strawberry перемешивает заново и ставит выбранный трек первым. ActivatePlaylist сам включает
    случайный трек — на время переключения плейлиста звук глушится.
    """
    with PLAY_LOCK:
        _, st = STATE.snapshot()
        switch = (st.get("playlist") or {}).get("id") != pid
        volume = get_all(PLAYER).get("Volume", 1.0)
        try:
            if switch:
                set_prop(PLAYER, "Volume", GLib.Variant("d", 0.0))
            dbus_call(PLAYER, "Stop")
            if switch:
                activate_playlist(pid)
                time.sleep(0.25)
                dbus_call(PLAYER, "Stop")
            time.sleep(0.1)
            # --play-track: номер строки (с нуля) в играющем плейлисте; команда уходит в запущенный Strawberry
            subprocess.run(["strawberry", "--play-track", str(idx)], stdout=subprocess.DEVNULL,
                           stderr=subprocess.DEVNULL, timeout=5)
            LAST_PLAYLIST[0] = pid
            if switch:
                time.sleep(0.35)
        finally:
            if switch:
                set_prop(PLAYER, "Volume", GLib.Variant("d", volume))


def run_command(cmd):
    a = cmd.get("action")
    if a == "output":
        target = cmd.get("target", "toggle")
        if target not in ("toggle", *SINKS):
            raise ValueError("target")
        ok = set_output(target)
        STATE.schedule(300)
        return {"ok": ok}
    if not strawberry_running():
        raise RuntimeError("Strawberry is not running")
    if a == "play_pause":
        dbus_call(PLAYER, "PlayPause")
    elif a == "play":
        dbus_call(PLAYER, "Play")
    elif a == "pause":
        dbus_call(PLAYER, "Pause")
    elif a == "next":
        dbus_call(PLAYER, "Next")
    elif a == "prev":
        dbus_call(PLAYER, "Previous")
    elif a == "seek":
        _, st = STATE.snapshot()
        tid = (st.get("track") or {}).get("id")
        if tid:
            dbus_call(PLAYER, "SetPosition", GLib.Variant("(ox)", (tid, int(float(cmd["position"]) * 1e6))))
    elif a == "volume":
        set_prop(PLAYER, "Volume", GLib.Variant("d", min(max(float(cmd["value"]), 0.0), 1.0)))
    elif a == "shuffle":
        set_prop(PLAYER, "Shuffle", GLib.Variant("b", bool(cmd["value"])))
    elif a == "loop":
        if cmd["value"] not in ("None", "Track", "Playlist"):
            raise ValueError("loop")
        set_prop(PLAYER, "LoopStatus", GLib.Variant("s", cmd["value"]))
    elif a == "playlist":
        activate_playlist(int(cmd["id"]))
    elif a == "track":
        pid, idx = int(cmd["playlist"]), int(cmd["index"])
        if not 0 <= idx < len(LIB.get_tracks(pid)):
            raise ValueError("index")
        play_track(pid, idx)
    else:
        raise ValueError("unknown command")
    STATE.schedule(150)
    return {"ok": True}


# ─────────────────────────────── сопряжение ───────────────────────────────


class Pairing:
    """Одно сопряжение за раз. Телефон получает код и ждёт; на ПК уведомление с тем же кодом."""

    def __init__(self):
        self.lock = threading.Lock()
        self.cond = threading.Condition(self.lock)
        self.req = None

    def start(self, dev_id, name):
        with self.lock:
            if self.req and self.req["status"] == "pending":
                return None
            rid = secrets.token_urlsafe(12)
            code = f"{secrets.randbelow(1000000):06d}"
            self.req = {"id": rid, "dev_id": dev_id, "name": name, "code": code, "status": "pending", "token": None}
        threading.Thread(target=self._ask, args=(rid, name, code), daemon=True).start()
        log(f"pairing: “{name}” asks for access, code {code}")
        return rid, code

    def _ask(self, rid, name, code):
        nice = f"{code[:3]} {code[3:]}"
        try:
            r = subprocess.run(
                ["notify-send", "-a", "Strawberry Remote", "-u", "critical", "-i", "phone",
                 "-t", str(PAIR_TIMEOUT * 1000),
                 "-A", "default=" + tr("Allow", "Разрешить"), "-A", "deny=" + tr("Deny", "Отклонить"),
                 tr("Connect a phone to Strawberry?", "Подключить телефон к Strawberry?"),
                 tr(f"“{name}” wants to control the music.\nCode: <b>{nice}</b>, check it matches the phone.\n"
                    "Click to allow, dismiss to deny.",
                    f"«{name}» хочет управлять музыкой.\nКод: <b>{nice}</b> — сверь с телефоном.\n"
                    "Нажми, чтобы разрешить; закрой, чтобы отклонить.")],
                capture_output=True, text=True, timeout=PAIR_TIMEOUT + 5)
            answer = r.stdout.strip()
        except subprocess.TimeoutExpired:
            answer = ""
        with self.lock:
            if not self.req or self.req["id"] != rid:
                return
            if answer == "default":
                self.req["token"] = DEVICES.add(self.req["dev_id"], name)
                self.req["status"] = "allowed"
                log(f"pairing: “{name}” allowed")
            else:
                self.req["status"] = "denied"
                log(f"pairing: “{name}” denied")
            self.req["done"] = time.monotonic()
            self.cond.notify_all()

    def wait(self, rid, timeout=25):
        with self.lock:
            end = time.monotonic() + timeout
            while self.req and self.req["id"] == rid and self.req["status"] == "pending":
                left = end - time.monotonic()
                if left <= 0:
                    break
                self.cond.wait(left)
            if not self.req or self.req["id"] != rid:
                return {"status": "expired"}
            r = {"status": self.req["status"]}
            if r["status"] == "allowed":
                r["token"] = self.req["token"]
                self.req["token"] = None  # токен отдаётся один раз
                self.req["status"] = "used"
            return r


PAIRING = Pairing()


# ─────────────────────────────── HTTP ───────────────────────────────


def server_id():
    try:
        return SERVER_ID_FILE.read_text().strip()
    except OSError:
        CONF_DIR.mkdir(parents=True, exist_ok=True)
        sid = secrets.token_hex(8)
        SERVER_ID_FILE.write_text(sid)
        return sid


def server_name():
    return f"{os.environ.get('USER', 'PC')} @ {socket.gethostname()}"


def image_bytes(path, max_side):
    """JPEG не больше max_side по длинной стороне (Pillow, если есть; иначе файл как есть)."""
    try:
        from PIL import Image
        with Image.open(path) as im:
            im = im.convert("RGB")
            im.thumbnail((max_side, max_side))
            buf = io.BytesIO()
            im.save(buf, "JPEG", quality=88)
            return buf.getvalue(), "image/jpeg"
    except Exception:
        data = Path(path).read_bytes()
        return data, "image/png" if data[:4] == b"\x89PNG" else "image/jpeg"


class Handler(BaseHTTPRequestHandler):
    server_version = "StrawberryRemote/" + VERSION
    protocol_version = "HTTP/1.1"

    def log_message(self, fmt, *args):
        pass

    # ── ответы
    def send_json(self, obj, code=200):
        body = json.dumps(obj, ensure_ascii=False).encode()
        self.send_response(code)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        self.wfile.write(body)

    def send_bytes(self, data, ctype, cache=True):
        self.send_response(200)
        self.send_header("Content-Type", ctype)
        self.send_header("Content-Length", str(len(data)))
        self.send_header("Cache-Control", "max-age=86400" if cache else "no-store")
        self.end_headers()
        self.wfile.write(data)

    def body_json(self):
        n = int(self.headers.get("Content-Length") or 0)
        if n > 65536:
            raise ValueError("request too large")
        return json.loads(self.rfile.read(n) or b"{}")

    def device(self):
        auth = self.headers.get("Authorization", "")
        token = auth[7:] if auth.startswith("Bearer ") else ""
        return DEVICES.check(token)

    # ── маршруты
    def do_GET(self):
        path = urlparse(self.path).path
        try:
            if path == "/api/hello":
                return self.send_json({"app": "strawberry-remote", "version": VERSION, "id": server_id(),
                                       "name": server_name(), "paired": self.device() is not None})
            if path.startswith("/api/pair/"):
                return self.send_json(PAIRING.wait(path.rsplit("/", 1)[1]))
            if self.device() is None:
                return self.send_json({"error": "unauthorized"}, 401)
            if path == "/api/state":
                return self.send_json(STATE.snapshot()[1])
            if path == "/api/events":
                return self.events()
            if path == "/api/playlists":
                return self.send_json(LIB.get_playlists())
            if path == "/api/search":
                q = parse_qs(urlparse(self.path).query).get("q", [""])[0]
                return self.send_json(LIB.search(q[:100]))
            m = re.fullmatch(r"/api/playlist/(\d+)", path)
            if m:
                return self.send_json([{k: t[k] for k in ("title", "artist", "album", "length")}
                                       for t in LIB.get_tracks(int(m.group(1)))])
            if path == "/api/cover":
                cover = STATE.cover_path
                if not cover or not os.path.isfile(cover):
                    return self.send_json({"error": "no cover"}, 404)
                return self.send_bytes(*image_bytes(cover, 900))
            if path == "/api/wallpaper":
                w = wallpaper_file()
                if not w:
                    return self.send_json({"error": "no wallpaper"}, 404)
                return self.send_bytes(*image_bytes(w, 1280))
            return self.send_json({"error": "not found"}, 404)
        except (BrokenPipeError, ConnectionResetError):
            pass

    def do_POST(self):
        path = urlparse(self.path).path
        try:
            body = self.body_json()
        except ValueError:
            return self.send_json({"error": "bad json"}, 400)
        try:
            if path == "/api/pair":
                dev_id = str(body.get("device_id", ""))[:64]
                name = re.sub(r"[<>&\n\r]", "", str(body.get("name", "Phone")))[:40] or "Phone"
                if not dev_id:
                    return self.send_json({"error": "device_id"}, 400)
                r = PAIRING.start(dev_id, name)
                if not r:
                    return self.send_json({"error": "busy"}, 409)
                return self.send_json({"request": r[0], "code": r[1]})
            dev = self.device()
            if dev is None:
                return self.send_json({"error": "unauthorized"}, 401)
            if path == "/api/cmd":
                try:
                    return self.send_json(run_command(body))
                except (KeyError, ValueError, TypeError) as e:
                    return self.send_json({"error": f"bad command: {e}"}, 400)
                except (RuntimeError, GLib.Error) as e:
                    return self.send_json({"error": str(e)}, 503)
            if path == "/api/forget":
                DEVICES.remove(dev)
                return self.send_json({"ok": True})
            return self.send_json({"error": "not found"}, 404)
        except (BrokenPipeError, ConnectionResetError):
            pass

    def events(self):
        """SSE: сразу текущее состояние, дальше — при каждом изменении; пинг раз в 15 с."""
        self.send_response(200)
        self.send_header("Content-Type", "text/event-stream; charset=utf-8")
        self.send_header("Cache-Control", "no-store")
        self.send_header("Connection", "close")
        self.end_headers()
        self.close_connection = True
        seen = -1
        try:
            while True:
                with STATE.cond:
                    if STATE.version == seen:
                        STATE.cond.wait(15)
                    version, data = STATE.version, dict(STATE.data)
                if version != seen:
                    seen = version
                    msg = "event: state\ndata: " + json.dumps(data, ensure_ascii=False) + "\n\n"
                else:
                    if self.device() is None:  # телефон отозвали
                        return
                    msg = ": ping\n\n"
                self.wfile.write(msg.encode())
                self.wfile.flush()
        except (BrokenPipeError, ConnectionResetError, OSError):
            pass


# ─────────────────────────────── поиск в сети ───────────────────────────────


def discovery_loop():
    sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    sock.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
    sock.bind(("", DISCOVERY_PORT))
    while True:
        try:
            data, addr = sock.recvfrom(256)
        except OSError:
            continue
        if data.strip() == DISCOVERY_ASK:
            reply = {"app": "strawberry-remote", "id": server_id(), "name": server_name(), "port": HTTP_PORT}
            try:
                sock.sendto(json.dumps(reply, ensure_ascii=False).encode(), addr)
            except OSError:
                pass


# ─────────────────────────────── источники событий ───────────────────────────────


def watch_dbus():
    def on_signal(*_):
        STATE.schedule()

    BUS.signal_subscribe(MPRIS_NAME, "org.freedesktop.DBus.Properties", "PropertiesChanged",
                         MPRIS_PATH, None, Gio.DBusSignalFlags.NONE, on_signal)
    BUS.signal_subscribe(MPRIS_NAME, PLAYER, "Seeked", MPRIS_PATH, None, Gio.DBusSignalFlags.NONE, on_signal)
    BUS.signal_subscribe("org.freedesktop.DBus", "org.freedesktop.DBus", "NameOwnerChanged",
                         "/org/freedesktop/DBus", MPRIS_NAME, Gio.DBusSignalFlags.NONE, on_signal)


def watch_pactl():
    """pactl subscribe: потоки переехали на другой выход — обновить состояние."""
    while True:
        try:
            p = subprocess.Popen(["pactl", "subscribe"], stdout=subprocess.PIPE, text=True)
            for line in p.stdout:
                if "sink-input" in line:
                    GLib.idle_add(lambda: STATE.schedule(200) or False)
        except OSError:
            pass
        time.sleep(3)


def watch_periodic():
    """Тема (ссылка themes/current) и сверка позиции."""
    last = [None, 0.0]

    def tick():
        theme = theme_info()
        now = time.monotonic()
        if theme != last[0] or now - last[1] > 10:
            last[0], last[1] = theme, now
            STATE.schedule(0)
        return True
    GLib.timeout_add_seconds(1, tick)


# ─────────────────────────────── запуск ───────────────────────────────


def serve():
    server_id()
    STATE.refresh()
    httpd = ThreadingHTTPServer(("0.0.0.0", HTTP_PORT), Handler)
    httpd.daemon_threads = True
    threading.Thread(target=httpd.serve_forever, daemon=True).start()
    threading.Thread(target=discovery_loop, daemon=True).start()
    threading.Thread(target=watch_pactl, daemon=True).start()
    watch_dbus()
    watch_periodic()
    log(f"Strawberry Remote {VERSION}: http://0.0.0.0:{HTTP_PORT}, discovery UDP {DISCOVERY_PORT}, "
        f"trusted phones: {len(DEVICES.all())}")
    GLib.MainLoop().run()


def main(argv):
    if len(argv) > 1 and argv[1] == "devices":
        devs = DEVICES.all()
        if not devs:
            print(tr("No trusted phones.", "Доверенных телефонов нет."))
        for d in devs:
            seen = time.strftime("%Y-%m-%d %H:%M", time.localtime(d.get("last_seen", 0)))
            print(f"{d['name']:<24} id {d['id'][:12]}  " + tr("added", "добавлен") + f" {d.get('added', '?')}  "
                  + tr("last seen", "был") + f" {seen}")
        return 0
    if len(argv) > 2 and argv[1] == "revoke":
        n = DEVICES.remove(argv[2])
        print(tr(f"Revoked: {n}", f"Отозвано: {n}") if n
              else tr("No such phone (see: devices).", "Такого телефона нет (смотри: devices)."))
        return 0 if n else 1
    if len(argv) > 1 and argv[1] == "sinks":
        sinks = [s[1] for s in pactl_short("sinks") if len(s) > 1]
        for name in sinks:
            mark = [k for k, v in SINKS.items() if v == name]
            print(name + (f"   ← {mark[0]}" if mark else ""))
        print(tr(f"\nFor the output switch on the phone, put two of them into {CONFIG_FILE}:",
                 f"\nПереключатель на телефоне: впиши два из них в {CONFIG_FILE}:"))
        print(tr('{"outputs": {"phones": "<headphones>", "speaker": "<speaker>"}}',
                 '{"outputs": {"phones": "<наушники>", "speaker": "<колонка>"}}'))
        return 0
    if len(argv) > 1 and argv[1] in ("-h", "--help", "help"):
        print(__doc__)
        return 0
    serve()
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
