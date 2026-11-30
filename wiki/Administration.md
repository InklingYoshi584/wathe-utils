# Running the server

Everything an operator needs day to day: what the phases mean, how to move things by hand, and what
to look at when players complain.

## What happens between rounds

```
waiting → short pause → vote → winner card → map appears → roles → round → waiting
```

- **Waiting.** Players ready up. A round starts once enough are ready — or when you force one.
- **Short pause.** A few seconds so late joiners can still get in. With only one map switched on,
  the vote time is added here instead.
- **Vote.** Players pick a map. With one candidate there is no vote.
- **Winner card.** The map is announced and counted down for a few seconds.
- **Map appears.** Players are placed on the map's arrival points; the lobby area is swapped for
  the map's area.
- **Roles.** Wathe starts the round and hands out roles; the light and the door rule are applied
  at that moment.
- **Round.** Wathe's game runs, with this mod's HUD, doors and lobby handling on top.

`/wathe_utils skip` ends the pause, the vote or the warmup early. The winner-card wait and a round
in progress cannot be skipped. `/wathe_utils stop` throws the round away and empties the queue.

## Moving maps around by hand

- Maps are built above the middle of the lobby's play area. The lobby world supplies that spot and
  there is no command to move it: every server runs the same Harpy Express lobby, so every server's
  maps line up with the same track.
- `/wathe_utils paste <map>` puts a map in the world without starting a round. That is the quickest
  way to check how a map sits before players see it.
- `/wathe_utils unstage` puts the lobby's own area, spawn and spectator point back. The pasted
  map's blocks are not removed by it; they stay until the next map is pasted, which clears the area
  first.

Do not save the world while a map is in place and the lobby is empty. If that already happened, the
mod keeps a copy of the lobby's own numbers and puts them back the next time the server starts;
`/wathe_utils unstage` does it immediately.

## Checking what is going on

`/wathe_utils status` prints one screenful:

```
status=<game state> mode=<mode> roles=<n> inReadyArea=<n> map=<staged map>
phase=<phase> secondsLeft=<n> ready=<n> queued=<n> currentMap=<map>
readyArea=<box> playArea=<box> offset=<vec> spawn=<pos> reset=<box>
pasteAnchor=<pos> steelDoors=<total> jammed=<n> open=<n>
pool=<map>(on|off) ...
```

Read it top to bottom: what Wathe thinks is happening, what this mod is doing, where the lobby
areas are, where the next map will land, how the steel doors are set, and which maps are switched
on.

`/wathe_utils diag` is for one player: their phase, role, whether they are out, whether they are
spectating, and whether the server still counts them as playing. It is the first thing to ask for
when someone says a round is treating them wrongly.

## What the mod changes in Wathe

All of it happens at runtime; no Wathe files are copied or edited.

| Wathe normally does this | This mod does this instead |
| --- | --- |
| sends everyone without a role to spectator mode | players who went back to the lobby stay there |
| pulls everyone into the play area | players back in the lobby are left alone |
| kills players who fall below the map | same |
| resets every player to the map spawn when the round ends | players already in the lobby are skipped |
| opens locked steel doors like any door | a still map's locked doors stay shut, though a lockpick still works |

## Backups

The mod writes only to its own config files and to
`<world>/datapacks/wathe_utils_generated` (the maps you saved in game). A normal world backup
covers everything; keep an eye on the generated folder if your maps took a long time to build.

## Logs

Phase changes and map pasting are written at INFO level. The finer details — who counts as a lobby
resident, door counts, bystander protection — are at DEBUG. Turn debug on for
`online.inklingyoshi.wathe_utils` in your log settings when chasing a problem.
