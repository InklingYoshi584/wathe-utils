# Agent Guide

## Stack

- Minecraft 1.21.1, Fabric Loader 0.20.1, Fabric API 0.116.7+1.21.1
- Yarn mappings 1.21.1+build.3
- Java 21, Gradle 8.14.3 wrapper, Fabric Loom 1.13-SNAPSHOT
- Wathe 1.4.1-1.21.1 from Modrinth, plus Ratatouille 1.4.3, CCA 6.1.1, Datasync 0.9.0
- MidnightLib 1.5.7-fabric (embedded inside Wathe; do not bundle it again)

## Structure

- `online.inklingyoshi.wathe_utils.WatheUtils` - common `ModInitializer`; keep it free of client
  classes so a dedicated server loads cleanly.
- `online.inklingyoshi.wathe_utils.client.WatheUtilsClient` - `ClientModInitializer`; initializes
  MidnightLib and hosts client-only features.
- `online.inklingyoshi.wathe_utils.config.WatheUtilsConfig` - client-only MidnightLib config.
- `src/main/resources/fabric.mod.json` - environment `*`; the client entrypoint is never
  loaded on a dedicated server.
- `docs/design.md` - the authoritative design for the lobby, map, voting, spectator and
  editor systems; update it in the same commit as any behavior change.
- `docs/` - architecture and verified Wathe API notes.

## Commands

```sh
JAVA_HOME=$HOME/.local/jdk21 ./gradlew build
JAVA_HOME=$HOME/.local/jdk21 ./gradlew runClient
JAVA_HOME=$HOME/.local/jdk21 ./gradlew runServer
```

`runClient` needs a desktop display. From the user's Wayland session that is XWayland:
`DISPLAY=:0 JAVA_HOME=$HOME/.local/jdk21 ./gradlew runClient`. The agent shell's
`DISPLAY=:1` is an Xvfb virtual screen, so a client launched there is invisible on the
desktop; native Wayland fails on this NVIDIA setup with an EGL context error.

The first build downloads Minecraft, mappings, and mods, so it is slow. Loom requires
JDK 21; a newer or older `JAVA_HOME` fails during configuration.

`tools/patch-wathe-scenery.py` widens the window of scrolling scenery Wathe draws around the
moving train (160 blocks, 320 at sundown) by rewriting the two constants inside the dependency
jar Loom remaps for `runClient`. The default patch is 260/420; run it again after any Gradle
dependency refresh, which re-creates that jar. The Prism instances carry their own Wathe jar
and are not touched by it.

Dev-only mods (never bundled): Carpet for fake players (Gradle `modLocalRuntime`), and
Controlify 2.4.4 with YACL 3.8.2 for controller input. The controller pair lives in
`run/mods` (untracked) rather than the Gradle classpath, because YACL ships its parser
libraries as nested jars that only the mods-folder loader unpacks, and because YACL 3.8
needs Fabric Loader 0.20.1's classTweaker support. Fetch them with:

```sh
curl -L -o 'run/mods/controlify-2.4.4+1.21.1-fabric.jar' \
  'https://cdn.modrinth.com/data/DOUdJVEm/versions/IYALn7zh/controlify-2.4.4%2B1.21.1-fabric.jar'
curl -L -o 'run/mods/yet_another_config_lib_v3-3.8.2+1.21.1-fabric.jar' \
  'https://cdn.modrinth.com/data/1eAoo2KR/versions/o3cDn8Vp/yet_another_config_lib_v3-3.8.2%2B1.21.1-fabric.jar'
```

Newer Controlify builds also require Loom 1.14 metadata, which this project's Loom refuses
to load.

## Conventions

- Commit messages follow Conventional Commits: `<type>(<scope>): <subject>` in the imperative,
  with a body explaining why. Types in use: `feat`, `fix`, `docs`, `refactor`, `chore`,
  `test`. Scopes name the area, for example `lobby`, `round`, `doors`, `scenery`, `hud`,
  `editor`, `docs`, `rules`.
- Java 21; use yarn 1.21.1 names and Fabric API callbacks before reaching for mixins.
- Add a mixin only when the public API (Wathe, Fabric, or vanilla) cannot do the job.
- Server behavior must work when `WatheUtilsClient` is absent. Do not reference client
  classes from common code.
- Client config must never drive server decisions; server-authoritative settings belong
  in a separate server-side config if they are ever needed.
- Wathe is ARR. Call its public API from `dev.doctor4t.wathe.api` and `cca`; do not copy
  decompiled implementation code into this project.
- Register Wathe roles/game modes/map effects only through their public register methods;
  see `docs/wathe-api-notes.md`.

## Documentation

- The global `RULES.md` section 记档 applies: plans, investigations and decisions are written
  down while they happen.
- Project specifics: `docs/design.md` is the authority for behaviour and changes in the same
  commit as the code; an investigation note lives under `docs/` next to the system it touched
  and is deleted once its finding is in `design.md` or a code comment.

## Pitfalls

- `maven.modrinth:wathe` is the only source for 1.4.1; `dev.doctor4t:wathe` on the
  Ladysnake maven stops at the 1.4 line.
- Wathe's published metadata does not resolve every runtime dependency, so Ratatouille,
  CCA, Datasync, and the voice chat API are declared explicitly in `build.gradle`.
- MidnightLib is already embedded in Wathe. Adding it with `include` duplicates the mod
  and breaks loading.
- CCA components are registered by Wathe with fixed IDs. Read them through
  `KEY.get(...)`; never register a component with the same ID.
- `GameWorldComponent` and `GameTimeComponent` are `AutoSyncedComponent`s, so client code
  can read game state directly; do not add custom packets just to mirror them.
