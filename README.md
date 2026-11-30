# Wathe Utils

[![Available on Modrinth](https://img.shields.io/badge/Modrinth-wathe--utils-1bd96a?logo=modrinth&logoColor=white)](https://modrinth.com/mod/wathe-utils)
[![Available on GitHub](https://img.shields.io/badge/GitHub-InklingYoshi584-181717?logo=github&logoColor=white)](https://github.com/InklingYoshi584/wathe-utils)
[![Loader: Fabric](https://img.shields.io/badge/loader-Fabric-dbd0b4?logo=fabric&logoColor=1f1f1f)](https://fabricmc.net)
[![Requires Wathe 1.4.1](https://img.shields.io/badge/requires-Wathe%201.4.1-9146ff)](https://modrinth.com/mod/wathe)

[Wathe](https://modrinth.com/mod/wathe) is doctor4t's murder-mystery game for Minecraft. Normally
someone has to paste a map and type a command to start every round. This addon does that part for
you: players ready up in a lobby, vote on a map, and the round starts on its own.

![The vote screen](wiki/images/ballot.png)

## What it adds

- **A lobby that runs itself.** Everyone gets a ready item in the hotbar. Enough ready players and a
  round starts by itself.
- **A map vote.** A vote screen with map cards and live counts, or `/vote` in chat for anyone
  without the mod.
- **The winner card.** The chosen map appears in the corner for a few seconds, then the map is put
  in place and players are put on it.
- **The round.** Wathe runs it, with the right light and door settings for the game mode.
- **A small HUD.** Phase, countdown, players ready, players still alive — moved wherever you like.
- **A map to start with.** The mod ships the Harpy Express map, switched on, so a fresh server can
  play the first round without anyone building anything. Add your own maps whenever you like.
- **A map editor that works in game.** Pick an area with a wand, choose where players stand, add a
  picture for the vote card, then save. No other program needed.
- **Lobby rules that make sense.** A player who goes back to the lobby is left alone: not pulled
  onto the train, not killed for standing below the map, not counted among the survivors.

The server does all the work. The client half is optional: without it, everything still works
through chat commands.

## What you need

- Minecraft 1.21.1 with Fabric
- [Fabric API](https://modrinth.com/mod/fabric-api)
- [Wathe](https://modrinth.com/mod/wathe) **1.4.1-1.21.1, exactly** — other versions are refused
  on purpose, because this mod adjusts how Wathe behaves and is only tested against that build
- Java 21

Wathe brings its own libraries with it (Ratatouille, Cardinal Components, Datasync, MidnightLib).
Do not install MidnightLib separately.

`kittywathe` and `happy-yes-wathe` cannot be installed next to this mod. Old kittyWathe *map files*
are fine — they can be imported.

## Installing

1. Put the jar in your server's `mods` folder. Put it in your client's `mods` folder too if you want
   the HUD, the vote screen and the editor screens.
2. Start the server once. It writes `config/wathe_utils-server.json`.
3. Continue below, or read the [wiki](wiki/Home.md).

The Modrinth page is not public yet, so its badge above leads nowhere for now. Until it is
released, take the jar from a green run on the
[Actions page](https://github.com/InklingYoshi584/wathe-utils/actions), or build it with
`./gradlew build`.

## First round

```mcfunction
# 1. Look at the current state. A normal Harpy Express lobby is already set up.
/wathe_utils status

# 2. Get a map: make one with the editor, or drop an .nbt file into a data pack.
#    Then switch it on — new maps start switched off.
/wathe_utils map list

# 3. Want to play right now?
/wathe_utils forcestart
```

Players now have a ready item. Enough of them ready and the round begins.

## Commands

Anyone can use the first group; the rest need to be an operator.

| Command | What it does |
| --- | --- |
| `/vote <map>` | vote for a map while the vote is open |
| `/lobby` | go back to the lobby from a round (refused while you are still playing) |
| `/wathe_utils ready` | join the queue for the next round |
| `/wathe_utils ready mode` | switch "every round" on or off |
| `/wathe_utils diag` | show your own state: phase, role, whether you are out, whether you are spectating |
| `/wathe_utils status` | show what is happening: phase, countdown, ready players, areas, maps |
| `/wathe_utils forcestart [mode]` | start a round right now |
| `/wathe_utils stop` / `skip` | stop the round / cut the current wait short |
| `/wathe_utils reload` | re-read the settings and the map list |
| `/wathe_utils paste <map>` | put a map in the world without starting a round |
| `/wathe_utils unstage` | put the lobby's own area and spawn back |
| `/wathe_utils editor` | give yourself the wand and an editor block |
| `/wathe_utils editor open` | open the editor block you are looking at |
| `/wathe_utils pos1` / `pos2` | set the two corners of the area you are saving |
| `/wathe_utils anchor arrival` | add a spot where players should stand |
| `/wathe_utils scankeys` | list the door keys inside your area |
| `/wathe_utils map save <id> <name>` | save the area as a map |
| `/wathe_utils map list` / `enable` / `disable` / `toggle` | manage which maps are in the vote |
| `/wathe_utils bind` / `unbind` | point the wand at an editor block, or stop |

## Settings

The server has one settings file, `config/wathe_utils-server.json`: which maps are in the vote, how
long the vote and the warmup last, how many players are needed, how often each game mode is picked,
and so on. Edit it and run `/wathe_utils reload`.

Your own screen has its own file, `config/wathe_utils.json`: whether the HUD is shown, where it sits
and how big it is. It is easier to change from the mods screen in game.

Both are described in [Configuration](wiki/Configuration.md).

## More

- [Wiki](wiki/Home.md) — installing, a quick start, what players see, making maps, every setting,
  troubleshooting
- [Report a problem](https://github.com/InklingYoshi584/wathe-utils/issues)
- `docs/design.md` — why the round flow is built the way it is (for contributors)

## Licence

LGPL-3.0; see [`LICENSE`](LICENSE) and [`NOTICE`](NOTICE). Wathe is All Rights Reserved. This
project calls its public API and patches a few behaviours where the API cannot express them; no
Wathe source code is copied. Two Wathe assets do ship — the Harpy Express map and the knife texture
in the icon — and they stay the doctor4t team's work; see `NOTICE`.
