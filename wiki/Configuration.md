# Configuration

Two files, one per side. The server file is authoritative for round behaviour; a client config
never drives a server decision, and the server never reads the client file.

| File | Side | Owner | Written by |
| --- | --- | --- | --- |
| `config/wathe_utils-server.json` | server | this mod | the mod, on load and on every command that changes a pool |
| `config/wathe_utils.json` | client | MidnightLib | the in-game config screen |

[Server config](#server-config) · [Keys](#keys) · [What each key changes](#what-each-key-changes) · [modePool](#modepool) · [Client config](#client-config) · [Lobby geometry](#lobby-geometry) · [Reloads](#which-reload-does-what) · [Gotchas](#gotchas)

Both paths are relative to the instance or server folder, next to `mods/` and `world/`.

## Server config

Plain JSON, no comments. It is created on first use, then **rewritten on every load**: the mod
normalises it, so comments disappear, unknown keys are dropped and an invalid value is replaced
by its fallback without a warning. Edit values only, not structure.

Read at startup and again by `/wathe_utils reload`; map pool commands (`map enable`, `disable`,
`toggle`) write it immediately.

### Keys

| Key | Default | Meaning | Accepted range |
| --- | --- | --- | --- |
| `enabled` | `true` | Master switch for the queue system; off leaves Wathe untouched | boolean |
| `enabledMaps` | `[]` | Map ids in the ballot; empty keeps the queue system idle | list of `namespace:path` |
| `mapNamespace` | `wathe_utils` | Namespace used when the editor saves a map without one | an id namespace |
| `reloadOnSave` | `false` | Whether saving a map reloads data packs itself | boolean |
| `voteSeconds` | `30` | Ballot length | `> 0`; `<= 0` becomes 30 |
| `warmupSeconds` | `20` | Placement window before Wathe starts | `>= 0`; negative becomes 20 |
| `resultSeconds` | `5` | How long the winner card stays before the paste | `1`–`30`; outside becomes 5 |
| `roundMinutes` | `-1` | Round length; `-1` uses the mode's own default | `-1` or more; below `-1` becomes `-1` |
| `idleCooldownSeconds` | `10` | Pause between the round ending and the countdown | `>= 1`; below becomes 1 |
| `voteMinPlayers` | `5` | Ready players needed to open a ballot | `>= 2`; below becomes 5 |
| `voteTallyMode` | `MOST_VOTES` | How ballots are counted | `MOST_VOTES` or `ROULETTE`, case-insensitive |
| `excludeLastPlayedMaps` | `1` | How many recent maps the ballot excludes | `0` = never exclude, `>= 0` |
| `queueMaxPlayers` | `12` | Advisory cap; the lobby is warned when more are ready | `>= 1`; below becomes 12 |
| `modePool` | murder + loose ends | Weighted modes sampled per round | list of entries, see below |

Notes that are not obvious from the names:

- **The stage and the lobby are not in this file.** The paste anchor, the ready area, the play
  area and the lobby spawn come from the lobby world's `wathe:mapvariables` — the Harpy Express
  lobby everyone uses. The mod keeps a copy in `config/wathe_utils-lobby-snapshot.json` so a
  staged map cannot overwrite them permanently; see [Lobby geometry](#lobby-geometry).
- **`voteMinPlayers` is raised to the smallest `minPlayers` in `modePool`.** Opening a ballot
  whose mode Wathe refuses to start for that player count would cancel at close, so the
  effective threshold is `max(voteMinPlayers, min entry minPlayers)`.
- **`excludeLastPlayedMaps` keeps a short history, not a permanent ban.** After a round the map
  is appended; the window of excluded maps grows to this size and the oldest is forgotten. If
  exclusion would empty the ballot (a pool no larger than the window), the full pool is used
  instead of showing an empty vote.
- **`queueMaxPlayers` never blocks a start.** It only produces the chat warning
  `Ready players (N) exceed the queue maximum (M).`
- **`roundMinutes` overrides the mode.** With `-1` the round length comes from the mode's own
  `defaultStartTime`; any other value replaces it for every mode.

### What each key changes

Round machine keys, in phase order:

- **`enabled`** — the master switch for the round machine. Off makes its tick paths return early:
  the phase machine stays where it is, so there is no ballot, no paste and no countdown, and
  Wathe's own autostart applies. The ready item is still registered and re-enforced in the hotbar
  every tick, so it stays in players' hands and does nothing.
- **`voteMinPlayers`** — the ready count the ballot needs. Never below 2, and raised to the
  smallest `minPlayers` in `modePool`, because a ballot whose mode Wathe would refuse to start
  cancels at close.
- **`idleCooldownSeconds`** — how long `COOLDOWN` waits between a finished round and the ballot
  (minimum 1). It is the pause that lets the lobby refill.
- **`voteSeconds`** — the ballot's length. With fewer than two enabled maps there is no ballot,
  so this time is added to the cooldown instead of being lost.
- **`resultSeconds`** — how long the winner card is shown (`PASTING`) before the paste and the
  teleport. 1–30; outside that it reads as 5.
- **`warmupSeconds`** — the placement window after the paste. 0 is allowed and starts Wathe
  immediately.
- **`roundMinutes`** — a positive value replaces the mode's own `defaultStartTime`; `-1` (or any
  value below 1) uses the mode's.
- **`queueMaxPlayers`** — only produces the chat line
  `Ready players (N) exceed the queue maximum (M).` when the ready count passes it; it never blocks
  a start. The HUD's `Players Ready: n / m` denominator is the number of players online, not this
  value.
- **`voteTallyMode`** — `MOST_VOTES` takes the plurality from the ballots, breaking a tie uniformly
  at random; `ROULETTE` draws a candidate with probability proportional to its ballots, and draws
  uniformly when nobody voted. Anything else reads as `MOST_VOTES`.
- **`excludeLastPlayedMaps`** — the ballot leaves out the last N played maps; `0` keeps the whole
  pool. The history is a sliding window, and if exclusion would leave no candidate the full pool
  is used instead of showing an empty vote.

Map and mode keys:

- **`enabledMaps`** — the ballot's candidates and the only maps a round can pick. Empty keeps the
  queue machine idle. Duplicates are ignored; ids that do not resolve to a loaded file are
  skipped, and `/wathe_utils status` prints the pool with `(on)`/`(off)` so you can see what the
  server really holds.
- **`modePool`** — sampled once per round among the entries whose `minPlayers` the ready count
  satisfies, weighted by `weight`. When nothing is eligible the entry with the largest
  `minPlayers` is used; when the pool is empty or names no loaded mode the server logs a warning
  and falls back to `wathe:murder`, so a broken pool degrades instead of stopping rounds.
- **`mapNamespace`** — the namespace the editor writes into and the one a bare id in a command
  resolves against. An invalid namespace makes saving fail with
  `The configured map namespace is invalid`.
- **`reloadOnSave`** — after a successful editor save, reload data packs so the map is in the pool
  immediately. Off is one fewer resource reload per save, at the cost of remembering `/reload`.

### Full example

```json
{
  "enabled": true,
  "enabledMaps": ["wathe_utils:sunset", "wathe_utils:harbour"],
  "mapNamespace": "wathe_utils",
  "reloadOnSave": true,
  "voteSeconds": 30,
  "warmupSeconds": 20,
  "resultSeconds": 5,
  "roundMinutes": -1,
  "idleCooldownSeconds": 10,
  "voteMinPlayers": 5,
  "voteTallyMode": "MOST_VOTES",
  "excludeLastPlayedMaps": 1,
  "queueMaxPlayers": 12,
  "modePool": [
    { "mode": "wathe:murder", "weight": 10, "minPlayers": 6 },
    { "mode": "wathe:loose_ends", "weight": 1, "minPlayers": 2 }
  ]
}
```

### `modePool`

Each round samples one entry whose `minPlayers` the ready count satisfies, weighted by
`weight`. The sampled mode replaces the per-map default mode for that round.

| Field | Meaning |
| --- | --- |
| `mode` | a loaded Wathe mode id, for example `wathe:murder`, `wathe:loose_ends`, `wathe:discovery` |
| `weight` | relative chance; must be positive |
| `minPlayers` | lowest ready count this entry can be sampled at |

Entries are validated on load and **dropped with a log line** when the mode does not exist,
`weight` is not positive, or `minPlayers` is below 1. A pool that ends up empty, or that names no
loaded mode, is logged and falls back to `wathe:murder`, so a broken pool degrades instead of
stopping rounds; check the log when rounds suddenly favour murder.

When the ready count is below every entry's `minPlayers`, the sampler returns the entry with the
**highest** `minPlayers` so the shortage message can name a requirement that matters — with the
stock pool that is `wathe:murder` (six players), even in a two-player lobby.

The stock pool favours murder and keeps loose ends for small lobbies:

```json
[
  { "mode": "wathe:murder", "weight": 10, "minPlayers": 6 },
  { "mode": "wathe:loose_ends", "weight": 1, "minPlayers": 2 }
]
```

`/wathe_utils forcestart <mode>` bypasses the pool for one round; it accepts the same ids.

### Map pool keys

`enabledMaps` is the ballot. Order does not matter for tallying and duplicates are ignored.

- Unknown ids and ids whose file disappeared are skipped silently; `/wathe_utils status` prints
  the pool with `(on)` / `(off)` so you can see what the server actually holds.
- A bare id (`sunset`) in a command is resolved in `mapNamespace`; `enabledMaps` should carry
  the full `namespace:path`.
- The easiest way to edit it is `/wathe_utils map list` and clicking the `[ON]` / `[OFF]` token,
  which calls the same command you could type.

## Client config

Managed by MidnightLib; open it from the mods list (`Mods` → Wathe Utils → config), or edit
`config/wathe_utils.json` while the game is closed.

| Key | Default | Meaning | Slider range |
| --- | --- | --- | --- |
| `enabled` | `true` | Draw the lobby HUD at all | boolean |
| `hudX` | `0` | Horizontal offset from the screen centre, in GUI pixels | −960 … 960 |
| `hudY` | `6` | Vertical offset from the top edge, in GUI pixels | 0 … 540 |
| `hudScale` | `1.0` | Scale of the lobby lines around their anchor | 0.5 … 3.0 |

Every key is consumed by the HUD; there are no decorative switches. The HUD draws the phase line
and a detail line under the top-centre of the screen (the ready count while idle, the countdown
during a vote, "starting the round" during warmup), the alive count during a round for everyone
who is not a living participant — so it never leaks a player's own role — and the winner card in
the top-right corner during the vote result.

The client file is independent of the server file: it is not synced, and two players can run
different HUD settings on the same server.

## Lobby geometry

The ready area, play area, spawn and spectator point are Wathe's world component — world state
saved with the world, not settings. A stock Harpy Express lobby already carries the right values,
so there is nothing to configure and no command to set them: the mod reads them from the world.

A round pastes a map over the yard, which writes the map's variables into that component. To keep
an autosave or a crash from turning the arena into the lobby's permanent geometry, the mod keeps
a copy in `config/wathe_utils-lobby-snapshot.json` and re-applies it after a start and at the next
boot. `/wathe_utils unstage` forces that restore immediately.

`/wathe_utils status` prints what is currently recorded:

```
status=RUNNING mode=wathe:murder roles=12 inReadyArea=0 map=wathe_utils:sunset
phase=RUNNING secondsLeft=412 ready=0 queued=0 currentMap=wathe_utils:sunset
readyArea=... playArea=... offset=... spawn=... reset=...
pasteAnchor=... steelDoors=8 jammed=8 open=0
pool=wathe_utils:sunset(on) wathe_utils:harbour(off)
```

Each line is the state of a different owner: Wathe's game component, the round machine, the
world component's areas, the stage, and the map pool. The spectator point is Wathe's own and is
not part of the output.

## Which reload does what

| You changed | Run | Effect |
| --- | --- | --- |
| server config JSON | `/wathe_utils reload` | re-reads and normalises the file, rescans the map pool |
| map files on disk (copied in, edited, deleted) | `/reload` or `/wathe_utils reload` | data packs rescan; new maps appear, deleted maps leave the pool |
| map saved from the editor | nothing, if `reloadOnSave: true` | the save reloads data packs itself |
| client HUD settings | nothing | MidnightLib applies them on save from its screen |

`/wathe_utils reload` does not touch the lobby geometry; only the config values and the map pool
are reloaded. `/reload` alone does not re-read the server config.

### When config values are read

The file is read once at startup and again by `/wathe_utils reload`; between those, every decision
reads a single in-memory config object, and each use clamps once more (`voteSeconds` at least 1,
`warmupSeconds` at least 0, and so on). So editing the JSON changes nothing until a reload, and a
reload applies the new values to the phase machine on the next tick. A value changed while a phase
is already counting down affects the next phase of that type, not the countdown that is running.

## Gotchas

- Do not add comments to the server JSON: the file is rewritten without them on the next load.
- A key the file no longer documents (a removed setting) is dropped on the next load without a
  warning; only edit keys you see in the table above.
- The server config never reaches the client. A client-side setting cannot change the ballot,
  the timers or the map pool.
- Both files are plain JSON in `config/`; a copy of each is enough to reproduce a setup, apart
  from the maps themselves, which live in the world's datapacks.
