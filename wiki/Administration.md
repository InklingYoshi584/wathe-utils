# Administration

Day-to-day operation of a Wathe Utils server.

## The round cycle

```
IDLE → COOLDOWN → VOTING → PASTING → WARMUP → STARTING → RUNNING → IDLE
```

- `IDLE` waits for `voteMinPlayers` ready players (or `/wathe_utils forcestart`).
- `COOLDOWN` gives late joiners a moment; with one enabled map it also absorbs the vote time.
- `VOTING` runs the ballot; a single candidate skips it.
- `PASTING` shows the winner card for `resultSeconds`, then pastes.
- `WARMUP` places the roster on the arrivals and swaps the ready area for the play area.
- `STARTING` calls Wathe, then applies the light and the steel-door rule once Wathe
  initializes.
- `RUNNING` is Wathe's round; the mod keeps the HUD, doors and lobby residents in order.

`/wathe_utils skip` ends the running cooldown, ballot or warmup early; the paste wait and a
running round are not skippable. `/wathe_utils stop` abandons the round and clears the queue.

## Staging and resets

- Maps are built around the lobby's own play area (the Harpy Express yard); the anchor is an
  explicit `/wathe_utils paste-anchor` if one is recorded, otherwise one block above that floor
  at its centre. There is no stage-origin command.
- `/wathe_utils paste <map>` builds a map without starting a round, which is how you check a
  map's geometry.
- `/wathe_utils unstage` clears the staged map and restores the lobby's own variables.
- The map's own play area, spawn, time and effect are written into Wathe's component when it
  is pasted; the lobby values are snapshotted first and restored at the end of the round.
- Never save the world while a map is staged and the lobby is empty: use
  `/wathe_utils unstage` first, or stop the round. If a save did capture the arena, the
  snapshot in `config/wathe_utils-lobby-snapshot.json` restores the lobby at the next start.

## Diagnostics

`/wathe_utils status` prints, in order:

```
status=<Wathe game status> mode=<mode> roles=<n> inReadyArea=<n> map=<staged map>
phase=<phase> secondsLeft=<n> ready=<n> queued=<n> currentMap=<map>
readyArea=<box> playArea=<box> offset=<vec> spawn=<pos> reset=<box>
pasteAnchor=<pos> steelDoors=<total> jammed=<n> open=<n>
pool=<map>(on|off) ...
```

`/wathe_utils diag` prints one player's state: phase, role, elimination, spectator mode, game
mode, whether they count as a living participant, the lobby-resident mark and Wathe's own
alive-and-survival answer. Useful when someone claims a round is treating them wrongly.

## What the mod patches in Wathe

Everything below is applied at runtime; no Wathe source or asset is copied.

| Wathe behaviour | What this mod changes |
| --- | --- |
| Initializer forcing non-roster players to spectator mode | Skipped for lobby bystanders |
| Round loop pulling players into the play area | Skipped for lobby residents |
| Falling below the play area killing a player | Skipped for lobby residents |
| Role-less players forced back to spectator every tick | Skipped for lobby residents |
| `finalizeGame` resetting every player to the map spawn | Skipped for players already returned to the lobby |
| Steel doors | A still map's locked doors refuse to open; a lockpick still works |

## Backups

The mod writes nothing outside the configs and the generated datapack. Back up
`<world>/datapacks/wathe_utils_generated` if you author maps in game; a timeshift or file
backup of the world covers everything else.

## Logging

Phase transitions and paste results log at `INFO`. Per-round details (resident marks, door
counts, bystander protection) log at `DEBUG`; enable debug for `online.inklingyoshi.wathe_utils`
in your log4j config when investigating.
