# Playing a round

You join the lobby, say you are ready, vote on a map, and the round starts by itself. This page is
what you see while that happens.

## The ready item

![The lobby HUD and the ready item in the last hotbar slot](images/lobby-hud.png)

Everyone in the lobby has a ready item in the last hotbar slot. If you throw it away or move it, it
comes back there.

The name on the item tells you where you stand. `Ready` in green means you are **not** in the queue
yet — right-click to join.

| The item says | When | Right-click does |
| --- | --- | --- |
| `Ready` (green) | you are not in the queue | joins the queue |
| `Unready` (red) | you are in the queue | leaves the queue |
| `Vote` (white) | a vote is open and you are in the queue | opens the vote screen |
| `Round starting` (grey) | a round is starting and you are not in it | nothing |
| `You can't unready now` (grey) | a round is starting and you are in it | nothing |
| `Spectate` (blue) | a round is running and you are watching | takes you to the spectator spot |
| `Ready (Auto Ready On)` (gold) | you joined every round and are not in this one | joins the queue |
| `Unready (Auto Ready On)` (gold) | you joined every round and are in this one | leaves this round's queue |

- **Left-click** switches "every round" on and off. With it on you are queued for each round
  without clicking anything.
- The gold names only appear while you are waiting in the lobby. During a vote, someone in the queue
  sees `Vote`; someone who is not in the queue still sees `Ready`.
- Once a round is really going, players in it lose the item — it would be an escape hatch. Someone
  who is only watching keeps the grey starting names until the round begins.

If you do not have this mod on your client, the chat commands do the same:

```mcfunction
/wathe_utils ready        # join the queue for the next round
/wathe_utils ready mode   # switch "every round" on or off
/vote <map>               # vote without the vote screen
```

## Ready without clicking

Walking into the lobby's ready area is enough. While the lobby is waiting or counting down, the
server adds anyone standing in that area to the queue.

Three words that are easy to mix up:

| Word | Means |
| --- | --- |
| in the ready area | you are physically standing in the lobby box |
| ready | you count for the next round: in the queue, or standing in the ready area |
| in the queue | you asked to play, and you stay in even if you walk out of the box |

The queue empties after every round. You can join while the lobby waits, counts down, or while a
vote is open; you can only leave while it waits or counts down. Once the map is being prepared,
nothing changes until the round is over.

## The vote

![Two maps on the vote screen](images/ballot.png)

When enough players are ready, a short pause follows and then the vote opens. If only one map is
switched on there is nothing to vote for; that map just starts.

- You can vote if you are ready — in the queue, or standing in the ready area.
- Click a card to vote for that map. You can change your mind until the vote closes.
- If you do not vote, you are not abstaining: at the end everyone who is ready but has not voted
  gets a random map, so the round always has a winner. If too few players are left at the end, the
  vote is simply cancelled.
- The vote closes by itself, or earlier if an admin skips it.

## The winner card

![The winner card in the top-right corner](images/winner-card.png)

Once the vote is over, the winning map appears as a card in the top-right corner with its name and
picture, and a countdown in the middle of the screen. Nothing takes over your controls — no screen
opens and you can still walk around. When the countdown ends the map appears and everyone is
teleported onto it.

## The round

| Moment | What it feels like |
| --- | --- |
| The map appears | Players are placed at the map's arrival points. No roles yet, no fog, no moving train. |
| The round starts | You get your role, with the usual screen. |
| During the round | Wathe's game, with the alive counter under the timer for anyone watching. |

The light depends on the game mode: loose ends is always at sunset, discovery always at noon, and
anything else uses the time the map asked for.

## Dying and watching

- When you die you watch the rest of the round.
- You can go back to the lobby with `/lobby` or by using the ready item. Your inventory is
  emptied, your health and hunger are restored, and the round's effects stop following you.
- In the lobby you are out of the round: the game does not pull you onto the train, does not kill
  you, and does not count you among the living, so the round can still be won without you.
- Right-click the item again to go back to watching.

## A few extra notes

- The player limit in the settings is only used for a chat warning. Going over it does not stop
  anyone.
- Voice chat is optional. Wathe handles the voice groups; this mod does not add its own.
- Commands work both ways — `/vote` and `/lobby` on their own, or under `/wathe_utils` — so servers
  that insist on prefixed commands still work.
