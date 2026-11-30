# Configuration

There are two files, and they do different jobs. One runs the rounds on the server; the other
only changes what you see on your own screen. A player's client settings cannot change what the
server does.

| File | Where it lives | Who writes it |
| --- | --- | --- |
| `wathe_utils-server.json` | the server's `config` folder | the mod, and you when you edit it |
| `wathe_utils.json` | your client's `config` folder | the config screen in game |

## The server file

The mod creates `config/wathe_utils-server.json` the first time it starts. Edit it, then run
`/wathe_utils reload`; while the server is running it keeps using the values it read last, so a
change without a reload looks like nothing happened.

Two things surprise people. The file is rewritten every time it is read, so comments and any key
you invent disappear. And a value that makes no sense is quietly replaced by the default instead
of causing an error: `voteSeconds` of `0` becomes `30`, `resultSeconds` of `90` becomes `5`.

### What each setting does

**Turning it on and off**

- `enabled` — the big switch. Set it to `false` and the mod stops running the lobby: no vote, no
  map pasting, no countdown, and Wathe goes back to starting rounds by itself. The ready item is
  still in everyone's hotbar, it just does nothing.

**Getting from "enough players" to "round running"**

- `voteMinPlayers` — how many ready players are needed before the vote opens. It is never lower
  than 2, and it is also never lower than the smallest minimum among your game modes, because
  opening a vote for a mode that cannot be played would waste everyone's time.
- `idleCooldownSeconds` — the short pause after enough players are ready, before the vote starts.
  It gives late joiners a moment to ready up.
- `voteSeconds` — how long the vote stays open. If only one map is on, there is nothing to vote
  on, so this time is added to the pause above instead of being wasted.
- `resultSeconds` — how long the winner card stays on screen before the map appears and everyone
  is teleported. Between 1 and 30 seconds.
- `warmupSeconds` — how long players stand on the new map before the round actually begins.
  `0` starts it immediately.
- `roundMinutes` — how long a round lasts. Leave it at `-1` to use the time the game mode asks
  for; any positive number overrides it for every mode.

**The vote itself**

- `voteTallyMode` — `MOST_VOTES` gives the win to the map with the most votes; a tie between maps
  is settled by a coin flip. `ROULETTE` picks a map at random, but a map with more votes has a
  better chance. Anything else is treated as `MOST_VOTES`.
- `excludeLastPlayedMaps` — how many of the most recent maps stay off the next vote. `0` means
  never exclude anything. If excluding would leave nothing to vote for, the full list comes back.
- `queueMaxPlayers` — only used for a chat warning when more people are ready than this. It never
  stops anyone from playing. The "players ready" line on screen counts against the number of
  people online, not this.

**Maps and game modes**

- `enabledMaps` — the maps that can be voted for. Only these can be picked, so the list is the
  whole pool. Leave it empty and the lobby simply does not run. The easiest way to change it is
  `/wathe_utils map list` and clicking the ON/OFF button on a row.
- `mapNamespace` — the name group new maps are saved under, and the one used when you type a
  short map name without a prefix. `sunset` saved here becomes `wathe_utils:sunset`.
- `reloadOnSave` — when on, saving a map in the editor reloads the map list right away. When off
  (the default), the game tells you to run `/reload` instead.
- `modePool` — the game modes a round can use, with how often each is picked and how many
  players it needs.

### The mode list

Each round picks one mode from `modePool`. Modes whose player minimum is higher than the number
of ready players are skipped; the rest are picked by weight.

```json
[
  { "mode": "wathe:murder", "weight": 10, "minPlayers": 6 },
  { "mode": "wathe:loose_ends", "weight": 1, "minPlayers": 2 }
]
```

That means: murder needs 6 players and is picked ten times as often as loose ends, which needs 2.
An entry with a mode that does not exist, a weight of zero or less, or a minimum below 1 is
dropped when the file is read, with a line in the log. If nothing in the list can be used, the game
falls back to murder rather than refusing to start rounds.

A small lobby is stopped before it gets that far: the vote only opens once enough players are ready
for the easiest mode in the list, so with the example above nothing starts below 2 players. Forcing
a round with too few players is refused, and chat tells you how many the mode needs.

## The whole file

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

## Your own screen

`config/wathe_utils.json` is the client file. It is easier to change from the game: open the mods
list, find Wathe Utils and click its config button.

![The lobby HUD above the ready item](images/lobby-hud.png)

| Setting | Default | What it changes |
| --- | --- | --- |
| `enabled` | on | show or hide the lobby HUD completely |
| `hudX` | `0` | move the HUD left or right (pixels from the middle of the screen) |
| `hudY` | `6` | move the HUD up or down (pixels from the top) |
| `hudScale` | `1.0` | make the text bigger or smaller |

The HUD shows the phase and a line under it — the ready count while waiting, the countdown during
a vote, "the round is starting" during warmup — plus the number of players still alive during a
round. That alive line is hidden from anyone still playing, so it cannot give away who is left
when you are one of them. The winner card in the corner appears during the vote result.

This file only affects your own screen. Someone else on the same server can use different values.

## The lobby itself

The lobby's play area, ready area and spawn point are not settings. They come with the world — a
normal Harpy Express lobby already has them — and the mod reads them from there. You do not
configure them and there is no command to change them.

When a round pastes a map into the yard, the mod first writes down the lobby's own values in
`config/wathe_utils-lobby-snapshot.json`, and puts them back when the round ends. That is why a
crash in the middle of a round does not leave the arena as your lobby. If the lobby does look
wrong, `/wathe_utils unstage` puts it back immediately, and restarting the server does the same.

## When to reload

| You changed | Do this |
| --- | --- |
| the server file | `/wathe_utils reload` |
| map files on disk | `/reload`, or `/wathe_utils reload` |
| a map saved in the editor | nothing, if `reloadOnSave` is on |
| your own HUD settings | nothing, they apply when you save the config screen |

`/wathe_utils reload` re-reads the settings and the map list. It does nothing to the lobby or the
stage. `/reload` alone does not re-read the settings file.
