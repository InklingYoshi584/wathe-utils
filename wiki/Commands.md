# Commands

Commands marked "op" need permission level 2, which means operator. The rest work for everyone.

## For players

| Command | What it does |
| --- | --- |
| `/vote <map>` | vote for a map while the vote is open |
| `/wathe_utils vote <map>` | the same thing, under the mod's name |
| `/lobby` | go back to the lobby from a round (refused while you are still playing) |
| `/wathe_utils lobby` | the same thing |
| `/wathe_utils ready` | join the queue for the next round |
| `/wathe_utils ready mode` | switch "every round" on or off |
| `/wathe_utils diag` | show your own state: phase, role, whether you are out, whether you are spectating, and so on |

## Running rounds (op)

| Command | What it does |
| --- | --- |
| `/wathe_utils status` | the current state of everything: phase, countdown, ready players, areas, map anchor, doors, map pool |
| `/wathe_utils forcestart [mode]` | start a round right now; with a mode name, that mode is used for this round |
| `/wathe_utils stop` | stop the current round or countdown |
| `/wathe_utils skip` | end the waiting period, the vote or the warmup early (the map-pasting wait cannot be skipped) |
| `/wathe_utils reload` | re-read the settings file and reload the map list |

## Maps and staging (op)

| Command | What it does |
| --- | --- |
| `/wathe_utils paste <map>` | put a map in the world without starting a round |
| `/wathe_utils paste-anchor [pos]` | set where maps are pasted |
| `/wathe_utils unstage` | remove the pasted map and put the lobby back |

The lobby's area, spawn and ready area are not set by command — they come with the world.

## The map editor (op)

| Command | What it does |
| --- | --- |
| `/wathe_utils editor` | give yourself the wand and an editor block |
| `/wathe_utils editor open` | open the editor block you are looking at |
| `/wathe_utils pos1 [pos]` / `pos2 [pos]` | set the two corners |
| `/wathe_utils scankeys` | list the door keys inside your selected area |
| `/wathe_utils anchor arrival` | add an arrival point where you are looking |
| `/wathe_utils map save <id> <name>` | save the selected area as a map |
| `/wathe_utils map list` | list every map, each with an ON/OFF button |
| `/wathe_utils map enable <id>` | put a map in the vote |
| `/wathe_utils map disable <id>` | take a map out of the vote |
| `/wathe_utils map toggle <id>` | switch a map on or off |
| `/wathe_utils bind [pos]` / `unbind` | point the wand at an editor block, or stop |

## The words in status and logs

```
IDLE → COOLDOWN → VOTING → PASTING → WARMUP → STARTING → RUNNING → IDLE
```

`IDLE` is the lobby waiting for players, `COOLDOWN` the short pause, `VOTING` the map vote,
`PASTING` the winner card, `WARMUP` players standing on the fresh map, `STARTING` the moment roles
are handed out, and `RUNNING` the round itself.
