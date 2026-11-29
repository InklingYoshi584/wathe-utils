# Quick start

This walks from a fresh install to a playable round. Everything is done in game as an operator.

## 1. Give yourself the editor items

```mcfunction
/wathe_utils editor
```

You get an editor wand and a map editor block. Both are only usable in creative mode.

## 2. Check the stage anchor

Pasted maps are built around the lobby's own play area — the Harpy Express yard — so a stock
world needs nothing here. `/wathe_utils status` prints the anchor the next paste will use
(`pasteAnchor=`), and it is chosen in this order: an explicit `/wathe_utils paste-anchor <pos>`,
then one block above the lobby play area's floor at its centre.

Record a different anchor only if your lobby is not the stock one:

```mcfunction
/wathe_utils paste-anchor [pos]
```

## 3. Import or author a map

The ready area, the lobby spawn and the play area come from the lobby world, so there is nothing
to configure. Go straight to a map.

Two options:

- **Author one** with the editor: see [Map editor](Map-Editor.md). Shortest path:
  `/wathe_utils pos1`, `/wathe_utils pos2` around your build, look at the floor and run
  `/wathe_utils anchor arrival`, then `/wathe_utils map save my_map My Map`.
- **Import** an existing datapack map: any file at
  `data/<namespace>/wathe_utils/maps/<name>.nbt` in an enabled datapack becomes the map
  `<namespace>:<name>`.

## 4. Enable it

```mcfunction
/wathe_utils map list
/wathe_utils map enable <namespace:map>
```

With **no** enabled map the queue system stays idle and Wathe's own autostart applies. With
**one** enabled map the ballot is skipped and that map starts after the countdown. With two or
more the lobby votes.

## 5. Play

Players get a ready item in the hotbar. Enough ready players start the round:

```mcfunction
/wathe_utils status        # phases, areas, map pool
/wathe_utils forcestart    # or start it now
/wathe_utils skip          # shorten the running countdown
```

## What to check first

| Symptom | Page |
| --- | --- |
| "Waiting for players" never starts | [Troubleshooting](Troubleshooting.md) |
| Players stand in the air after the paste | [Map editor](Map-Editor.md) — arrivals |
| The train does not move / doors stay open | [Maps and voting](Maps.md) — map effect and doors |
| The lobby is dark or the paste lands in the wrong place | [Administration](Administration.md) — staging and the lobby snapshot |
