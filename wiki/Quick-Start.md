# Quick start

This walks from a fresh install to a playable round. Everything is done in game as an operator.

## 1. Give yourself the editor items

```mcfunction
/wathe_utils editor
```

You get an editor wand and a map editor block. Both are only usable in creative mode.

## 2. Place the stage

Pasted maps are built at one overworld location: the **stage origin**. Stand where the
selection's minimum corner should land and record it.

```mcfunction
/wathe_utils stage
```

Check it later with `/wathe_utils status` (`pasteAnchor=`). The anchor is chosen in this order:
an explicit `/wathe_utils paste-anchor <pos>`, then the stage origin recorded here, then the
lobby play area's own corner. Recording the stage origin once is enough unless you want a
different spot for one map.

## 3. Set the lobby

Wathe decides who is ready by looking inside a box: the lobby **ready area**. Record it, plus
where returning players should appear:

```mcfunction
/wathe_utils lobby-area <from> <to>
/wathe_utils lobby-spawn
```

`lobby-area` takes two block positions. Stand in the middle of the box with the corners in
mind, or use `/wathe_utils lobby-area ~-8 ~ ~-4 ~8 ~3 ~4` for a box around you.

If your world is the stock Harpy Express lobby and you want its original geometry back:

```mcfunction
/wathe_utils lobby-stock
```

## 4. Author or import a map

Two options:

- **Author one** with the editor: see [Map editor](Map-Editor.md). Shortest path:
  `/wathe_utils pos1`, `/wathe_utils pos2` around your build, look at the floor and run
  `/wathe_utils anchor arrival`, then `/wathe_utils map save my_map My Map`.
- **Import** an existing datapack map: any file at
  `data/<namespace>/wathe_utils/maps/<name>.nbt` in an enabled datapack becomes the map
  `<namespace>:<name>`.

## 5. Enable it

```mcfunction
/wathe_utils map list
/wathe_utils map enable <namespace:map>
```

With **no** enabled map the queue system stays idle and Wathe's own autostart applies. With
**one** enabled map the ballot is skipped and that map starts after the countdown. With two or
more the lobby votes.

## 6. Play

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
| The lobby is dark or the paste lands in the wrong place | [Administration](Administration.md) — stage and lobby geometry |
