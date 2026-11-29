# Gameplay

What players see from the moment they join the lobby until the round ends.

## The ready item

Every player in the lobby carries a **ready item** in the ninth hotbar slot. Its icon and
label show the current state:

| Label | Meaning |
| --- | --- |
| Ready | Queued for the next round; right-click withdraws |
| Not ready | Not queued; right-click queues |
| Ready (every round) | Queued for this round *and* every following round |
| Voting | A ballot is open; right-click opens the vote screen |
| Starting | The round is starting; the item does nothing |
| Spectate | You are watching a running round; right-click jumps to the spectator point |

Commands do the same thing without the client mod: `/wathe_utils ready` queues once,
`/wathe_utils ready mode` toggles the every-round mode, `/vote <map>` votes.

The item is withheld while you are actually playing (from the paste until the round ends), so
it cannot be used to opt out mid-round.

## The vote

Once enough players are ready the lobby enters `COOLDOWN` and then `VOTING`. If only one map
is enabled, the ballot is skipped and the vote time is added to the countdown instead.

- The vote screen lists the candidate maps with their icon, background and current tally.
- Click a card to vote; the card shows your choice. Change it from the inventory's
  "Change vote" button while the ballot is still open.
- Vanilla clients use `/vote <map>`.
- Ties are broken by the configured tally mode; a map played recently is excluded when
  `excludeLastPlayedMaps` is set.

## The result card

When the tally closes, the winner appears as a **card in the top-right corner** with its name
and art, and the centre line counts down "Teleporting in Ns". Nothing steals control: no
screen opens, the hotbar stays usable. When the countdown ends the map is pasted and everyone
is teleported into it.

This is also the phase where the server has already moved on: `PASTING`.

## The round

| Phase | What players experience |
| --- | --- |
| `WARMUP` | Placed on the map's arrival points, no roles yet, no fog or motion; the arena is staged plain |
| `STARTING` | Wathe hands out roles; the screen shows the role card |
| `RUNNING` | Wathe's round. The HUD shows "Game Running: N Alive" below the timer for viewers |

The light of the round is fixed by the mode: a **loose ends** round is always at sundown, a
**discovery** round at noon, and every other mode uses the map's own time preset.

## Dying and watching

- A dead player becomes a spectator by default.
- The ready item (or `/lobby`) sends you back to the lobby: inventory cleared, health and
  hunger restored, train effect gone, and you keep the pre-game feel — slow walk, restricted
  inventory, the round timer and the alive count.
- In the lobby you are outside the round: Wathe does not pull you onto the train, does not
  kill you for standing below the play area, and does not count you among the survivors, so
  the round can still be won.
- Right-click the ready item again to go back to spectating.

## Multiplayer notes

- The player cap and minimum are read from the server config; exceeding the advisory cap only
  warns.
- Chat commands are registered both bare (`/vote`, `/lobby`) and under `/wathe_utils`, so
  servers that namespace commands still work.
