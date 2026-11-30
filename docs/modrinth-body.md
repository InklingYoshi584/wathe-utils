[![Available on Modrinth](https://img.shields.io/badge/Modrinth-wathe--utils-1bd96a?logo=modrinth&logoColor=white)](https://modrinth.com/mod/wathe-utils)
[![Available on GitHub](https://img.shields.io/badge/GitHub-InklingYoshi584-181717?logo=github&logoColor=white)](https://github.com/InklingYoshi584/wathe-utils)
[![Loader: Fabric](https://img.shields.io/badge/loader-Fabric-dbd0b4?logo=fabric&logoColor=1f1f1f)](https://fabricmc.net)
[![Requires Wathe 1.4.1](https://img.shields.io/badge/requires-Wathe%201.4.1-9146ff)](https://modrinth.com/mod/wathe)

A feature-rich, customizable utility mod for Wathe.

# WARNING: This mod is **EXPERIMENTAL**. Please report bugs to the issue tracker.

## A NEW Autostart System!

- **Players ready up.** Everyone has a ready item in the hotbar. Enough ready players and a round
  starts by itself; no admin needed.
- **The lobby votes on a map.** A vote screen with map cards, icons and live counts, plus `/vote`
  for anyone without the mod.
- **The map is pasted.** The map is put in
  place and everyone is teleported onto it.
- **The round starts.** Wathe takes over from there, with the right light and door settings for the
  game mode.
- **Afterwards everyone comes back to the lobby** and the cycle repeats.

## A Map System!
- Players vote for maps they want to play on
- **Ships with a map!** The Harpy Express is included and switched on, so a fresh server can play
  straight away. More maps can be added at any time.
- **A map editor!** Build your own map, use the **Map Editor** block and **Editor Wand** to configure and save it. After a
  `/reload` (or straight away if `reloadOnSave` is on) the map shows up in the map list, switched
  off until you enable it.
- Share your maps through datapacks!

## Also included
- **Spectators can go back to the lobby!** No need to wait when you become a spectator, just go back to the lobby and have fun with the other spectators!

![The editor](https://raw.githubusercontent.com/wiki/InklingYoshi584/wathe-utils/images/editor-map-tab.png)

## You need

- Minecraft 1.21.1 and Fabric
- **Wathe 1.4.1-1.21.1** Other versions are refused on purpose: this mod adjusts how
  Wathe behaves internally and is only tested against that build.
- Fabric API
- Java 21

`kittywathe` and `happy-yes-wathe` cannot be installed next to this mod. Old kittyWathe map files
 can be imported.

## Documentation

Everything is in the wiki: installing, a quick start, the map editor, every
setting, and troubleshooting.

- [Wiki](https://github.com/InklingYoshi584/wathe-utils/wiki)
- [Source and issues](https://github.com/InklingYoshi584/wathe-utils)

## Credits

Wathe is made by doctor4t, and "The Last Voyage of the Harpy Express" is their team's map. The
Harpy Express map and the knife texture in the mod icon are included here so the mod works out of
the box; both remain the doctor4t team's work. Any other map comes from your own server or from
the editor.
