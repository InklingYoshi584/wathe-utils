# Something is broken

Start with `/wathe_utils status`. Most of these are answered by that one line.

## Nothing ever starts

- Not enough players are ready. The line says `ready=<n>`; it has to reach the number in
  `voteMinPlayers` (and at least 2).
- No map is switched on. With none, the mod stays out of the way and Wathe starts rounds by itself;
  check `/wathe_utils map list` for `[ON]`.
- A round is already running. `/wathe_utils stop` first.
- Everyone is standing outside the lobby's ready area. `inReadyArea` shows how many are inside it.

## The vote does not open

- Only one map is switched on, or only one is left after the recently-played ones are removed. Then
  there is no vote and the map simply starts.
- A map you just saved is switched off until you turn it on.
- The vote only opens for players who are ready, and only when there are enough of them. Players
  without the mod vote with `/vote <map>`; anyone who does not vote gets a random map instead.

## Players appear in the air or in the lobby corner

The map has no usable arrival point. Open it in the editor, stand on the floor where players should
appear, run `/wathe_utils anchor arrival`, then save. A map with an arrival point of `0 0 0` drops
everyone at the map's paste spot in the lobby instead.

## The map appears in the wrong place

Nothing can move the spot any more: maps are always placed above the middle of the lobby's play
area, lined up with its track. If a map lands somewhere odd, either the lobby's own values were
overwritten (`/wathe_utils unstage` restores them) or the map itself was built in a way that does
not line up — rebuild it around the lobby's track and save again.

## The lobby looks wrong after a round

A map's settings were saved into the lobby. `/wathe_utils unstage` puts the lobby's own area, spawn
and spectator point back, and the same happens the next time the server starts. Restart once if it
still looks wrong.

## The train does not move, or the doors are open

- Motion is a property of the map: a map set to Static keeps the train standing.
- A moving train shuts its steel doors. A still map uses its own doors setting. Wooden and glass
  doors are never jammed, and a lockpick opens a jammed steel door.
- If the train already ran and stopped, the round was reset — paste the map again.

## Fog, snow or a moving train while I am in the lobby

Those effects belong to the whole world, so the client simply does not draw them for anyone who is
not on the train. If you still see them, your client either does not have this mod, or the update
from the server has not arrived yet (it comes about once a second).

## I went back to the lobby and keep getting pulled into the round

That was a set of bugs, fixed in current versions. `/wathe_utils diag` shows whether the server
thinks you are a lobby resident: `resident=true livingParticipant=false aliveAndSurvival=false`
means yes. If those values disagree, report them with your mod version.

## The map picture is blurry or will not upload

- Any PNG works, including large screenshots.
- The crop screen is what gets saved, not the whole picture, so frame it there.
- If it says the file is too big, crop tighter or use a smaller source.

## An old Wathe does not load the mod

That is on purpose. The mod only works with Wathe 1.4.1-1.21.1, and the game refuses to start with a
different Wathe. Update Wathe; do not edit the mod file to force it.

## The game or the server will not start

Find the first line in `logs/latest.log` that mentions incompatible mods:

| What it says | What to do |
| --- | --- |
| it wants `wathe =1.4.1-1.21.1` | a different Wathe is installed — put 1.4.1 in |
| Wathe is missing | install Wathe |
| MidnightLib conflict or duplicate mod | delete your own MidnightLib; Wathe includes it |
| Fabric API missing | install Fabric API 0.116.7+1.21.1 or newer |
| a Java version error | run the game and the server on Java 21 |
| `kittywathe` or `happy-yes-wathe` listed as incompatible | remove that mod |
| a mixin error mentioning `wathe_utils` | another mod changes the same part of Wathe; remove it and report the pair |
| works on one side only | the client and server have different versions of the mod — use the same build |

A server only loads the server half, so a crash that only happens on a client is a client-side
problem, not the server's.

## Asking for help

Send: the mod version, the Wathe version, the output of `/wathe_utils status`, the output of
`/wathe_utils diag` for the player involved, and the matching lines from `logs/latest.log`. Turn on
debug logging for `online.inklingyoshi.wathe_utils` if the problem is about how a round behaves.
