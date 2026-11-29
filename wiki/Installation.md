# Installation

## Requirements

| Component | Version |
| --- | --- |
| Minecraft | 1.21.1 |
| Fabric Loader | 0.16.10 or newer |
| Fabric API | 0.116.7+1.21.1 or newer |
| Wathe | 1.4.1-1.21.1 |
| Java | 21 |

## Getting the jar

There is no published download yet: take the jar from a successful CI run
(<https://github.com/InklingYoshi584/wathe-utils/actions>, the `wathe-utils-<sha>` artifact of a
green build) or build it yourself:

```sh
JAVA_HOME=<jdk-21> ./gradlew build    # → build/libs/wathe_utils-0.1.0+1.21.1.jar
```

Build questions and bugs go to <https://github.com/InklingYoshi584/wathe-utils/issues>; include the
mod version, the Wathe version and `logs/latest.log`.

## Known incompatibilities

| Mod | Why |
| --- | --- |
| `kittywathe` | declared incompatible in the manifest; it re-registers Wathe features this mod also patches |
| `happy-yes-wathe` | declared incompatible in the manifest for the same reason |

Both are declared in the manifest's `breaks`, so the game refuses the combination instead of
failing later. This is separate from the read-only import of *kittyWathe map datapacks*, which is
supported.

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

Replace the jar and restart. The config file is read at startup and by `/wathe_utils reload`; while
the server runs, the phase machine uses the values held in memory, so a reload picks up edits
without a restart. A jar change always needs a restart.

## Uninstalling

Removing the jar leaves the datapack the editor generated (`<world>/datapacks/wathe_utils_generated`)
and the config files in place. Delete them if you want a clean removal; Wathe keeps working
without this mod.
