# Troubleshooting

Start with `/wathe_utils status`; it answers most of these directly.

## The countdown never starts

- `ready=<n>` below `voteMinPlayers` (and below 2): more players must use the ready item.
- `enabledMaps` empty: the queue system stays idle by design and Wathe's own autostart applies.
  Enable a map with `/wathe_utils map enable <id>`.
- Wathe's game state is not `INACTIVE`: a round is already running; `/wathe_utils stop` first.
- Players stand outside the ready area: `inReadyArea` in the status output tells you. The box is
  the lobby world's own `wathe:mapvariables`; a stock Harpy Express lobby already has it.

## The ballot does not appear

- One enabled map, or one candidate after `excludeLastPlayedMaps`: the vote is skipped and the
  countdown absorbs the vote time — this is intended.
- Only queued players can vote; a player without the client mod uses `/vote <map>`.
- `voteMinPlayers` above the current ready count: no ballot opens.

## Players stand in the air or at the map origin

The map has no usable arrival anchor. Open it in the editor, stand on the floor in the play
area and run `/wathe_utils anchor arrival`, then save. A map with `arrivals=(0,0,0)` places
everyone at the paste origin — the corner of the lobby play area.

## The paste lands in the wrong place

The anchor came from somewhere you did not expect. Check `pasteAnchor=` in `/wathe_utils status`:
it is an explicit `/wathe_utils paste-anchor <pos>` when one is recorded, otherwise one block
above the lobby play area's floor at its centre. Remember the play area is the selection box, so
its minimum corner defines where the build lands.

## The lobby is dark, the world is wrong, or the map geometry is stuck in the lobby

The staged map's variables were saved as the lobby's. `/wathe_utils unstage` restores them from
the lobby snapshot the mod keeps in `config/wathe_utils-lobby-snapshot.json`, which is also
applied at the next start — restart once if the world still looks staged.

## The train does not move, or the doors are open

- Motion comes from the map's effect; a `wathe:generic` map keeps the train still.
- A moving train shuts its steel doors; a still map follows its own locked flag. Wooden and
  glass doors are never jammed, and a lockpick still opens a steel door.
- If the train already ran once and stopped, the round was reset — paste again.

## Fog, snow or a moving train while I am in the lobby

Those effects are world-wide, so the client hides them for anyone who is not on the train. If
you still see them, the client is not running this mod, or the phase snapshot has not arrived
yet (it updates once a second).

## I returned to the lobby but keep getting dragged back

That was a lorry of bugs; all of them are fixed in current versions. Run `/wathe_utils diag`:
`resident=true livingParticipant=false aliveAndSurvival=false` means the server treats you as a
lobby resident. If those values differ, report them with the version.

## The map image uploads blurry or not at all

- Any PNG works; huge screenshots are accepted and cropped in game.
- The crop screen shows a sharp preview; the saved image is the crop, not the whole picture.
- If the editor reports the file is too large, resize the source or crop it first.

## An older Wathe refuses to load the mod

Intended. The manifest pins `wathe =1.4.1-1.21.1` and `wathe` is a hard dependency, so the launch
stops on an "Incompatible mods found" screen naming `wathe_utils` — the server does not come up
without this mod's dependency satisfied. Only 1.4.1 is built and tested against it, and the
bytecode patches assume its internals. Update Wathe to 1.4.1-1.21.1; do not edit the manifest to
force an older jar.

## Reporting a problem

Include: mod version, Wathe version, `/wathe_utils status`, `/wathe_utils diag` for the
affected player, and the relevant lines of `logs/latest.log` (debug logging on for
`online.inklingyoshi.wathe_utils` if the problem is behavioural).
