"""Validate Duo 2 Home and Overview touch bounds in open-book natural rotation."""

import argparse
from pathlib import Path
import re
import subprocess
from xml.etree import ElementTree


PANES = {"left": (0, 1344), "right": (1410, 2754)}
SERVICE = "com.android.launcher3/com.android.quickstep.TouchInteractionService"


def on_pane(bounds, side):
    left, top, right, bottom = bounds
    start, end = PANES[side]
    return start <= left < right <= end and 0 <= top < bottom <= 1892


def check_home(path):
    root = ElementTree.parse(path)
    docks = [node for node in root.iter("node")
             if node.get("resource-id", "").endswith(":id/hotseat")]
    icons = [icon for dock in docks for icon in dock.iter("node")
             if icon.get("clickable") == "true" and icon.get("content-desc")]
    if not icons:
        raise ValueError("No labeled clickable Home dock icons in this capture")
    for icon in icons:
        bounds = tuple(map(int, re.findall(r"-?\d+", icon.get("bounds", ""))))
        if len(bounds) != 4 or not any(on_pane(bounds, side) for side in PANES):
            raise ValueError(f"Home dock icon crosses the hinge or a display edge: {bounds}")
    print(f"PASS: {len(icons)} Home dock targets are on glass")


def check_overview(side, quickstep, windows):
    regions = re.findall(
        r'lastSetTouchableBounds=Rect\((-?\d+), (-?\d+) - (-?\d+), (-?\d+)\), '
        r'lastSetTouchableReason="Transient Taskbar is in Overview", '
        r'lastSetTouchableInsets=TOUCHABLE_INSETS_REGION', quickstep)
    if not regions:
        raise ValueError("No active Overview taskbar touch region; open Overview first")
    if len(regions) != 1:
        raise ValueError(f"Expected one active Overview touch region, found {len(regions)}")
    blocks = re.split(r"(?m)^  Window #\d+ ", windows)[1:]
    taskbars = [block for block in blocks
                if re.match(r"Window\{[^\n]+ Taskbar\}:\n", block)
                and re.search(r"(?m)^\s*isVisible=true$", block)]
    if len(taskbars) != 1:
        raise ValueError(f"Expected one visible Taskbar window, found {len(taskbars)}")
    frame = re.search(r"(?m)^\s*Frames:[^\n]+?\bframe=\[(-?\d+),(-?\d+)\]", taskbars[0])
    if not frame:
        raise ValueError("Missing Taskbar window origin")
    x, y = map(int, frame.groups())
    left, top, right, bottom = map(int, regions[0])
    bounds = left + x, top + y, right + x, bottom + y
    if not on_pane(bounds, side):
        raise ValueError(f"Overview taskbar input {bounds} is outside the {side} screen")
    print(f"PASS: Overview taskbar touch bounds {bounds} are on the {side} screen")


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    modes = cli.add_subparsers(dest="mode", required=True)
    home = modes.add_parser("home", help="Inspect an existing UIAutomator Home XML")
    home.add_argument("xml", type=Path)
    overview = modes.add_parser("overview", help="Inspect local Overview on the indicated side")
    overview.add_argument("side", choices=tuple(PANES))
    overview.add_argument("--serial", help="ADB device selector (defaults to adb's selection)")
    overview.add_argument("--quickstep", type=Path, help="Saved Quickstep activity service dump")
    overview.add_argument("--windows", type=Path, help="WindowManager windows dump from the same scene")
    args = cli.parse_args()
    try:
        if args.mode == "home":
            check_home(args.xml)
            return
        if args.quickstep or args.windows:
            if not (args.quickstep and args.windows) or args.serial:
                cli.error("For offline checks, pass both dumps and omit --serial")
            dumps = [path.read_text(encoding="utf-8-sig") for path in (args.quickstep, args.windows)]
        else:
            adb = ["adb", "-s", args.serial] if args.serial else ["adb"]
            commands = [["activity", "service", SERVICE], ["window", "windows"]]
            dumps = [subprocess.check_output([*adb, "shell", "dumpsys", *command],
                                             text=True, encoding="utf-8", timeout=30)
                     for command in commands]
        check_overview(args.side, *dumps)
    except (OSError, ValueError, ElementTree.ParseError, subprocess.SubprocessError) as exc:
        cli.exit(1, f"FAIL: {exc}\n")


if __name__ == "__main__":
    main()
