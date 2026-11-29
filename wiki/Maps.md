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
| Selection | The play area is the selection box; its minimum corner is the paste origin |
| Arrivals | One or more anchors where players are placed, spread apart when several share a spot |
| Time preset | Day 6000, sunset 12800 or night 18000 |
| Map effect | `wathe:generic` keeps the train still, a Harpy Express effect runs it |
| Doors | Whether a still map keeps its steel doors locked |
| Rooms | Wathe door-key names, used for map metadata only |
| Items | Role-scoped item lists (`all`, `civ`, `vigi`, `killer`), at most five stacks each; saved, but not yet handed out in game |
| Look | Icon (256×256), background (512×384), border and fallback colours, blurhash preview |

## The ballot

The pool is the set of enabled maps. When the vote closes:

- each ballot adds its weight to the chosen map; the tally mode decides the winner,
  `MOST_VOTES` being the default,
- maps played recently are excluded while `excludeLastPlayedMaps` is above zero,
- with a single candidate the ballot is skipped entirely and the vote time joins the
  countdown.

Admins skip the wait with `/wathe_utils skip` or start immediately with
`/wathe_utils forcestart [mode]`, optionally forcing one of Wathe's modes for that round.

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
