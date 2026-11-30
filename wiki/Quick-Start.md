# Quick start

From a fresh install to a playable round. Everything here is typed in game as an operator.

## 1. Put the mod on the server

Install the jar, start the server once, stop it again. You now have
`config/wathe_utils-server.json`.

## 2. Check where maps will appear

A normal Harpy Express lobby already knows where its yard is, so usually there is nothing to do
here. `/wathe_utils status` shows the spot maps will be pasted at:

```
pasteAnchor=-57 119 -536
```

If that looks wrong for your lobby, stand where maps should appear and run
`/wathe_utils paste-anchor`.

## 3. Get a map

Two ways:

- **Make one** with the editor. The short version: `/wathe_utils editor` gives you a wand and a
  block, you pick two corners and a spot for players to stand, then save. The steps are in
  [Making a map](Map-Editor.md).
- **Use an existing map**: put its `.nbt` file in a datapack inside your world, switch the datapack
  on with `/datapack enable`, then `/reload`. Details are in [Maps and voting](Maps.md).

## 4. Switch the map on

New maps start switched off.

```mcfunction
/wathe_utils map list
```

Every row ends with `[ON]` or `[OFF]`. Click the word to flip it, or type
`/wathe_utils map enable <id>`.

With no map switched on, the mod stays out of the way and Wathe starts rounds on its own. With one
map on, the vote is skipped and that map starts after the countdown. With two or more, players
vote.

## 5. Play

Everyone has a ready item in the last hotbar slot. When enough players are ready, the pause starts,
then the vote, then the map.

```mcfunction
/wathe_utils status      # what is happening right now
/wathe_utils forcestart  # skip the waiting and start a round
/wathe_utils skip        # cut the current countdown short
```

![The vote screen](images/ballot.png)

## If something looks wrong

| What you see | Where to look |
| --- | --- |
| Nobody can start a round | [Troubleshooting](Troubleshooting.md) |
| Players appear in the air | the map has no arrival point: [Making a map](Map-Editor.md) |
| The train does not move | the map is set to Static: [Maps and voting](Maps.md) |
| The lobby looks broken after a round | [Administration](Administration.md) |
