# Gameplay

What players see from the moment they join the lobby until the round ends.

## The ready item

Every player in the lobby carries a **ready item** in the ninth hotbar slot (it is re-created there
whenever it is missing). Its label shows the state, and the label names the state you are in — the
green `Ready` means *you are not in the queue yet*:

![The lobby HUD above the ready item, idle phase](images/lobby-hud.png)

| Label | When | Right-click does |
| --- | --- | --- |
| `Ready` (green) | not queued, `IDLE`/`COOLDOWN` (and `VOTING` while not queued) | joins the queue |
| `Unready` (red) | queued, `IDLE`/`COOLDOWN` | leaves the queue |
| `Vote` (white) | queued, `VOTING` | opens the vote screen |
| `Round starting` (grey) | not queued, `PASTING`/`WARMUP`/`STARTING` | nothing; the action bar says the round is starting |
| `You can't unready now` (grey) | queued, `PASTING`/`WARMUP`/`STARTING` | nothing; the queue is frozen until the round ends |
| `Spectate` (cyan) | `RUNNING`, and you are not playing | teleports you to the spectator point |
| `Ready (Auto Ready On)` (gold) | every-round mode on, not queued | joins the queue |
| `Unready (Auto Ready On)` (gold) | every-round mode on, queued | leaves the queue |

- **Left-click** toggles the every-round mode; **right-click** applies the state above.
- The every-round labels only appear in `IDLE`/`COOLDOWN`; during a ballot the label is plain
  `Vote` so the click can open the screen.
- The item disappears while you are actually in the round: a roster member loses it from `WARMUP`
  on, a living participant never has it, and it comes back after the round. Someone who is not on
  the roster keeps `Round starting` / `You can't unready now` through the start, which is how a
  bystander can still see the countdown.

Commands do the same thing without the client mod: `/wathe_utils ready` queues once,
`/wathe_utils ready mode` toggles the every-round mode, `/vote <map>` votes.

### Being ready without clicking

Standing inside the lobby's **ready area** counts as ready: the server adds you to the queue while
it is `IDLE` or in `COOLDOWN` (unless you explicitly left it), so a player who walks into the
staging area is in the next round without touching the item. Three different things are easy to
confuse:

| Term | Meaning |
| --- | --- |
| in the ready area | physically inside the box Wathe uses as the lobby |
| ready | eligible for the next round: queued, or standing in the ready area |
| queued | explicitly in the queue, which is what survives a walk out of the box |

Queue lifecycle: the queue is cleared when a round ends. Joining is accepted in `IDLE`, `COOLDOWN`
and `VOTING` (a late arrival can still be counted); leaving is accepted in `IDLE` and `COOLDOWN`
only, so a queued player is locked in once the ballot opens. Both the ready click and the
every-round toggle are refused from `PASTING` on. A single `/wathe_utils ready` covers one round;
the every-round mode persists until you turn it off.

## The vote

![The map vote screen with two candidate cards](images/ballot.png)

Once enough players are ready the lobby enters `COOLDOWN` and then `VOTING`. If only one map
is enabled, the ballot is skipped and the vote time is added to the countdown instead.

- Anyone who is **ready** may vote: queued, or standing in the ready area. Leaving the queue
  during the ballot is refused; if your readiness came only from standing in the area, stepping
  out closes your ballot screen, while a queued player keeps it.
- The vote screen lists the candidate maps with their icon, background and current tally.
- Click a card to vote; the card shows your choice. Change it from the inventory's
  "Change vote" button while the ballot is still open.
- Vanilla clients use `/vote <map>`.
- **Not voting is not abstaining.** At the close the server drops the ballots of players who are no
  longer ready, then gives every still-ready player who never voted a uniformly random candidate,
  so a silent lobby still produces a winner. If fewer than `voteMinPlayers` are still ready, the
  ballot is cancelled instead.
- Ties are broken uniformly at random under `MOST_VOTES`; `ROULETTE` draws a candidate in
  proportion to the ballots. A map played recently is left out when `excludeLastPlayedMaps` is
  set.

## The result card

![The winner card in the top-right corner counting down to the teleport](images/winner-card.png)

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
