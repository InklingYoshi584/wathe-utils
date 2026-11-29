#!/usr/bin/env python3
"""Widen Wathe's train scenery window in the dependency jar.

While the train moves, Wathe's scene renderer stops drawing ordinary terrain and repaints only
the chunks within a fixed window of the vehicle (160 blocks, 320 at sundown); everything farther
away is dropped. That window is a literal inside Wathe's own mixin class, so the only way to
change it without copying Wathe's implementation into this project is to rewrite the two
constants in the compiled mixin.

The window widths live in `SceneryWorldRendererMixin` as `sipush` instructions, which are three
bytes each, so a replacement of the same width needs no other change. Running this against the
Loom remapped jar is picked up by the development client on its next start; a Gradle dependency
refresh re-creates the jar and the patch has to be applied again.

Usage:
    tools/patch-wathe-scenery.py [--day 260] [--sundown 420] [--jar PATH] [--dry-run]
"""

from __future__ import annotations

import argparse
import shutil
import sys
import zipfile
from pathlib import Path

CLASS = "dev/doctor4t/wathe/mixin/client/scenery/SceneryWorldRendererMixin.class"
DEFAULT_JAR = (
    ".gradle/loom-cache/remapped_mods/remapped/maven/modrinth/"
    "wathe-652de5e3/1.4.1-1.21.1/wathe-652de5e3-1.4.1-1.21.1.jar"
)


def sipush(value: int) -> bytes:
    if not 0 <= value <= 0x7FFF:
        raise ValueError(f"{value} does not fit a sipush")
    return bytes((0x11, value >> 8, value & 0xFF))


def patch_jar(jar: Path, day: int, sundown: int, dry_run: bool) -> int:
    with zipfile.ZipFile(jar) as source:
        members = source.infolist()
        payload = {member.filename: source.read(member.filename) for member in members}

    data = payload[CLASS]
    changed = 0
    for old, new in ((sipush(160), sipush(day)), (sipush(320), sipush(sundown))):
        count = data.count(old)
        if count != 1:
            print(f"expected one {old.hex()} in {CLASS}, found {count}", file=sys.stderr)
            return 1
        data = data.replace(old, new)
        changed += 1
    payload[CLASS] = data
    if dry_run:
        print(f"would rewrite {changed} constant(s) in {jar}")
        return 0

    backup = jar.with_suffix(jar.suffix + ".orig")
    if not backup.exists():
        shutil.copy2(jar, backup)
    rebuilt = jar.with_suffix(".tmp")
    with zipfile.ZipFile(rebuilt, "w", zipfile.ZIP_DEFLATED) as target:
        for member in members:
            target.writestr(member, payload[member.filename])
    rebuilt.replace(jar)
    print(f"window now {day} blocks ({sundown} at sundown); backup at {backup}")
    return 0


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--day", type=int, default=260)
    parser.add_argument("--sundown", type=int, default=420)
    parser.add_argument("--jar", type=Path, default=Path(DEFAULT_JAR))
    parser.add_argument("--dry-run", action="store_true")
    args = parser.parse_args()
    if not args.jar.is_file():
        print(f"no jar at {args.jar}", file=sys.stderr)
        return 1
    return patch_jar(args.jar, args.day, args.sundown, args.dry_run)


if __name__ == "__main__":
    raise SystemExit(main())
