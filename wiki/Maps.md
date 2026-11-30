# Maps and voting

A map is a file the server can load. The ones switched on are the maps players vote for.

## What a map is made of

| Part | What it is |
| --- | --- |
| The area | the blocks you selected. The same box is the area players can walk in. |
| Where players stand | one or more arrival points |
| Time | day, sunset or night (some game modes override it) |
| Motion | a still train, or the train running with the scenery moving |
| Doors | steel doors locked for the round, or left usable |
| Rooms | a list of door key names, kept as a note |
| Items | four short lists of items, kept for later |
| Look | a picture for the vote card, plus its colours |

The last two are stored with the map but not used during a round yet.

## Adding a map

The mod comes with one map — the Harpy Express — and switches it on for you, so a fresh server has
something to play. Everything else you add yourself, and every map you add starts switched **off**.

- **Made in the editor**: pressing Save writes the file and the mod performs the data pack part for
  you. Run `/reload` (or have `reloadOnSave` on) and the map shows in `/wathe_utils map list` as
  `[OFF]`.
- **Brought from somewhere else**: put the `.nbt` file here, inside a data pack in your world:

  ```
  <world>/datapacks/<any name>/data/<group>/wathe_utils/maps/<map name>.nbt
  ```

  The `<group>` part becomes the first half of the map's id. A data pack added by hand has to be
  switched on before the server sees it:

  ```mcfunction
  /datapack list
  /datapack enable "<the pack>"
  /reload
  ```

Then switch it on:

```mcfunction
/wathe_utils map list                 # click ON/OFF on the row
/wathe_utils map enable <group:name>
```

## How the vote works

Only switched-on maps are offered.

- Each player's vote adds one to a map. `MOST_VOTES` gives the round to the map with the most
  votes, and a tie is settled by a coin flip.
- `ROULETTE` looks like a random pick, but maps with more votes are more likely.
- Maps played recently are left out, as many as `excludeLastPlayedMaps` says. If that would leave
  nothing, the whole list comes back.
- With a single map there is no vote at all: it starts after the pause.

## Starting a round by hand

`/wathe_utils skip` cuts the current wait short. `/wathe_utils forcestart [mode]` starts a round
immediately:

| Situation | What happens |
| --- | --- |
| nobody is ready | everyone online is put in the queue and told so |
| fewer players than usual | the round starts anyway, with a warning |
| a vote is open | the vote is closed and its winner is used |
| the mode needs more players than you have | nothing starts, and chat says how many it needs |
| no maps switched on, nobody online, or a round already running | nothing starts |

## How a map behaves in the round

| Setting | What players notice |
| --- | --- |
| Motion: dynamic | the train runs: scenery slides past, wheels turn, fog and snow appear |
| Motion: static | the train stands still |
| Doors: locked | steel doors are jammed for the whole round; a lockpick still opens one |
| Doors: open | players can use the steel doors |
| Time | loose ends is always at sunset, discovery always at noon, everything else uses the map's own time |
| Warmup | during warmup the map is plain — no fog, no snow, no moving train. It starts at the round's start. |

## What happens after the round

Players go back to the lobby, and the lobby's own area, spawn and spectator point are restored. The
map's blocks are **not** removed at that moment: they stay in the yard until the next map is pasted,
because pasting starts by clearing the whole area. So between rounds you still see the last map
sitting there, which is harmless — the next paste wipes it.
