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

`0.3.0+1.21.1` is attached to the project (id `gF3KQ0Bg`): the jar is uploaded, Fabric and 1.21.1
are declared, and Wathe `1.4.1-1.21.1` is a required dependency.

Its status is `listed`, not `draft`: a draft version is invisible even to the project's own
dashboard, where the publishing checklist then insists there is no version at all. A listed version
inside a draft project is still private — asking the API for the project or the version without a
token returns 404 — so listing it changes nothing for the public until somebody submits the project
for review.

Two `0.2.0` drafts from earlier runs remain; they are invisible there and the token cannot delete
them (no `VERSION_DELETE` scope), so the dashboard is the only place to remove them.

The helper remembers the id and number of the version it last uploaded in
`build/modrinth-version-id`, and only replaces it when a rebuild carries the **same** number and
the old version is still a draft. A new version number leaves the previous upload alone, and a
listed version is never deleted: that is the copy players may already have.

Publishing is a button on the project's versions page: it sends the project to Modrinth's
moderators, who check it before it appears in search. Anything that needs changing after that means
a new version number, not an edit to the existing file.

## Re-running the upload

`tools/modrinth-publish.py` (see the script itself for the arguments) uploads a built jar,
re-applies the summary, body, categories, links, icon and gallery, and lists the version inside
the still-private project. It reads the token from `~/.modrinth-token` and never prints it.
