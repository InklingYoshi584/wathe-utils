# Wathe Utils wiki

A server-side round runner, client HUD and map editor for **Wathe** on Minecraft 1.21.1 /
Fabric. Wathe is doctor4t's murder-mystery social game; this addon turns "an admin pastes a
map and types `/wathe:start`" into a lobby where players queue, vote and play by themselves.

## Start here

| Page | Read it when |
| --- | --- |
| [Installation](Installation.md) | You are putting the mod on a server or client for the first time |
| [Quick start](Quick-Start.md) | The server is running and you want a first playable round |
| [Gameplay](Gameplay.md) | You want to know what players see: the ready item, the vote, the result card, spectating |
| [Maps and voting](Maps.md) | You are managing the map pool and the ballot |
| [Map editor](Map-Editor.md) | You are authoring a map: wand, anchors, icon, saving |
| [Commands](Commands.md) | You want the full command list with arguments |
| [Configuration](Configuration.md) | You are editing the server or client config |
| [Administration](Administration.md) | You run the server: staging, resets, backups, diagnostics |
| [Troubleshooting](Troubleshooting.md) | Something does not start, paste or look right |

## What the mod adds, in one table

| Phase | Who drives it | What happens |
| --- | --- | --- |
| `IDLE` | lobby | Players queue with the ready item; the round starts when enough are ready |
| `COOLDOWN` | lobby | Short wait so late joiners can queue; the vote time is folded in when only one map is enabled |
| `VOTING` | players | Ballot screen or `/vote`; the tally closes when the timer ends or an admin skips |
| `PASTING` | server | The winner's card is shown; when its countdown ends the map is pasted into the stage area |
| `WARMUP` | server | The roster is placed on the map's arrival points; no roles, no map effect yet |
| `STARTING` | server | Wathe starts the round; the light and the steel-door rule are applied |
| `RUNNING` | Wathe | Wathe's own round, with this mod's HUD, door and lobby rules on top |

## Design authority

The behaviour is specified in [`docs/design.md`](https://github.com/InklingYoshi584/wathe-utils/blob/main/docs/design.md). When this wiki and the
design disagree, the design wins; when the design and the code disagree, the code is a bug.
