#!/usr/bin/env python3
"""Fill the Modrinth project page from the files in docs/.

Reads the token from ~/.modrinth-token (never printed). With no arguments it only reports the
current state; --apply also re-applies the text, tags, links, icon and gallery, and uploads the
built jar as a draft version.

    tools/modrinth-publish.py                 # report only
    tools/modrinth-publish.py --apply         # push text, images and a draft version
    tools/modrinth-publish.py --apply --no-version
"""
from __future__ import annotations

import argparse
import json
import pathlib
import sys

try:
    import requests
except ImportError:  # pragma: no cover - the tool is optional
    sys.exit("requests is not installed; run it with a Python that has it")

ROOT = pathlib.Path(__file__).resolve().parent.parent
TOKEN_FILE = pathlib.Path.home() / ".modrinth-token"
PROJECT = "wathe-utils"
WATHE_PROJECT = "wathe"
WATHE_VERSION = "1.4.1-1.21.1"  # the only Wathe build this mod supports
API = "https://api.modrinth.com/v2"
HEADERS = {"User-Agent": "wathe-utils-publish/1.0"}

ICON = ROOT / "src/main/resources/assets/wathe_utils/icon.png"
GALLERY = [
    ("ballot.png", True, "The map vote", "Players pick the next map.", 0),
    ("winner-card.png", False, "The winner card",
     "The chosen map, a few seconds before the teleport.", 1),
    ("lobby-hud.png", False, "The lobby HUD",
     "Phase, players ready, and the ready item in the hotbar.", 2),
    ("editor-map-tab.png", False, "The map editor",
     "The Map tab: id, name, time, players, motion and doors.", 3),
    ("editor-look-tab.png", False, "The card art",
     "Icon, background and the two live card previews.", 4),
]


def token() -> str:
    if not TOKEN_FILE.is_file():
        sys.exit(f"no token at {TOKEN_FILE}")
    return TOKEN_FILE.read_text().strip()


def auth(tok: str) -> dict[str, str]:
    return {**HEADERS, "Authorization": tok}


def get(path: str, **kwargs):
    response = requests.get(API + path, headers=HEADERS, timeout=30, **kwargs)
    response.raise_for_status()
    return response.json()


def report(tok: str) -> dict:
    project = requests.get(API + f"/project/{PROJECT}", headers=auth(tok), timeout=30)
    project.raise_for_status()
    data = project.json()
    print(f"project {data['slug']} ({data['id']}) status={data['status']}")
    print(f"  summary: {data['description'][:60]}…")
    print(f"  categories: {data['categories']}")
    print(f"  licence: {(data.get('license') or {}).get('id')}")
    print(f"  icon: {'set' if data.get('icon_url') else 'missing'}")
    print(f"  gallery: {len(data.get('gallery') or [])} image(s)")
    print(f"  body: {len(data.get('body') or '')} chars, "
          f"{(data.get('body') or '').count('img.shields.io')} badge(s)")
    versions = requests.get(API + f"/project/{PROJECT}/version", headers=auth(tok), timeout=30)
    listed = versions.json() if versions.ok else []
    print(f"  published versions: {[v['version_number'] for v in listed] or 'none'}")
    return data


def apply_text(tok: str, data: dict) -> None:
    summary = (ROOT / "docs/modrinth-summary.txt").read_text().strip()
    body = (ROOT / "docs/modrinth-body.md").read_text()
    patch = {
        "description": summary,
        "body": body,
        "categories": ["game-mechanics", "minigame", "utility"],
        "license_id": "LGPL-3.0-only",
        "source_url": "https://github.com/InklingYoshi584/wathe-utils",
        "issues_url": "https://github.com/InklingYoshi584/wathe-utils/issues",
        "wiki_url": "https://github.com/InklingYoshi584/wathe-utils/wiki",
    }
    response = requests.patch(API + f"/project/{PROJECT}", headers=auth(tok), json=patch, timeout=30)
    print(f"text: {response.status_code}")
    if response.status_code >= 300:
        print("  " + response.text[:300])


def apply_images(tok: str) -> None:
    if ICON.is_file():
        response = requests.patch(
            API + f"/project/{PROJECT}/icon", params={"ext": "png"},
            headers={**auth(tok), "Content-Type": "image/png"},
            data=ICON.read_bytes(), timeout=60)
        print(f"icon: {response.status_code}")
    for name, featured, title, description, ordering in GALLERY:
        path = ROOT / "wiki/images" / name
        if not path.is_file():
            print(f"gallery {name}: missing locally")
            continue
        response = requests.post(
            API + f"/project/{PROJECT}/gallery",
            params={"ext": "png", "featured": str(featured).lower(), "title": title,
                    "description": description, "ordering": ordering},
            headers={**auth(tok), "Content-Type": "image/png"},
            data=path.read_bytes(), timeout=90)
        print(f"gallery {name}: {response.status_code}")


def apply_version(tok: str) -> None:
    jar = ROOT / "build/libs" / "wathe_utils-0.2.0+1.21.1.jar"
    if not jar.is_file():
        sys.exit(f"{jar} is missing; run ./gradlew build with mod_version set to 0.2.0")
    project = get(f"/project/{PROJECT}")
    wathe = get(f"/project/{WATHE_PROJECT}")
    wathe_versions = get(f'/project/{WATHE_PROJECT}/version',
                         params={"loaders": '["fabric"]', "game_versions": '["1.21.1"]'})
    dependency = next((v for v in wathe_versions
                       if v["version_number"] == WATHE_VERSION), None)
    if dependency is None:
        sys.exit(f"Wathe {WATHE_VERSION} not found on Modrinth")

    changelog = (ROOT / "CHANGELOG.md").read_text()
    section = changelog.split("## [0.2.0]")[1].split("## [0.1.0]")[0].strip()
    data = {
        "name": "0.2.0 for 1.21.1",
        "version_number": "0.2.0+1.21.1",
        "changelog": "## 0.2.0\n\n" + section,
        "dependencies": [{"project_id": wathe["id"], "version_id": dependency["id"],
                          "dependency_type": "required"}],
        "game_versions": ["1.21.1"],
        "loaders": ["fabric"],
        "version_type": "release",
        "status": "draft",  # a draft version is not listed until somebody publishes it
        "featured": False,
        "project_id": project["id"],
        "file_parts": ["file"],
        "primary_file": "file",
    }
    response = requests.post(
        API + "/version", headers=auth(tok),
        data={"data": json.dumps(data)},
        files={"file": (jar.name, jar.read_bytes(), "application/java-archive")},
        timeout=180)
    print(f"version: {response.status_code}")
    if response.status_code >= 300:
        print("  " + response.text[:300])
    else:
        print(f"  uploaded {response.json()['version_number']} as a draft")


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--apply", action="store_true", help="push the text, images and version")
    parser.add_argument("--no-version", action="store_true", help="skip the jar upload")
    args = parser.parse_args()

    tok = token()
    report(tok)
    if not args.apply:
        print("nothing changed; pass --apply to push")
        return
    apply_text(tok, report(tok))
    apply_images(tok)
    if not args.no_version:
        apply_version(tok)
    report(tok)


if __name__ == "__main__":
    main()
