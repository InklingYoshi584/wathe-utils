# Wathe Utils

A server-side round runner, client HUD and in-game map editor for
[Wathe](https://modrinth.com/mod/wathe) — doctor4t's murder-mystery social game — on
Minecraft 1.21.1 / Fabric.

Wathe alone expects an admin to paste maps and start rounds by hand. This addon turns that
into a lobby: players queue up with one item, a short countdown runs, the lobby votes on a
map, the winner is pasted into the stage area and the round starts by itself.

- **Server authoritative.** Every rule lives on the server; a vanilla client can play with
  commands alone.
- **Client optional.** The client half adds a lobby HUD, a vote screen, the map result card
  and the in-game editor screens. Without it everything still works through commands.
- **No Wathe content is redistributed.** Maps are authored on your server or imported from
  your own world.

## Features

| Area | What it does |
| --- | --- |
| Lobby queue | Ready item in the hotbar, right-click to queue, per-player "every round" mode, forcestart for admins |
| Vote | Enabled map pool, ballot screen (or `/vote`), `MOST_VOTES` or `ROULETTE` tally, skippable |
| Round flow | `COOLDOWN → VOTING → PASTING → WARMUP → STARTING → RUNNING`, driven automatically |
| Map staging | Pastes the map into a stage area, swaps the ready area for the play area, stages the roster on the map's arrival points, then hands the round to Wathe |
| Result card | Winner card in the top-right corner with a teleport countdown, so the player never loses control |
| Scene | Per-map motion, steel-door lock, time preset; loose ends always sundown, discovery always noon |
| Lobby residents | A dead player can return to the lobby, keep the pre-game feel and spectate again with the item |
| Map editor | Selection wand, map editor block, icon/background upload, arrival anchors, door-key scan, save to a datapack |
| Diagnostics | `/wathe_utils status` (phases, areas, map pool, steel doors), `/wathe_utils diag` (per-player round state) |

## Requirements

- Minecraft 1.21.1, Fabric Loader 0.16.10+
- [Fabric API](https://modrinth.com/mod/fabric-api) 0.116.7+1.21.1
- [Wathe](https://modrinth.com/mod/wathe) 1.4.1-1.21.1 (its own dependencies — Ratatouille,
  Cardinal Components API, Datasync and MidnightLib — come with it)
- Java 21

## Install

1. Drop `wathe_utils-<version>.jar` into the server's `mods/` folder; install it on the client
   too if you want the HUD, vote screen and editor screens.
2. Start the server once so `config/wathe_utils-server.json` is written.
3. Run the quick start below, or read the [wiki](wiki/Home.md).

## Quick start

```mcfunction
# 1. Stand where the pasted maps should be built and record it as the stage origin.
/wathe_utils stage

# 2. Record the lobby's ready area (the box Wathe reads as "players ready") and the spawn.
/wathe_utils lobby-area <from> <to>
/wathe_utils lobby-spawn

# 3. Author or import a map, then enable it. With no enabled map the queue system stays idle.
/wathe_utils map list
/wathe_utils map enable <namespace:map>

# 4. Optional: check the state and start a round without waiting.
/wathe_utils status
/wathe_utils forcestart
```

Players now get a ready item in the hotbar; enough ready players start the countdown by
themselves.

## Commands

Player commands work for everyone; admin commands need permission level 2.

| Command | Who | Purpose |
| --- | --- | --- |
| `/vote <map>` | player | Vote for a map while the ballot is open |
| `/lobby` | player | Return to the lobby from a round (refused while playing) |
| `/wathe_utils ready` | player | Queue for the next round once |
| `/wathe_utils ready mode` | player | Toggle queueing for every round |
| `/wathe_utils diag` | player | Print your own round state (role, elimination, resident mark) |
| `/wathe_utils status` | admin | Phases, areas, map pool with on/off flags, steel doors |
| `/wathe_utils reload` | admin | Re-read the server config and map pool |
| `/wathe_utils forcestart [mode]` | admin | Start a round now, optionally with a given Wathe mode |
| `/wathe_utils stop` / `skip` | admin | Drop the current round / shorten the running countdown |
| `/wathe_utils paste <map>` | admin | Paste a map into the stage area without starting a round |
| `/wathe_utils stage` | admin | Record your position as the stage origin |
| `/wathe_utils lobby-area <from> <to>` | admin | Record the lobby ready area |
| `/wathe_utils lobby-spawn` | admin | Record the lobby spawn (players arrive facing west) |
| `/wathe_utils lobby-stock` | admin | Restore the stock Harpy Express lobby geometry |
| `/wathe_utils paste-anchor [pos]` / `unstage` | admin | Record the paste anchor / clear the staged map and restore the lobby's own areas |
| `/wathe_utils editor [open]` | admin | Get the editor wand and map editor block / open the nearby editor |
| `/wathe_utils pos1 [pos]` / `pos2 [pos]` | admin | Set the selection corners |
| `/wathe_utils scankeys` | admin | List Wathe door key names inside the selection |
| `/wathe_utils anchor arrival` | admin | Add an arrival anchor at the block you look at |
| `/wathe_utils map save <id> <name>` | admin | Save the selection as a map |
| `/wathe_utils map enable/disable/toggle/list` | admin | Manage the map pool |
| `/wathe_utils bind [pos]` / `unbind` | admin | Link or clear the editor wand |

## Configuration

The server reads `config/wathe_utils-server.json` (reloadable with `/wathe_utils reload`):
stage origin, lobby spawn, enabled maps, vote/warmup/result/round timings, minimum players,
tally mode, last-played exclusion, queue cap and the weighted mode pool.

The client reads `config/wathe_utils.json` through MidnightLib: a master switch and the HUD
anchor and scale. See the [configuration page](wiki/Configuration.md).

## Compatibility

- Written against Wathe 1.4.1-1.21.1; later Wathe minors are refused by the manifest because
  several behaviours are patched at the bytecode level.
- Known incompatible addons: `kittywathe`, `happy-yes-wathe`.
- Simple Voice Chat is optional; Wathe handles the voice groups.

## Documentation

- [Wiki](wiki/Home.md) — installation, map authoring, admin work, troubleshooting
- [`docs/design.md`](docs/design.md) — authoritative design of the lobby, vote, staging,
  spectator and editor systems
- [`docs/wathe-api-notes.md`](docs/wathe-api-notes.md) — verified Wathe API facts
- [`AGENTS.md`](AGENTS.md) — project layout and conventions for contributors

## License

LGPL-3.0; see [`LICENSE`](LICENSE) and [`NOTICE`](NOTICE). Wathe is All Rights Reserved; this
project calls its public API and applies targeted mixins where the API cannot express a
required behaviour, and redistributes none of its assets or maps.
