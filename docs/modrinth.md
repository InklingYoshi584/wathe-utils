# Modrinth listing

Text to put on the project page. The summary is the one-line description Modrinth shows in search;
the body is the long description.

## Summary (one line, under 256 characters)

Makes Wathe run itself: players ready up in a lobby, vote on a map, and the round starts on its own.
Adds a HUD, a vote screen and an in-game map editor.

## Tags

- Categories: `game-mechanics`, `utility`
- Loader: Fabric
- Game version: 1.21.1
- Environment: client and server (works on a server alone; the client part adds the HUD, the vote
  screen and the editor screens)
- License: LGPL-3.0

## Body

```markdown
**Wathe Utils** takes over the boring part of a Wathe night: someone had to paste a map and type a
command for every round. Now the lobby does it by itself.

![The vote screen](https://raw.githubusercontent.com/wiki/InklingYoshi584/wathe-utils/images/ballot.png)

## What it does

- **Players ready up.** Everyone has a ready item in the hotbar. Enough ready players and a round
  starts by itself; no admin needed.
- **The lobby votes on a map.** A vote screen with map cards, icons and live counts, plus `/vote`
  for anyone without the mod.
- **The map appears.** The winner is shown in the corner for a few seconds, then the map is put in
  place and everyone is teleported onto it.
- **The round starts.** Wathe takes over from there, with the right light and door settings for the
  mode.
- **Afterwards the lobby comes back** and the cycle repeats.

![The winner card](https://raw.githubusercontent.com/wiki/InklingYoshi584/wathe-utils/images/winner-card.png)

## Also included

- **A small HUD** showing the phase, the countdown, players ready and who is still alive, placed
  where you want it.
- **A map editor that works in game.** Select an area with a wand, place arrival points, pick a
  picture for the vote card, choose the time and whether the train runs — then save. After a
  `/reload` (or straight away if you turned `reloadOnSave` on) the map shows up in the map list,
  switched off until you enable it.
- **Lobby rules that make sense.** A player who goes back to the lobby is left alone: no being
  pulled onto the train, no death for standing below the play area, no being counted among the
  survivors. Ordinary fall damage still applies.

![The editor](https://raw.githubusercontent.com/wiki/InklingYoshi584/wathe-utils/images/editor-map-tab.png)

## You need

- Minecraft 1.21.1 and Fabric
- **Wathe 1.4.1-1.21.1, exactly.** Other versions are refused on purpose: this mod adjusts how
  Wathe behaves internally and is only tested against that build.
- Fabric API
- Java 21

Put the jar on the server. The client half is optional and adds the HUD, the vote screen and the
editor screens; without it players can still do everything through chat commands.

## Documentation

Everything is in the wiki: installing, a quick start, what players see, the map editor, every
setting, and troubleshooting.

- [Wiki](https://github.com/InklingYoshi584/wathe-utils/wiki)
- [Source and issues](https://github.com/InklingYoshi584/wathe-utils)

## Credits

Wathe is made by doctor4t. This addon is unofficial, calls Wathe's public API, and does not
redistribute any of its art or maps. The mod itself is LGPL-3.0.
```
