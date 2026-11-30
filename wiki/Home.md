# Wathe Utils

Wathe is a murder-mystery game for Minecraft. Normally someone has to paste a map and type a
command to start a round. This mod does that part for you: players ready up in a lobby, vote on a
map, and the round starts on its own. It also adds a small HUD, a map vote screen and an in-game
map editor.

![The vote screen](images/ballot.png)

## Where to start

| I want to… | Read |
| --- | --- |
| put this on a server | [Installation](Installation.md) |
| get one round going today | [Quick start](Quick-Start.md) |
| know what players see | [Playing a round](Gameplay.md) |
| change timings or turn things off | [Configuration](Configuration.md) |
| have more maps | [Maps and voting](Maps.md) |
| build my own map | [Making a map](Map-Editor.md) |
| look up a command | [Commands](Commands.md) |
| run the server day to day | [Administration](Administration.md) |
| fix something that is broken | [Troubleshooting](Troubleshooting.md) |

## How a round goes

1. Players stand in the lobby and click their ready item.
2. When enough are ready, a short pause starts and then a vote opens.
3. Players pick a map. When the vote ends the winner is shown in the corner for a few seconds.
4. The map appears in the yard and everyone is placed on it.
5. The roles are handed out and the round begins.
6. When it ends, the lobby comes back and step 1 starts again.

The same cycle runs in the server's log as `IDLE`, `COOLDOWN`, `VOTING`, `PASTING`, `WARMUP`,
`STARTING` and `RUNNING`. Those words show up in `/wathe_utils status` and in the log.
