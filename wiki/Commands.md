# Commands

Permission level 2 means operator. Player commands work for everyone.

## Players

| Command | Effect |
| --- | --- |
| `/vote <map>` | Vote for a map while the ballot is open; refuses politely otherwise |
| `/wathe_utils vote <map>` | Same, namespaced form |
| `/lobby` | Return to the lobby from a round; refused for a living participant |
| `/wathe_utils lobby` | Same |
| `/wathe_utils ready` | Queue for the next round |
| `/wathe_utils ready mode` | Toggle "ready every round" |
| `/wathe_utils diag` | Print your own round state: phase, role, elimination, spectator, game mode, resident mark |

## Round control (op)

| Command | Effect |
| --- | --- |
| `/wathe_utils status` | Status lines: Wathe game state, phase and countdown, ready/queued, areas, paste anchor, steel doors, player state, map pool |
| `/wathe_utils forcestart [mode]` | Start a round now; `mode` overrides the weighted pool for this round |
| `/wathe_utils stop` | Drop the current round or countdown |
| `/wathe_utils skip` | End the running cooldown, ballot or warmup early (the paste wait is not skippable) |
| `/wathe_utils reload` | Re-read the server config and rescan the map pool |

## Staging (op)

| Command | Effect |
| --- | --- |
| `/wathe_utils stage` | Record your block position as the stage origin |
| `/wathe_utils paste <map>` | Paste a map into the stage area without starting a round |
| `/wathe_utils paste-anchor [pos]` | Record the paste anchor of the staged map |
| `/wathe_utils unstage` | Clear the staged map and restore the lobby's own variables |
| `/wathe_utils lobby-area <from> <to>` | Record the lobby ready area |
| `/wathe_utils lobby-spawn` | Record the lobby spawn |
| `/wathe_utils lobby-stock` | Restore the stock Harpy Express lobby geometry |

## Editor (op)

| Command | Effect |
| --- | --- |
| `/wathe_utils editor` | Give the editor wand and map editor block |
| `/wathe_utils editor open` | Open the nearby map editor block |
| `/wathe_utils pos1 [pos]` / `pos2 [pos]` | Set the selection corners |
| `/wathe_utils scankeys` | List door key names in the selection |
| `/wathe_utils anchor arrival` | Add an arrival anchor at the looked-at block |
| `/wathe_utils map save <id> <name>` | Save the selection as a map |
| `/wathe_utils map enable|disable|toggle <id>` | Change a map's enabled state |
| `/wathe_utils map list` | List every map with a clickable on/off token |
| `/wathe_utils bind [pos]` / `unbind` | Link or clear the wand's editor block |

## Phase names in messages

The status and logs use the phase names below; the HUD shows the same states in words.

```
IDLE → COOLDOWN → VOTING → PASTING → WARMUP → STARTING → RUNNING → IDLE
```
