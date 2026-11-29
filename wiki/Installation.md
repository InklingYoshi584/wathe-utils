# Installation

## Requirements

| Component | Version |
| --- | --- |
| Minecraft | 1.21.1 |
| Fabric Loader | 0.16.10 or newer |
| Fabric API | 0.116.7+1.21.1 or newer |
| Wathe | 1.4.1-1.21.1 |
| Java | 21 |

Wathe pulls its own dependencies (Ratatouille, Cardinal Components API, Datasync and
MidnightLib). Do not add MidnightLib separately: it is embedded in Wathe, and a second copy
breaks loading.

The manifest requires exactly this Wathe version, no range. Older Wathe — 1.4.0 and every 1.3.x —
is refused at load: this mod is only built and tested against 1.4.1, and several behaviours are
patched at the bytecode level, so the internals it hooks are not guaranteed to match an older jar.
`wathe` is a hard dependency, so Fabric aborts the launch with a "Incompatible mods found" screen
that names `wathe_utils`; update Wathe instead of widening the manifest.

## Server

1. Put `wathe_utils-<version>.jar` into the server's `mods/` folder.
2. Start the server once. The mod writes `config/wathe_utils-server.json` on first use.
3. Continue with [Quick start](Quick-Start.md).

A dedicated server loads the common entrypoint only; the client classes are never touched, so
the server starts fine without the client half installed anywhere.

## Client (optional)

Install the same jar in the client's `mods/` folder to get:

- the lobby HUD (ready count, phase, countdown, current map, alive line),
- the vote screen and the map result card,
- the editor screens (map editor, image crop),
- the "Return to lobby" button in the inventory screen while spectating.

A vanilla client can do everything through commands: `/vote <map>`, `/lobby`,
`/wathe_utils ready`.

## Updating

Replace the jar and restart. The server config is read at each decision, so
`/wathe_utils reload` applies config and map changes without a restart; a jar change always
needs a restart.

## Uninstalling

Removing the jar leaves the datapack the editor generated (`<world>/datapacks/wathe_utils_generated`)
and the config files in place. Delete them if you want a clean removal; Wathe keeps working
without this mod.
