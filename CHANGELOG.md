# Changelog

## [0.3.0] — 2026-11-30

### Added
- The Harpy Express map ships with the mod and is switched on by default, so a fresh server can
  play its first round without building anything. The map remains the doctor4t team's work and is
  credited in `NOTICE`; no other map is included.

### Removed
- `/wathe_utils paste-anchor` and the world component behind it. Maps are always built above the
  middle of the lobby's play area, because every server runs the same Harpy Express lobby; a moved
  spot only breaks maps that already line up with the track. Worlds that used the old command keep
  a harmless unread entry in `level.dat`.
- `/wathe_utils stage`, `lobby-area`, `lobby-spawn` and `lobby-stock`, plus the `stageOrigin`
  and `lobbySpawn` config keys. The lobby world already carries the Harpy Express yard, ready
  area and spawn, and the lobby snapshot restores them if a staged map was saved over them, so
  the four commands only offered a way to break a working lobby. `/lobby` and the round-end return
  now use the lobby's own spawn.

## [0.1.0] — 2026-11-29

First release, for Minecraft 1.21.1 / Fabric / Wathe 1.4.1-1.21.1.

### Lobby and queue
- Ready item in the hotbar: right-click queues, a per-player "every round" mode keeps you
  queued, and the item shows its state (ready, not ready, every round, voting, starting,
  spectate).
- Chat fallbacks for vanilla clients: `/wathe_utils ready`, `/wathe_utils ready mode`,
  `/vote <map>`, `/lobby`.
- Countdown absorbs the vote time when only one map is enabled, so a single-map server does
  not wait through a ballot.

### Votes and staging
- Ballot with the enabled map pool, `MOST_VOTES` or `ROULETTE` tally, last-played exclusion
  and a weighted game-mode pool per round.
- The winner is shown as a card in the top-right corner with a teleport countdown; the paste
  happens when it ends and never takes control away from the player.
- The map is pasted into the stage area, the ready area is swapped for the play area, the
  roster is staged on the map's arrival points and Wathe starts the round.

### Scene
- Map effect, steel-door rule and light of day are applied at the start: loose ends rounds run
  at sundown, discovery rounds at noon, every other mode uses the map's preset.
- Warmup stages the arena plain, without fog, snow or a moving train.
- Steel doors are jammed only on `TrainDoorBlock`; a lockpick still opens them and the
  per-second refresh no longer shuts a door somebody opened.

### Lobby residents
- A dead player can return to the lobby: inventory cleared, health restored, no train effect,
  pre-game walk speed and inventory rules, round timer and alive count still visible.
- Residents are outside the round: no pull onto the train, no out-of-bounds kill, no forced
  spectator mode, and the win conditions ignore them.
- The ready item takes them back to spectating.

### Map editor
- Selection wand and map editor block: play area, arrival anchors, door-key scan, icon and
  background upload with an in-game crop screen, role-scoped starting items, save into a
  generated datapack.
- Every screen action has a command equivalent for scripted work.

### Administration
- `/wathe_utils status` prints phases, areas, map pool with on/off flags, steel doors and
  per-player state; `/wathe_utils diag` explains one player's round state.
- `/wathe_utils stage`, `paste`, `paste-anchor`, `unstage`, `lobby-area`, `lobby-spawn`,
  `lobby-stock`, `forcestart`, `skip`, `stop`, `reload`.
- Wathe compatibility is pinned: the manifest refuses anything but 1.4.1-1.21.1 and declares
  `kittywathe` and `happy-yes-wathe` incompatible.

### Known limits
- No map is bundled; author one in the editor or import a datapack map.
- Client features (HUD, vote screen, editor screens) require this mod on the client; without it
  everything works through commands.
