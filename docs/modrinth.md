# Modrinth listing

What the project page contains, and what to do next. The text lives in two files so the page and
the repository cannot drift apart: [`modrinth-summary.txt`](modrinth-summary.txt) is the one-line
description and [`modrinth-body.md`](modrinth-body.md) is the long description, badges included.

## What is already on the page

The project exists as a **private draft** (slug `wathe-utils`, id `WWzhDqLl`). Filled in through
the API:

| Field | Value |
| --- | --- |
| One-line description | the text of `modrinth-summary.txt` |
| Long description | `modrinth-body.md`, with Modrinth, GitHub, Fabric and Wathe badges |
| Categories | `game-mechanics`, `minigame`, `utility` |
| Licence | LGPL-3.0 |
| Links | source, issues and wiki all point at the GitHub repository |
| Icon | `src/main/resources/assets/wathe_utils/icon.png` |
| Gallery | five screenshots from `wiki/images/`, the vote screen featured first |

The loader and game-version chips stay empty until a version is published: Modrinth derives them
from published versions, not from the project itself.

## The version

`0.2.0+1.21.1` is uploaded as a **draft version**: the jar is attached, Fabric and 1.21.1 are
declared, and Wathe `1.4.1-1.21.1` is a required dependency. A draft version is not listed, so
nothing is public yet.

Draft versions do not appear in the project's version list, and deleting one needs a token scope
beyond uploading, so the helper remembers the id of the version it uploaded in
`build/modrinth-version-id` and deletes that one before a re-upload. If the token is refused
(`401`), the dashboard is the only place to remove an old draft: earlier runs left two drafts with
the same number, one with the pre-icon jar.

Publishing is a button on the project's versions page: it sends the project to Modrinth's
moderators, who check it before it appears in search. Anything that needs changing after that means
a new version number, not an edit to the existing file.

## Re-running the upload

`tools/modrinth-publish.py` (see the script itself for the arguments) uploads a built jar,
re-applies the summary, body, categories, links, icon and gallery, and leaves the version as a
draft. It reads the token from `~/.modrinth-token` and never prints it.
