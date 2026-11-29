# Editor Load / Paste, yard snapshot removal, mode pool

Status: agreed with the maintainer (grill session 2026-11-28). Not implemented yet.

This document is the authoritative plan for four coupled changes. `docs/design.md` is
updated to match as the code lands; until then this file wins for these features.

## 1. Editor "Load"

A map editor block holds the map document (identity, presentation, selection corners,
arrivals, modes, player limits, role items, rooms). There is no way to read a saved map
back into it today.

- Entry: a `Load…` button on the Map tab, on the same row as `Save map`, next to the id
  box. The id box names the map to load.
- Source: maps present in the loaded pool only (`MapServices.pool()`), so a new file needs
  `/reload` first.
- It reads the map file and fills the whole draft:
  - `meta`: name, author, `iconBorderColor`, `textColor`, `fallbackColor`, icon bytes,
    background bytes, blurhash.
  - `variables`: time preset, weather, `mapEffect`, `steelDoorsLocked`, min/max players,
    role item lists, rooms, `pasteOffset`.
  - The selection corners come from the file's `playArea` converted through the map's
    paste origin (anchor rule + `pasteOffset`), and the arrival points are converted from
    offsets to world positions the same way.
  - The id box is replaced by the loaded id.
- Empty fields in the file clear the corresponding draft field, so `Load` then `Save`
  reproduces the original file. That includes `pasteOffset`: the saver must write the
  draft's value instead of the current unconditional `Vec3i.ZERO`.
- A dirty draft asks for confirmation first (client confirmation screen: discard & load /
  cancel). Loading never touches the world and never pastes a structure.

## 2. Editor "Paste"

The editor pastes the loaded map's structure so it can be inspected and edited.

- Requires a successful `Load`: the paste target is the draft's bound map id.
- Refused when the file has no structure (static or imported maps), with a message.
- Two clicks:
  1. `Paste` closes the editor screen, arms the paste, and outlines the footprint the
     structure will write, in green, using the wand's box renderer. The outline is a
     separate preview state because the player usually is not holding the wand; the
     renderer draws when the wand is held **or** a preview is active.
  2. Reopening the editor and pressing `Paste` again performs the paste; a `Cancel`
     button disarms it. The armed state has no timeout and is not tied to the round phase.
- The paste itself:
  - Footprint is cleared to air first (structure height, the map's own box).
  - The structure is placed with its minimum corner one block east of the editor block at
    the same height; the offset is fixed, never cumulative, and it keeps the editor block
    outside the cleared region.
  - Blocks and entities are placed (structures' armor stands, item frames, ...); hostile
    mobs are filtered out, exactly like the round paste.
  - The draft's selection corners and arrival points move to the new origin; every other
    draft field stays untouched.
  - Refused when the editor block itself falls inside the footprint (defensive; the
    +1 X offset normally makes that impossible).
- `Load` uses the same reference: the selection and arrivals are placed around the editor
  block, not around the round's paste anchor.
- It does not apply map variables (play area, spawn, time, doors) and does not touch the
  round's staging state.

## 3. Remove the yard block snapshot

The `<world>/wathe_utils_yard.nbt` scenery snapshot and everything that restores it are
removed. The lobby's *variable* snapshot (`config/wathe_utils-lobby-snapshot.json`) is a
different feature and stays: it keeps the lobby's play area, spawn and spectator spawn
from being overwritten by a staged map, and `unstage` / shutdown still restore it.

- Delete: `captureYardOnce`, `restoreYard`, the `/wathe_utils restore-yard` command,
  `yardDirty`/`hasStagedGeometry`, the round-end block restore, the shutdown restore and
  the startup heal of a staged yard.
- Move the existing `wathe_utils_yard.nbt` to `wathe_utils_yard.nbt.bak`.
- The round paste keeps clearing the whole lobby play area before pasting; after this
  change nothing puts the scenery back.
- `/wathe_utils lobby-stock` was the manual way back to the stock lobby geometry; it is removed
  too (2026-11-29). The lobby snapshot restores the geometry at the next start, and `unstage`
  forces it immediately, so no command is needed.

## 4. Mode source: weighted pool, no per-map mode

`defaultMode` and the per-map `modes` whitelist are removed from the format and the
editor. Old files keep the keys; the reader ignores them, so no migration is needed.

- New server config `modePool`: a weighted list of `{mode, weight, minPlayers}`, default
  `murder 10 / loose_ends 1` (no discovery by default), filtered by the ready count and
  sampled per round.
- `resolveMode` becomes a pool sample. The sampled mode must thread through every place
  that used the map's default: the `forcestart` pre-check, `startWatheRound`, `closeVote`
  and the smallest-minimum scan; otherwise a forced discovery round is still rejected by
  murder's six-player minimum.
- `/wathe_utils forcestart [<mode>]`: an explicit mode overrides the pool for that round.

## 5. Editor UI cleanups

- The Mode cycle button is removed from the Map tab. The row keeps Time / Motion / Doors.
- The Motion tooltip becomes: dynamic runs the train and its scenery, static keeps
  everything still.
- `Load…` and `Paste` sit on the Save row.

## 6. Implementation slices

| Slice | Content |
|---|---|
| A | Yard snapshot removal, `modePool`, `forcestart [mode]`, `resolveMode` threading |
| B | `Load`: file to draft conversion, dirty confirmation, `pasteOffset` round-trip |
| C | `Paste`: armed state, preview outline, footprint clear, structure placement, selection move |
| D | UI: Mode button removal, tooltip, Load/Paste buttons |
| E | `docs/design.md` updates for all of the above |

## 7. Acceptance

- `Load` then `Save` reproduces the original file except for the documented
  exceptions: the format version is normalized, `spectator` always mirrors the primary
  arrival (the editor never authors it), and arrival yaw/pitch come from the player saving
  the map (the draft stores positions only). Everything else — items, rooms, images,
  colours, name, author, time, weather, effect, doors, players, playArea, `pasteOffset` —
  must match; verify with an NBT diff of a copy saved under a temporary id.
- `Paste` lands one block east of the editor block at the same height, clears only the
  footprint, keeps the editor block and its draft alive, and moves the selection and
  arrivals with the structure.
- A round paste clears the play area, creates no `wathe_utils_yard.nbt`, and the
  `restore-yard` command no longer exists.
- The weighted pool filters by ready count; `forcestart <mode>` overrides it and its
  pre-check uses the overridden mode's minimum.
- `./gradlew build` passes, and an in-game pass covers one editor load/paste cycle and one
  six-player round.
