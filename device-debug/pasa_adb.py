#!/usr/bin/env python3
"""ADB-хелпер для ручной проверки Pasa Lift на телефоне."""

from __future__ import annotations

import argparse
import subprocess
import sys
import time
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parent
OUT = ROOT / "out"
PACKAGE = "com.pasa.lift"
ACTIVITY = f"{PACKAGE}/com.pasa.lift.MainActivity"
DUMP_REMOTE = "/sdcard/pasa-lift-ui.xml"
TABS = [
    "Профиль",
    "Каталог",
    "Программа",
]


def adb(*args: str, timeout: int = 25, binary: bool = False) -> subprocess.CompletedProcess:
    return subprocess.run(
        ["adb", *args],
        capture_output=True,
        timeout=timeout,
        text=not binary,
    )


def ensure_out() -> Path:
    OUT.mkdir(parents=True, exist_ok=True)
    return OUT


def dump_xml(path: Path | None = None) -> ET.Element:
    ensure_out()
    target = path or (OUT / "cur.xml")
    adb("shell", "uiautomator", "dump", DUMP_REMOTE)
    pulled = adb("pull", DUMP_REMOTE, str(target))
    if pulled.returncode != 0 or not target.is_file() or target.stat().st_size == 0:
        time.sleep(0.4)
        adb("shell", "uiautomator", "dump", DUMP_REMOTE)
        adb("pull", DUMP_REMOTE, str(target))
    return ET.parse(target).getroot()


def parse_bounds(bounds: str) -> tuple[int, int, int, int]:
    left, right = bounds.split("][")
    x1, y1 = map(int, left[1:].split(","))
    x2, y2 = map(int, right[:-1].split(","))
    return x1, y1, x2, y2


def center(bounds: str) -> tuple[int, int]:
    x1, y1, x2, y2 = parse_bounds(bounds)
    return (x1 + x2) // 2, (y1 + y2) // 2


def nodes(root: ET.Element) -> list[ET.Element]:
    found = []
    for node in root.iter("node"):
        bounds = node.attrib.get("bounds", "")
        if bounds and bounds != "[0,0][0,0]":
            found.append(node)
    return found


def label(node: ET.Element) -> str:
    return (node.attrib.get("text") or node.attrib.get("content-desc") or "").strip()


def find_nodes(root: ET.Element, text: str, exact: bool = False) -> list[ET.Element]:
    hits = []
    for node in nodes(root):
        value = label(node)
        if not value:
            continue
        if value == text if exact else text in value:
            hits.append(node)
    return hits


def tap_xy(x: int, y: int) -> None:
    adb("shell", "input", "tap", str(x), str(y))


def tap_bounds(bounds: str) -> tuple[int, int]:
    x, y = center(bounds)
    tap_xy(x, y)
    return x, y


def swipe(x1: int, y1: int, x2: int, y2: int, ms: int = 280) -> None:
    adb("shell", "input", "swipe", str(x1), str(y1), str(x2), str(y2), str(ms))


def screenshot(name: str) -> Path:
    ensure_out()
    path = OUT / f"{name}.png"
    with path.open("wb") as handle:
        subprocess.run(["adb", "exec-out", "screencap", "-p"], stdout=handle, check=True)
    return path


def window_dump() -> str:
    return adb("shell", "dumpsys", "window").stdout


def screen_size() -> tuple[int, int]:
    raw = adb("shell", "wm", "size").stdout
    for line in raw.splitlines():
        if ":" not in line:
            continue
        value = line.split(":", 1)[1].strip()
        if "x" not in value:
            continue
        width, height = value.split("x", 1)
        try:
            return int(width), int(height)
        except ValueError:
            continue
    return 720, 1600


def status() -> dict[str, str]:
    devices = adb("devices", "-l").stdout.strip()
    pid = adb("shell", "pidof", PACKAGE).stdout.strip()
    power = adb("shell", "dumpsys", "power").stdout
    window = window_dump()
    wakefulness = next((line.strip() for line in power.splitlines() if "mWakefulness=" in line), "")
    locked = "isKeyguardShowing=true" in window
    focus = next((line.strip() for line in window.splitlines() if "mCurrentFocus=" in line), "")
    keep = "KEEP_SCREEN_ON" in adb("shell", "dumpsys", "window", "windows").stdout
    width, height = screen_size()
    return {
        "devices": devices,
        "pid": pid or "-",
        "wakefulness": wakefulness,
        "locked": str(locked),
        "focus": focus,
        "keep_screen_on": str(keep),
        "screen": f"{width}x{height}",
    }


def print_status() -> int:
    info = status()
    for key in ("devices", "pid", "wakefulness", "locked", "focus", "keep_screen_on", "screen"):
        print(f"{key}: {info[key]}")
    if info["locked"] == "True":
        print("Телефон заблокирован. Нужен PIN пользователя, угадывать его нельзя.")
        return 2
    if not info["pid"] or info["pid"] == "-":
        print("Приложение не запущено.")
        return 1
    return 0


def keep_awake() -> None:
    adb("shell", "svc", "power", "stayon", "usb")
    print("stayon usb включён. Если экран всё равно гаснет, разблокируйте телефон.")


def wait_ui(seconds: float = 1.2) -> None:
    time.sleep(seconds)


def tap_text(text: str, exact: bool = False) -> int:
    root = dump_xml()
    hits = find_nodes(root, text, exact=exact)
    _, height = screen_size()
    visible = []
    for node in hits:
        _, y1, _, y2 = parse_bounds(node.attrib["bounds"])
        if 80 <= y1 <= height - 80 and y2 > y1:
            visible.append(node)
    if not visible:
        print(f"Не найдено: {text}")
        return 2
    x, y = tap_bounds(visible[0].attrib["bounds"])
    print(f"tap {label(visible[0])!r} @ {x},{y}")
    return 0


def tab_nodes(root: ET.Element, name: str) -> list[ET.Element]:
    _, height = screen_size()
    hits = []
    for node in nodes(root):
        value = label(node)
        desc = (node.attrib.get("content-desc") or "").strip()
        text = (node.attrib.get("text") or "").strip()
        if name not in {value, desc, text}:
            continue
        _, y1, _, _ = parse_bounds(node.attrib["bounds"])
        if y1 >= int(height * 0.75):
            hits.append(node)
    return hits


def open_tab(name: str) -> int:
    if name not in TABS:
        print("Неизвестная вкладка:", name)
        print("Доступны:", ", ".join(TABS))
        return 2
    root = dump_xml()
    hits = tab_nodes(root, name)
    if not hits:
        print(f"Вкладка не найдена: {name}")
        return 2
    tap_bounds(hits[0].attrib["bounds"])
    wait_ui()
    print(f"tab {name}")
    return 0


def scroll_screen(direction: str) -> None:
    width, height = screen_size()
    x = width // 2
    top = int(height * 0.28)
    bottom = int(height * 0.72)
    if direction == "down":
        swipe(x, bottom, x, top, 280)
    else:
        swipe(x, top, x, bottom, 280)
    wait_ui(0.4)


def print_dump() -> None:
    root = dump_xml()
    for node in nodes(root):
        value = label(node)
        if not value:
            continue
        extra = ""
        if node.attrib.get("checkable") == "true":
            extra = f" checked={node.attrib.get('checked')}"
        print(f"{node.attrib.get('bounds')} {value}{extra}")


def launch_app() -> None:
    adb("shell", "am", "start", "-n", ACTIVITY)
    wait_ui(1.5)


def restart_app() -> None:
    adb("shell", "am", "force-stop", PACKAGE)
    wait_ui(0.4)
    launch_app()


def prepare() -> int:
    keep_awake()
    info = status()
    if "device" not in info["devices"]:
        print(info["devices"])
        return 1
    if info["locked"] == "True":
        print("Разблокируйте телефон PIN-кодом.")
        return 2
    if info["pid"] == "-":
        launch_app()
    return print_status()


def build_parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(description="Проверка Pasa Lift по USB")
    sub = parser.add_subparsers(dest="cmd", required=True)
    sub.add_parser("status")
    sub.add_parser("prepare")
    sub.add_parser("keep-awake")
    sub.add_parser("dump")
    sub.add_parser("launch")
    sub.add_parser("restart")
    shot = sub.add_parser("shot")
    shot.add_argument("name")
    tap = sub.add_parser("tap")
    tap.add_argument("text")
    tap.add_argument("--exact", action="store_true")
    tab = sub.add_parser("tab")
    tab.add_argument("name")
    scroll = sub.add_parser("scroll")
    scroll.add_argument("direction", choices=("up", "down"))
    return parser


def main() -> int:
    args = build_parser().parse_args()
    if args.cmd == "status":
        return print_status()
    if args.cmd == "prepare":
        return prepare()
    if args.cmd == "keep-awake":
        keep_awake()
        return 0
    if args.cmd == "dump":
        print_dump()
        return 0
    if args.cmd == "launch":
        launch_app()
        return print_status()
    if args.cmd == "restart":
        restart_app()
        return print_status()
    if args.cmd == "shot":
        path = screenshot(args.name)
        print(path)
        return 0
    if args.cmd == "tap":
        return tap_text(args.text, exact=args.exact)
    if args.cmd == "tab":
        return open_tab(args.name)
    if args.cmd == "scroll":
        scroll_screen(args.direction)
        return 0
    return 1


if __name__ == "__main__":
    sys.exit(main())
