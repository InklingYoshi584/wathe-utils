# Architecture

## Runtime split

Wathe Utils is a single jar with environment `*` and two entrypoints:

- `online.inklingyoshi.wathe_utils.WatheUtils` (`main`) initializes on both a client and a dedicated
  server. It is intentionally inert: it holds the mod id and logger only.
- `online.inklingyoshi.wathe_utils.client.WatheUtilsClient` (`client`) initializes only on a client.
  It loads the MidnightLib config and is the home for rendering, keybinds, and other
  client-only features.

Because the client entrypoint is listed separately in `fabric.mod.json`, a dedicated
server never loads `WatheUtilsClient` or any class reachable only from it. Common code
must therefore not reference client classes, `MinecraftClient`, or renderer types.

## Config ownership

`WatheUtilsConfig` is a client-only MidnightLib config. It is initialized from the client
entrypoint and written to `config/wathe_utils.json`. Its fields cover presentation only:

- `enabled` - master switch for HUD features
- `showTimer`, `showRole` - which HUD elements are drawn
- `hudX`, `hudY`, `hudScale` - HUD placement and scale

Server behavior must not read these fields, because a dedicated server never initializes
them and because a client can edit its local file. If a future feature needs
server-authoritative settings (for example command permissions or round defaults), add a
separate server-side config or command argument instead of extending this class.

## Data flow

Wathe exposes game state through Cardinal Components API components on worlds and
players. `GameWorldComponent` and `GameTimeComponent` implement `AutoSyncedComponent`, so
the client sees the same state the server has without any custom packet:

- A HUD can read the local player's role from `GameWorldComponent.KEY.get(world)`, then
  `getRole(player)`.
- A timer can read `GameTimeComponent.KEY.get(world).getTime()`; Wathe's own
  `TimeRenderer` does this.
- Per-player stats such as `PlayerVariablesComponent.KEY.get(player).getInnocentKills()`
  are available from the player component.

All of these are read-only uses of Wathe's components. Wathe owns their registration and
network synchronization.

## Planned seams

The scaffold reserves three places for future features. None of them is implemented yet.

### HUD overlay

Add a client-only renderer registered through Fabric API's client HUD callback. It should
read the config first (`enabled`, then the individual `show*` flags) and the Wathe
components second. The HUD must tolerate being outside a game: `getRole` may return
`null`, and `GameWorldComponent.isRunning()` may be false.

### Commands

Server-side commands belong in the common entrypoint and can be registered with Fabric
API's `CommandRegistrationCallback` (the pattern Wathe itself uses). A command handler can
read `GameWorldComponent.KEY.get(source.getWorld())` for the current game mode, status,
and roles. Commands must not assume that a client-side config file exists.

### Read-only Wathe integration

Features should prefer Wathe's public surface:

- `GameEvents.ON_GAME_START`, `ON_GAME_STOP`, `ON_FINISH_INITIALIZE`, and
  `ON_FINISH_FINALIZE` for lifecycle hooks.
- `GameWorldComponent` for roles, game mode, map effect, and status.
- `GameTimeComponent` for the round timer.
- `PlayerVariablesComponent` for tracked per-player values.

Registration APIs (`WatheRoles.registerRole`, `WatheGameModes.registerGameMode`,
`WatheMapEffects.registerMapEffect`) are available if this addon ever adds content, but
the current scope is utilities, not new roles or game modes.

## Constraints

- No mixins are present. Prefer Fabric API events and Wathe's public methods.
- A dedicated server must start with this mod and no client present.
- Wathe is ARR: integrate through public classes and methods only.
