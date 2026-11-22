# Wathe Utils

A client and server utility addon for [Wathe](https://modrinth.com/mod/wathe), the
murder-mystery social game by doctor4t, on Minecraft 1.21.1 / Fabric.

The mod is currently a scaffold: it has a common entrypoint, a client entrypoint, and
client-side configuration, but no gameplay features yet.

## Requirements

- JDK 21
- Fabric Loader 0.16.10 or newer
- Fabric API 0.116.7+1.21.1 or newer
- Wathe 1.4.1-1.21.1 (Gradle also pulls Wathe's dependencies: Ratatouille, Cardinal
  Components API, Datasync, and MidnightLib)

MidnightLib is embedded in Wathe, so it is a dependency of this mod but is not bundled
again here. The build resolves `maven.modrinth:wathe` because the Ladysnake maven does
not host the 1.4.1 artifact.

## Build

```sh
JAVA_HOME=$HOME/.local/jdk21 ./gradlew build
```

The remapped jar lands in `build/libs/wathe_utils-0.1.0.jar`. Set `JAVA_HOME` to any
JDK 21 install; Loom refuses to run on older JDKs.

## Run in a development environment

```sh
JAVA_HOME=$HOME/.local/jdk21 ./gradlew runClient
JAVA_HOME=$HOME/.local/jdk21 ./gradlew runServer
```

Wathe and its dependencies are resolved from Maven into the development runtime, so no
manual mod installation is needed. The voice chat API is a compile-time dependency only;
Simple Voice Chat itself is not required to run.

## Configuration

Client settings live in `config/wathe_utils.json` and are managed by MidnightLib. The
master switch is `enabled`; HUD options cover the timer, the role reminder, and the HUD
position/scale. See `docs/architecture.md` for why configuration is client-only.

## Project layout

```
src/main/java/online/inklingyoshi/wathe_utils/
  WatheUtils.java                 common ModInitializer
  client/WatheUtilsClient.java    client entrypoint; loads the config
  config/WatheUtilsConfig.java    MidnightLib client config
src/main/resources/
  fabric.mod.json                 mod metadata and dependencies
  wathe_utils.mixins.json         mixin config (currently empty)
docs/                             architecture and Wathe API notes
```

## Design

The lobby, map, voting and spectator design lives in `docs/design.md`. Miraculously,
it is kept in sync with the code.

## License

LGPL-3.0; see `LICENSE` and `NOTICE`.
