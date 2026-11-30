# Installation

## You need

| Thing | Version |
| --- | --- |
| Minecraft | 1.21.1 |
| Fabric Loader | 0.16.10 or newer |
| Fabric API | 0.116.7+1.21.1 or newer |
| Wathe | exactly 1.4.1-1.21.1 |
| Java | 21 |

Wathe brings its own libraries along (Ratatouille, Cardinal Components, Datasync and MidnightLib).
Do not install MidnightLib yourself: Wathe already contains it, and two copies stop the game from
loading.

The Wathe version is exact on purpose. An older Wathe — 1.4.0 or any 1.3.x — is refused, because
this mod only works with, and is only tested against, 1.4.1. The game stops with a screen saying
which mods are incompatible and names `wathe_utils`; update Wathe rather than editing the mod file.

## Getting the jar

There is no download page yet. You can either take the jar from a successful build on the project's
Actions page (the `wathe-utils-<sha>` file at the bottom of a green run), or build it yourself:

```sh
JAVA_HOME=<a Java 21 install> ./gradlew build
# the result is build/libs/wathe_utils-0.2.0+1.21.1.jar
```

If something goes wrong, open an issue at
<https://github.com/InklingYoshi584/wathe-utils/issues> with your mod version, your Wathe version
and the game log.

## Mods this does not work with

| Mod | Why |
| --- | --- |
| `kittywathe` | it changes the same Wathe features this mod changes |
| `happy-yes-wathe` | same |

The game refuses to start with either one installed next to this mod. That is separate from old
kittyWathe *map files*, which this mod can read.

## On a server

1. Put the jar in the server's `mods` folder.
2. Start the server once. The mod writes `config/wathe_utils-server.json`.
3. Continue with [Quick start](Quick-Start.md).

A server does not need the client half of the mod. Everything runs without it.

## On a client (optional)

Put the same jar in the client's `mods` folder if you want:

- the lobby HUD (players ready, phase, countdown, which map is coming),
- the vote screen and the winner card,
- the map editor screens, including the picture crop,
- a "Return to lobby" button in the inventory while you are spectating.

Without the mod, players can still do everything through chat: `/vote <map>`, `/lobby` and
`/wathe_utils ready`.

## Updating

Replace the jar and restart. The settings file is read when the server starts and when you run
`/wathe_utils reload`, so after editing it you only need a reload. A new jar always needs a
restart.

## Removing it

Delete the jar. Two things stay behind: the `wathe_utils_generated` folder inside your world (the
maps saved from the editor) and the files in `config`. Remove them too if you want a clean slate.
Wathe keeps working without this mod.
