# Configuration

Two files, one per side. The server file is authoritative; a client config never drives a
server decision.

## Server: `config/wathe_utils-server.json`

Written on first use, re-read by `/wathe_utils reload`.

| Key | Default | Meaning |
| --- | --- | --- |
| `enabled` | `true` | Master switch for the queue system; off leaves Wathe untouched |
| `stageOrigin` | `[0, 64, 0]` | Where pasted maps are built |
| `lobbySpawn` | `[0, 64, 0]` | Where players return to, facing west |
| `enabledMaps` | `[]` | Map ids in the pool; empty means the queue system stays idle |
| `mapNamespace` | `wathe_utils` | Namespace used when the editor saves a map without one |
| `reloadOnSave` | `false` | Whether saving from the editor reloads resources itself |
| `maxMapFiles` | `200` | Safety cap when scanning datapacks |
| `voteSeconds` | `30` | Ballot length |
| `warmupSeconds` | `20` | Placement window before Wathe starts |
| `resultSeconds` | `5` | How long the winner card stays before the paste (1–30) |
| `roundMinutes` | `-1` | Round length in minutes; `-1` uses the mode's own default |
| `idleCooldownSeconds` | `10` | Pause before the countdown starts |
| `voteMinPlayers` | `5` | Ready players needed to open a ballot (never below 2) |
| `voteTallyMode` | `MOST_VOTES` | How ballots are counted |
| `excludeLastPlayedMaps` | `1` | How many recent maps the ballot excludes |
| `queueMaxPlayers` | `12` | Advisory cap, warns when exceeded |
| `modePool` | murder + loose ends | Weighted modes, each with a `weight` and a `minPlayers` |

`modePool` entries look like:

```json
{ "mode": "wathe:loose_ends", "weight": 1, "minPlayers": 2 }
```

Any Wathe mode id works; `/wathe_utils forcestart <mode>` accepts the same ids.

## Client: `config/wathe_utils.json`

Managed by MidnightLib (open it from the mods list).

| Key | Default | Meaning |
| --- | --- | --- |
| `enabled` | `true` | Draw the lobby HUD at all |
| `hudX` | `0` | Horizontal offset from the screen centre |
| `hudY` | `6` | Vertical offset from the top edge |
| `hudScale` | `1.0` | Scale of the lobby lines (0.5–3.0) |

Every key here is used by the HUD; there are no decorative switches.

## Lobby geometry

The lobby's ready area, play area, spawn and spectator point live in Wathe's world component,
not in this config. Set them in game:

```mcfunction
/wathe_utils lobby-area <from> <to>   # ready area
/wathe_utils lobby-spawn              # spawn for returns
/wathe_utils lobby-stock              # restore the stock geometry
```

`/wathe_utils status` prints the ready area, the play area, the play-area offset, the spawn and
the reset template box — the spectator point is Wathe's own and is not part of the output.
