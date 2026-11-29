# Maps and voting

## Where maps live

A map is one NBT file at:

```
data/<namespace>/wathe_utils/maps/<name>.nbt
```

inside any enabled datapack, or in the pack the editor generates
(`<world>/datapacks/wathe_utils_generated`). Its id is `<namespace>:<name>`. The mod ships no
maps: author one with the editor or import one from your world.

`/wathe_utils map list` prints every loaded map with a clickable on/off token;
`/wathe_utils map enable <id>` and `disable` change the state, `toggle` flips it.

## What a map carries

| Field | Meaning |
| --- | --- |
| Selection | The play area is the selection box; its minimum corner is the origin the file stores coordinates against |
| Arrivals | One or more anchors where players are placed, spread apart when several share a spot |
| Time preset | Day 6000, sunset 12800 or night 18000 |
| Map effect | `wathe:generic` keeps the train still, a Harpy Express effect runs it |
| Doors | Whether a still map keeps its steel doors locked |
| Rooms | Wathe door-key names, used for map metadata only |
| Items | Role-scoped item lists (`all`, `civ`, `vigi`, `killer`), at most five stacks each; saved, but not yet handed out in game |
| Look | Icon (256×256), background (512×384), border and fallback colours, blurhash preview |

## Adding a map

A map is a file, and **every new map starts disabled**: saving it does not put it in the ballot.

- Authored in the editor: the save writes it into `datapacks/wathe_utils_generated`, which the mod
  enables itself; after `/reload` (or immediately with `reloadOnSave: true`) it shows in
  `/wathe_utils map list` as `[OFF]`.
- Imported: put the file at `data/<namespace>/wathe_utils/maps/<name>.nbt` inside a datapack under
  `<world>/datapacks/`, then

  ```mcfunction
  /datapack list            # the new pack appears, usually as disabled
  /datapack enable "<pack>"
  /reload
  ```

  The id becomes `<namespace>:<name>`. A datapack you add by hand needs the explicit enable; the
  generated pack does not.

Then `/wathe_utils map enable <namespace:name>`, or click the `[OFF]` token in
`/wathe_utils map list`.

## The ballot

The pool is the set of enabled maps. When the vote closes:

- each ballot adds one vote to the chosen map; the tally mode decides the winner, `MOST_VOTES`
  being the default,
- maps played recently are excluded while `excludeLastPlayedMaps` is above zero,
- with a single candidate the ballot is skipped entirely and the vote time joins the
  countdown.

Admins skip the wait with `/wathe_utils skip` or start immediately with
`/wathe_utils forcestart [mode]`, optionally forcing one of Wathe's modes for that round.
A forced start is more than a shortcut:

| Situation | What happens |
| --- | --- |
| `IDLE`, nobody ready | every online player is queued and a broadcast says so |
| `IDLE`, some ready but below the minimum | the round starts with a warning |
| `VOTING` | the open ballot is closed and that winner is used |
| the sampled or forced mode needs more players than are ready | the start is refused with `Mode … needs N players; only M ready` |
| no enabled map, no players, or any other phase | refused |

## Scene behaviour

| Setting | Effect on the arena |
| --- | --- |
| Motion | A Harpy Express effect runs the train: the client slides the scenery, the wheels turn and the round's fog and snow apply |
| Doors | A moving train keeps its steel doors shut; a still map follows its locked flag. Wood and glass doors are never jammed, and a lockpick still opens a steel door |
| Time | Loose ends is always sundown, discovery always noon, every other mode the map preset |
| Warmup | The map effect is **not** applied during warmup; the arena is staged plain and dressed at `STARTING` |

## Reset

When a round ends the map is unstaged: the lobby's own play area, spawn and spectator point
return, everybody who played is teleported back to the lobby spawn facing west, and the next
countdown starts.
