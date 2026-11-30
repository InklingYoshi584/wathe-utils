[![Available on Modrinth](https://img.shields.io/badge/Modrinth-wathe--utils-1bd96a?logo=modrinth&logoColor=white)](https://modrinth.com/mod/wathe-utils)
[![Available on GitHub](https://img.shields.io/badge/GitHub-InklingYoshi584-181717?logo=github&logoColor=white)](https://github.com/InklingYoshi584/wathe-utils)
[![Loader: Fabric](https://img.shields.io/badge/loader-Fabric-dbd0b4?logo=fabric&logoColor=1f1f1f)](https://fabricmc.net)
[![Requires Wathe 1.4.1](https://img.shields.io/badge/requires-Wathe%201.4.1-9146ff)](https://modrinth.com/mod/wathe)

![The vote screen](https://raw.githubusercontent.com/wiki/InklingYoshi584/wathe-utils/images/ballot.png)

## What it does

- **Players ready up.** Everyone has a ready item in the hotbar. Enough ready players and a round
  starts by itself; no admin needed.
- **The lobby votes on a map.** A vote screen with map cards, icons and live counts, plus `/vote`
  for anyone without the mod.
- **The map appears.** The winner is shown in the corner for a few seconds, then the map is put in
  place and everyone is teleported onto it.
- **The round starts.** Wathe takes over from there, with the right light and door settings for the
  game mode.
- **Afterwards the lobby comes back** and the cycle repeats.

![The winner card](https://raw.githubusercontent.com/wiki/InklingYoshi584/wathe-utils/images/winner-card.png)

## Also included

- **A small HUD** showing the phase, the countdown, players ready and who is still alive, placed
  where you want it.
- **A map editor that works in game.** Select an area with a wand, place arrival points, pick a
  picture for the vote card, choose the time and whether the train runs — then save. After a
  `/reload` (or straight away if `reloadOnSave` is on) the map shows up in the map list, switched
  off until you enable it.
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

`kittywathe` and `happy-yes-wathe` cannot be installed next to this mod. Old kittyWathe map files
are fine — they can be imported.

## Documentation

Everything is in the wiki: installing, a quick start, what players see, the map editor, every
setting, and troubleshooting.

- [Wiki](https://github.com/InklingYoshi584/wathe-utils/wiki)
- [Source and issues](https://github.com/InklingYoshi584/wathe-utils)

## Credits

Wathe is made by doctor4t. This addon is unofficial, calls Wathe's public API, and does not
redistribute any of its art or maps. The mod itself is LGPL-3.0.
