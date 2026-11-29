# Wathe Utils — Design Spec

Status: draft, under active interview. Every section marked **confirmed** is a decision the
owner has made; anything under "Open questions" is not yet decided.

Target: Wathe 1.4.1-1.21.1, Minecraft 1.21.1, Fabric, Java 21.
License: LGPL-3.0 for this mod. Wathe is ARR; only its public API and, where unavoidable,
targeted mixins are used.

## 1. Scope and deployment

- Public release, but validated on the owner's server first.
- Works with zero custom maps: the mod then does not touch Wathe's autostart and behaves
  like vanilla Wathe.
- With no enabled map the queue system stays idle (falls back to Wathe autostart). A single
  enabled map is playable: there is nothing to vote between, so the lobby skips the ballot and
  starts that map through the normal paste and warmup path.
- `breaks`: `kittywathe` and `happy-yes-wathe`.
- Still reads `data/kittywathe/maps/*.json` + structure NBT (read-only) to import old maps.
- No client mod required to play: every GUI feature has a command/chat fallback.
- Supporter gating is left to Wathe (server lock + skins). Our modes and maps are not
  supporter-gated. A development-only build flag may disable the server lock for testing;
  it must never ship in a release jar.

## 2. Phase state machine

```mermaid
stateDiagram-v2
    [*] --> IDLE
    IDLE --> COOLDOWN: ready >= threshold, an enabled map exists
    COOLDOWN --> VOTING: idle cooldown ends / skip
    COOLDOWN --> PASTING: idle cooldown ends with a single enabled map (no ballot)
    COOLDOWN --> IDLE: ready drops below the minimum
    VOTING --> VOTING: ready/quit/change vote
    VOTING --> IDLE: ready drops below the minimum / candidate lost
    VOTING --> PASTING: vote timer ends / forcestart (roster+votes frozen)
    PASTING --> WARMUP: paste + variables ok
    PASTING --> IDLE: paste failed
    WARMUP --> STARTING: warmup timer ends / skip / horn
    STARTING --> RUNNING: Wathe initialized
    STARTING --> IDLE: 5s watchdog expired
    RUNNING --> IDLE: Wathe game over / forced stop
```

- Phases are server-authoritative and synced to clients; only the round manager writes the
  phase.
- `IDLE` waits for effective readiness; once the effective ready count reaches the
  effective vote threshold (`max(2, voteMinPlayers)` raised to the smallest `minPlayers`
  in the mode pool), map services are installed, at least one map is enabled and the lobby
  is enabled, the lobby enters `COOLDOWN` for `idleCooldownSeconds` (at least 1s). The
  cooldown is the last window in which players may leave the queue; joining stays possible
  during the vote. A single enabled map has nothing to vote between: the cooldown goes
  straight to `PASTING` with that map and a mode sampled from the pool.
- `VOTING` runs for `voteSeconds`. The ballot closes into `PASTING` when the timer ends,
  `skip` is used or an op `forcestart` closes it; the ready count dropping below the vote
  minimum, a candidate map disappearing, map services being lost or a roster the mode pool
  cannot host return to `IDLE`.
- `PASTING` is synchronous and paste-only: the whole lobby play area is cleared to air, the
  previous map's entities are discarded, then the structure is pasted and the map variables
  are applied. Clearing first means a new map never inherits the previous map's blocks or
  scenery; the wipe always runs. Any failure returns to `IDLE`; success enters `WARMUP`
  for `warmupSeconds` (20s default).
  Wathe has not been started yet, so nobody holds a role. The map is pasted at the world's
  paste anchor plus its saved `pasteOffset` nudge; the editor round-trips that value, so a
  loaded map keeps its authored position. Closing the ballot freezes the roster. The map's
  scene — motion, time preset, steel-door lock — is applied at the paste, and one second
  later `WARMUP` places the roster: each arrival is resolved to the nearest column within two
  blocks that has strict air at the feet and the head and a solid block below, so a doorway,
  a window pane or any other block that only appears with the scene can never become the
  standing spot. The first resolved spot is written back as the map spawn, so Wathe's own
  placement and every respawn land where the placement verified air. The roster fills the map's
  own arrival points in a spread order: the point nearest the play-area centre first, then
  repeatedly the remaining point farthest from every point already taken, so the gaps between
  players are as even as the authored seats allow; players beyond the number of seats reuse
  them in the same order. Arrival points outside the map's play area are clamped into it, so an
  imported map with bad arrival data cannot spawn players in empty space. The ready area is
  handed to the play area only at `STARTING`, never during the warmup: Wathe reads a ready
  roster as soon as the areas match and would run its own start.
- Wathe resets every alive player that stands inside the play area while no game runs: once
  every 20 ticks it clears their inventory and moves them to the map spawn. A roster staged
  for the warmup matches that rule exactly, so `GameFunctionsResetMixin` refuses that reset
  while the round manager owns the staged roster (`WARMUP` only); `STARTING` keeps it,
  because Wathe's own initializer resets the participants with the same call.
- `WARMUP` counts down without roles; the timer, `skip` or the horn moves to `STARTING`.
  `STARTING` teleports nobody who is already where the paste put them: only a staged player
  found outside the play area (fell out, wandered off) is placed again, so the roster keeps
  its warmup position through the start and nobody is moved twice. Wathe reads exactly those
  players because the ready area answers with the play area. `STARTING` is the only path that
  calls `GameFunctions.startGame` (through the internal-start marker the start choke accepts)
  and watches Wathe for up to 5s; the ready-area swap ends when Wathe finishes
  initialization. It becomes `RUNNING` as soon as the round initializes and returns to `IDLE`
  with a chat warning if the watchdog expires.
- `RUNNING` ends on Wathe's game-stop event or a forced stop. Before returning to `IDLE`,
  every online player with a Wathe role is teleported to the overworld lobby spawn (block
  center, yaw 0, pitch 0); role-less players and spectators are left where they are. The
  queue is cleared and the next round waits for the `IDLE -> COOLDOWN` gate again.
- `forcestart [<mode>]` during `VOTING` closes the ballot and lets the normal close/paste
  path run; from `IDLE` it samples a candidate map and starts the paste path directly,
  skipping the cooldown and the vote, queueing every online player when nobody is ready and
  warning in chat below the minimum. An explicit mode overrides the mode pool for that
  round, and the pre-check uses that mode's own minimum. It refuses while the system is
  disabled, no map is available or nobody is online.
- `skip` only ends the current countdown: COOLDOWN opens the vote immediately, VOTING
  closes the ballot immediately, WARMUP starts the round immediately; every other phase is
  unchanged.
- Server restart or unexpected break: back to IDLE, queue and votes cleared, online players
  returned to the lobby.
- Clipboard/state persistence across restarts is explicitly not attempted.

## 3. Lobby and queue

- Effective readiness = explicit item ready OR standing inside Wathe's `readyArea`.
  Standing in the area also queues the player, so the lobby floor works as a ready button;
  walking out drops only that contribution.
- The ready item has two gestures. Right-clicking it queues the player for the cycle that is
  open right now and nothing more: the queue is cleared when the round ends, so the next round
  needs another click. Left-clicking toggles the every-round mode, which keeps them queued
  even after they leave the area and after every round ends, until they left-click again; the
  item's own label says "Ready (Auto Ready On)" while it is on.
- An explicit un-ready is remembered for the round it was given in: it overrides both the area
  contribution and the mode, so a player who un-readied inside the area is not dragged back in
  while that round is played. It is cleared by readying up again, by turning the every-round
  mode on, and when a round ends — the next round is filled by the mode and by the area again.
- Both gestures exist as commands too, `/wathe_utils ready` and `/wathe_utils ready mode`,
  for players without the client mod.
- Joining the queue is accepted in `IDLE`, `COOLDOWN` and `VOTING`; leaving is accepted
  only in `IDLE` and `COOLDOWN`. The queue freezes when the ballot closes, so a queued
  player cannot leave during `VOTING`; a disconnect still removes them and their ballot.
- The ready item is a custom item given on join and after every game, locked in the last
  hotbar slot: cannot be moved, dropped, or lost on death. Its name, color and model are
  rewritten only when the state changes, and the slot is synced, so vanilla clients see the
  correct state:

| State | When | Label | Color | Model |
|---|---|---|---|---|
| Ready | IDLE/COOLDOWN or VOTING, not queued | Ready | green | green check |
| Unready | IDLE/COOLDOWN, queued | Unready | red | red quit |
| Vote | VOTING, queued | Vote | white | white map |
| Round starting | PASTING/WARMUP/STARTING, not queued | Round starting | gray | gray check |
| You can't unready now | PASTING/WARMUP/STARTING, queued | You can't unready now | gray | gray quit |
| Spectate | RUNNING, role-less or eliminated or already spectating | Spectate | aqua | aqua eye |
| None | RUNNING, living participant | — | — | — |

- The models are selected with `custom_model_data` 1-6 in that order: green check, red
  quit, white map, gray check, gray quit, aqua eye. During `RUNNING` the item exists only
  for spectators (role-less players, the eliminated and players already in spectator
  mode); a living participant carries no ready item, so they cannot spectate themselves
  out of the round. The item is restored by the post-round refill.
- Right-click is contextual: not queued → queue (refused outside the open phases with "The
  queue is closed right now." in the action bar); queued → leave queue; lobby during a
  running game → enter spectator. A living participant has no item; if a stale stack
  reaches them anyway, the use is refused with "You are playing this round." in the action
  bar and no game-mode change.
- Left-click opens the vote/info panel; the panel holds an "auto ready" toggle that
  re-queues the player after every game. Enabling it during VOTING joins the current queue
  immediately. The shipped version implements the vote entry: while a ballot is open, the
  ready item's Vote state opens the vote screen, and `/vote <map>` remains the chat
  fallback.
- AFK is not handled: standing in the ready area counts fully, matching Wathe's semantics.
- Only effectively-ready players may vote. A player who stops being ready loses their
  ballot on the next tick, and a queued player who leaves in `IDLE`/`COOLDOWN` drops it.
- If the ready count drops below the vote minimum during VOTING, the vote is cancelled and
  the phase returns to IDLE. At close, a roster below the sampled mode's own minimum also
  cancels before the paste.
- Over `maxPlayers` is not enforced; the vote screen and chat warn instead.
- Disconnecting removes the player from the queue and drops their vote; if that falls below
  the threshold the vote is cancelled.

## 4. Voting

- Start: automatic after `COOLDOWN` once effective ready reaches the effective vote
  threshold — `max(2, voteMinPlayers)` raised to the smallest `minPlayers` in the mode
  pool — and at least two enabled maps are available.
- Duration: 30s default, configurable.
- Ballot: one vote per ready player, changeable until close; clicking another card (or
  sending another `/vote <map>`) replaces the ballot.
- Tally modes (config): `MOST_VOTES` (plurality, random tie-break) and `ROULETTE`
  (weighted random by vote count; uniform when nobody voted). The owner wants both.
- No abstention: unvoted roster members are assigned a uniformly random candidate at close,
  and a ROULETTE draw with no votes at all is uniform over the pool.
- The pool contains all enabled maps, optionally excluding the last N played (default 1),
  falling back to the full enabled list when that leaves nothing. Maps are no longer
  filtered by mode: the ballot opens only while at least one mode-pool entry can host the
  ready count, otherwise the lobby returns to `IDLE` without opening a vote, logged as
  "no mode can start with N ready players". At close one eligible mode is sampled for the
  round and re-checked against the roster as a safety net.
- Vote GUI (client): map cards with icon, name, author, live counts. The screen does not
  pause. Esc cannot close it until the player has cast a ballot; after that Esc closes it.
  An accepted ballot closes it — the server confirms with `VotedS2CPayload` — and it stays
  closable for the rest of the vote. The screen is offered only to effectively-ready
  players (queued or inside the ready area): the phase payload carries a per-player
  `canVote`, late joiners get it on the next per-second snapshot when no other screen is
  open, and losing readiness closes it. The phase leaving VOTING closes it.
  Chat fallback: `/vote <map>`, which still changes an existing ballot.
- Entry points: the ready item in its Vote state, the inventory's "Change vote" button
  (shown only while VOTING and voted; it closes the inventory and opens the screen), and
  the chat command.
- After close: the winning map's card is drawn in the top-right corner of the HUD with
  "Teleporting in Ns" underneath; when those 5 seconds (`RESULT_SECONDS`) run out the map is
  pasted and players are teleported. The card is HUD only, never a screen, so the player keeps
  control of the game during the wait.
- With a single enabled map there is no ballot: that map's card and the same 5 second wait
  are shown after the countdown, and the skipped vote time is added to that countdown instead
  of being dead air.

## 5. Game mode selection

- Map files carry no mode: `defaultMode` and the per-map `modes` list are gone, and old
  keys are ignored on read.
- The server config's `modePool` supplies the mode: a weighted list of
  `{mode, weight, minPlayers}`. Only entries whose `minPlayers` the ready count meets are
  eligible; the pool is sampled once per round and the sampled mode is held until the
  round ends, including the start handover.
- Default pool: murder(10, min 6) and loose_ends(1, min 2); discovery is not in the stock
  pool. The `minPlayers` values mirror Wathe's `GameMode.minPlayerCount` (Wathe 1.4.1
  reports 6 for murder); a round below the sampled mode's minimum is refused before
  pasting. Config validation drops entries that name no loaded mode, have a non-positive
  weight or a `minPlayers` below 1.
- `/wathe_utils forcestart [<mode>]` overrides the pool for that round; the pre-check uses
  the forced mode's own minimum.
- Wathe's secret-murder upgrade (`secretMurderRoundChance`, default 0.1) stays active when
  murder is selected; the chance is exposed in this mod's server config and can be set to 0.

## 6. Maps

- Physical model: one yard — the lobby play area — in the overworld. Switching maps pastes
  the selected structure onto the world's paste anchor: the structure's minimum X and Y
  land at the anchor's X and Y, and the Z centre of its `wathe:wheel` blocks lands at the
  anchor's Z (with no wheels, the middle of the structure's depth is used instead). The
  map's saved `pasteOffset` is added to the resulting origin as a per-map nudge, so a map
  keeps its authored position in the yard. The world's anchor is stored in the
  `wathe_utils:paste_anchor` CCA component and set with `/wathe_utils paste-anchor`.
- The lobby is fixed and never overwritten by map variables. Lobby geometry (play area,
  spawn, Wathe's own spectator spawn, offset) is snapshotted to
  `config/wathe_utils-lobby-snapshot.json` when the first map is staged and restored when
  the map is unstaged—at round end, by `/wathe_utils unstage`, and at shutdown—so an
  autosave can never persist the arena as the lobby. The snapshot holds variables only.
  Every paste first clears the whole lobby play area, so a round shows only the staged map
  and none of the scenery or the previous map. `/wathe_utils lobby-stock` is the only
  manual way back to the stock Harpy Express geometry.
- Storage: one NBT file per map at `data/<ns>/wathe_utils/maps/<id>.nbt`, format 3. It
  contains `format`, `meta` (name, author, iconBorderColor, textColor, fallbackColor, icon
  bytes, background bytes, blurhash, and the static/legacy flags only imported or stock
  files carry), `variables` (coordinates relative to the structure's minimum corner; the
  `pasteOffset` int[3] is a manual nudge added to the anchor-derived paste origin. The
  editor writes the draft's value when saving and reads it back with Load, so a map keeps
  its authored nudge; files without the key read it as zero. It also carries `mapEffect`
  and the additive `steelDoorsLocked`, which older files simply lack and read as open. Its
  required `spectator` point is not authored: the saver writes the primary
  arrival's position, yaw and pitch there so the file stays valid while in-game spectator
  placement uses Wathe's own spectator spawn), the vanilla structure tag, an `items`
  compound with the four role lists
  `all`/`civ`/`vigi`/`killer` (at most five stacks each), and a top-level `rooms` string
  list. The file carries no mode: `defaultMode` and `modes` were removed, and old keys are
  ignored on read. Files under 5MB are written raw; larger files are gzip streams (a
  `compression` field records which). Format-1 files still load, but their flat `items`
  list is deliberately dropped rather than migrated; format-2 files load with `color` read
  as `iconBorderColor` and default text/fallback colors, an empty background and an empty
  blurhash.
- Items are role-scoped: `all` is given to every participant, while `civ`, `vigi` and
  `killer` are added for that role. Each list is capped at five non-empty stacks.
- Rooms are map metadata only: a sorted, de-duplicated list of non-empty Wathe door key
  names (`DoorBlockEntity.getKeyName()`); no door positions or counts are stored.
- Enabled state lives in the server config (`enabledMaps`), not in map files; every new map
  starts disabled and needs an explicit `/wathe_utils map enable <id>`. An empty
  `enabledMaps` defaults to the map the mod ships, `wathe:harpy_express`
  (`src/main/resources/data/wathe/wathe_utils/maps/harpy_express.nbt`), so a fresh install can
  start a round without any authoring.
- Applying a map writes absolute `playArea`, `spawnPos`, time and weather, sets
  `playAreaOffset` to zero because teleporting is ours, and (with `steelDoorsLocked`, still
  maps only) jams the doors inside the pasted bounds. It never writes `spectatorSpawnPos`: Wathe's own
  spectator spawn, set from the lobby value, survives the whole round. The map's play area is
  always its selection box, so the two cannot disagree. Time is one of three presets — Day
  6000, Sunset 12800, Night 18000 — snapped on read (anything at or below 0, legacy `-1`
  included, is Day; other values pick the nearest preset, ties to the earlier one);
  applying it sets both the world time and Wathe's train sky
  (`TrainWorldComponent.TimeOfDay` = DAY / SUNDOWN / NIGHT), and the lobby reset returns
  both to Day. The warmup is always staged in daylight, whatever the map presets, so
  players load into a lit arena; the map's own preset takes over when the round starts,
  applied again after Wathe initializes because the effect sets the clock itself. The paste
  origin is the world's
  paste anchor plus `variables.pasteOffset`: structure minimum X and Y map to the anchor's
  X and Y, and the `wathe:wheel` Z centre (or the middle of the depth when there are no
  wheels) maps to the anchor's Z. The anchor is stored per world in the `wathe_utils:paste_anchor` CCA
  component and set with `/wathe_utils paste-anchor`; when unset it derives from the lobby
  play area as its minimum X, one block above its minimum Y, and its Z centre. A paste is
  refused while that area is unknown.
- Save block writes into `<world>/datapacks/...` and prompts `/reload`; it never reloads
  automatically unless explicitly enabled.
- Coordinates are stored relative to the selection's minimum corner; paste translates them
  to the paste origin (anchor plus `pasteOffset`).
- `variables.mapEffect` is the map's motion: `wathe:generic` keeps the train still, a
  Harpy Express effect runs it (the client slides the scenery, and `TrainDoorBlock` locks
  steel doors while the train speed is non-zero). The effect belongs to the round and is
  applied only when it starts: the warmup just stages the roster, so no fog, snow, sky or
  motion appears before the round. The steel doors keep whatever state the paste gave them
  while players board, and the scene's door rule is applied once Wathe really starts the
  round; wood and glass doors (`SmallDoorBlock`, which shares the same
  door block entity) are never jammed. The mod answers Wathe's `AllowPlayerOpenLockedDoor`
  event so players can open the train's doors only once the round is really running, and
  `variables.steelDoorsLocked` jams the steel doors of a still map. Whether a steel door
  opens is decided by Wathe's `TrainDoorBlock`, which does not consult the jam at all: a
  still train opens the door outright, and only a moving train asks the door event. The mod
  therefore answers that event (refusing while the scene wants its doors shut) and adds a
  mixin on `TrainDoorBlock.onUse` for the still case, since the event is never reached
  there; creative mode still opens the door. The editor exposes both
  as cycle buttons on the Map tab, next to the time preset: motion (still / train) and doors
  (open / locked).
- `static: true` maps are already built in the world: no structure, no paste, only
  variables. Only imported and stock files carry the flag; the editor never offers a
  toggle and always captures a structure, so a map saved from the editor is a normal pasted
  map. Static maps can be voted in but are excluded from the random pool by default.
- Vanilla `StructureTemplate` is the paste engine (block entities and entities included).
- The stage biome is fixed; maps control time, weather and the Wathe MapEffect only. The
  editor states this limitation when saving.
- Map visuals: the editor uploads a 1:1 icon (256x256 PNG, <=256 KiB) and a 4:3
  background (512x384 PNG, <=512 KiB), both embedded in the map file; the legacy icon
  resource path is resolved into bytes once on load and then dropped from the UI. The
  client computes a 4x4 blurhash of the cropped background and stores it with the map.
  `iconBorderColor` (accent), `textColor` and `fallbackColor` drive the vote cards; the
  tally payload carries them plus the blurhash and a content hash, and image bytes are
  fetched lazily per map with a memory/disk cache.
- Modded blocks: the existing yoshiExpress maps reference `charta`, `supplementaries`,
  `handcrafted`, `ratatouille`, `moonlight` and `mcwholidays` in addition to `wathe` and
  `minecraft`. Saving records the required namespaces/mod ids in the map file. Loading
  marks such a map unavailable when a required mod is absent, and pasting refuses to run
  with a log line listing the missing blocks, instead of silently turning them into air.
- M1 acceptance uses `sunset_express`, whose palette is only `wathe`, `minecraft` and
  `ratatouille`, so it can be verified in the dev runtime. The other two maps need the
  decorative mods installed in `run/mods` before they can be verified.

## 7. Map editor

- The wand must be bound to a map editor block before it does anything. Binding lives in
  the wand's item component (`wathe_utils:binding`: dimension id + block position), so it
  persists across restarts and relogs. Right-clicking a map editor block with an unbound
  wand binds it; `/wathe_utils bind [<x> <y> <z>]` and `/wathe_utils unbind` are the chat
  fallback and the only way to rebind to a different block. An unbound wand passes clicks
  through to vanilla, and a bound wand whose block is gone refuses to act and asks for a
  rebind.
- Two-point selection with the bound editor wand: left-click corner A, right-click corner B,
  air selection via raycast (default 64 blocks); `/wathe_utils pos1|pos2` accepts explicit
  coordinates and writes to the same block entity. Sneak-right-click cycles the wand
  between selection and arrival modes; arrival mode's left-click records an arrival point
  (several allowed). Corners and arrival points are persisted in the map editor block
  entity, not per player; no spectator point is authored. Wireframe box, size and block
  count preview.
- Save block GUI is one 340×224 screen with four tabs (Map, Rooms, Items, Look) and a Save
  row that stays visible at the bottom on every tab, holding `Save map`, `Load…` and
  `Paste`:
  - Map: id (slug, collision suffix), name, author, the time preset (Day 6000 / Sunset
    12800 / Night 18000 as a cycle button), the recommended player-range slider, and the
    motion (still / train) and doors (open / locked) selectors, plus the arrival count
    readout and the play-area hint (the play area is the wand selection).
  - Rooms: the map's sorted door key list shown as two columns of six rows with wheel
    scrolling, each row with Remove, a text field plus Add (trim, reject empty and
    case-sensitive duplicates), Clear all, and Scan.
  - Items: four role lists of exactly five slots (`all`, `civ`, `vigi`, `killer`) plus the
    author's real main inventory and hotbar. Slots use normal container drag/drop,
    stacking, swapping and shift-click; every change writes through to the block entity
    immediately. A "Copy held item" button fills the first empty role slot.
  - Look: icon and background upload, the three card colours, blurhash status and the live
    vote/roulette previews.
- `Load…` reads the map named by the id box from the loaded pool (run `/reload` after
  adding a file) into the draft: metadata, variables (time preset, weather, `mapEffect`,
  `steelDoorsLocked`, player limits, role item lists, rooms, `pasteOffset`), the selection
  corners from the file's play area through the map's paste origin, and the arrival
  points. Empty fields in the file clear the matching draft fields, so Load then Save
  reproduces the original file, and the id box takes the loaded id. A dirty draft asks for
  confirmation (discard and load, or cancel). Loading never touches the world and never
  pastes a structure.
- `Paste` requires a successful Load and refuses a file without a structure. The first
  click closes the editor, arms the paste and outlines the footprint in green; reopening
  the editor and pressing `Paste` again clears that footprint and pastes the loaded
  structure with its minimum corner one block east of the editor block at the same height,
  so the editor block always sits outside the region it clears. That offset is
  fixed, never cumulative. Blocks and non-hostile entities are placed, the draft's
  selection corners and arrivals move with the structure, and every other draft field
  stays untouched. A
  `Cancel` button disarms the preview, which has no timeout and is not tied to the round
  phase. It does not apply map variables or touch the round's staging state, and is
  refused when the editor block itself sits inside the footprint.
- `Load` places the draft the same way: the selection and arrivals are put around the
  editor block, not around the round's paste anchor, because the editor is a free-form
  tool and its map need not be in the yard.
- The Items tab is creative+op only like the rest of the editor, and its slots are hidden
  and non-interactive on the other tabs.
- Rooms are recorded from the world, not designed by hand only: Scan walks the map's
  selection — the same two corners the bound wand edits — loads those chunks (up to 1024
  chunks; larger areas are refused), collects Wathe `DoorBlockEntity.getKeyName()` values,
  and merges them into the list. When the selection is unset the player is told to set the
  wand corners; the client reports when the merged list is empty. The chat fallback
  `/wathe_utils scankeys` prints the same names.
- Every selection corner and arrival point change goes straight into the bound block
  entity; only the wand mode is kept per player in memory. Closing the screen
  (Esc) writes the current metadata, the four role lists and the room list to the block
  entity as a draft; it never writes a map file. Save is the only path that validates and
  writes the datapack file, and a successful save closes the screen.
- Strict validation before saving: non-empty selection, every arrival point inside the
  selection, and a player limit. No spectator point is validated or required. The play
  area is the selection, so there is no separate area to validate. Failures list every
  problem and block the save.
- "Paste now" test button, only outside a game.
- Saving requires creative mode. New maps are written as disabled; an op enables them with
  `/wathe_utils map enable <id>`. Disabled maps can still be started explicitly by an op.
- Saving is rate-limited (1/s per player) and the total map count is capped by config.
- Size is recommended at 128×128×128 and ≤ 2,000,000 blocks, but not enforced: oversized
  saves only warn. A paste slower than 200ms logs a warning.

## 8. Paste and reset

- The paste happens after the vote closes and before players are teleported: clear the
  whole lobby play area to air, discard non-player entities in the stage, paste the
  structure, apply variables, then teleport.
- The paste origin is the world's paste anchor plus the map's `pasteOffset`; arrivals,
  spawn and play area are applied from that same origin.
- Every round re-pastes, including consecutive rounds on the same map.
- Wathe's `resetTemplateArea`/`resetPasteOffset` reset path is neutralized.
- Entities restored from the structure exclude players and living mobs.
- Paste failure cancels the round and reports to admins.
- The stage chunks are force-loaded while pasting; the paste only starts once the whole
  region is loaded.
- Warmup is safe: no damage, no drops, no PvP; a player below the play area is teleported
  back to the arrival point. Wathe's out-of-bounds elimination only runs after the start.
- Train speed belongs to Wathe: the map effect sets it when the round starts, and Wathe's
  own configuration decides how fast it runs. The round manager picks the effect variant
  that matches the light the round plays in, because Wathe ships a day, sundown and night
  variant of each sky effect, and only stops the train when a round ends, so the lobby never
  inherits a moving scene. Earlier builds forced the speed to zero because the Harpy Express
  motion filled the arrival cell and suffocated whoever stood there; that override is gone.
- The light a round plays in is chosen at the start: a loose ends round is always at
  sundown, a discovery round at noon, and every other mode keeps the map's own preset. The
  choice survives Wathe's initialization, which applies the effect's sky of its own.
- Lobby Residents are excluded from the base initializer's forced-spectator loop, from the
  play-area limiter, from the out-of-bounds kill and from the finalize reset loop, so a
  running game never touches them; they keep the pre-game feel (slow walk, restricted
  inventory, the round timer) and count as eliminated for the win conditions.
- `/reload` is allowed at any time; a map disappearing mid-vote cancels the vote.

## 9. Spectators and lobby residents

- Spectators open the Wathe-style limited screen by pressing E (client mixin); while a round
  runs that screen carries a "Return to lobby" button next to the list of living players.
- Vanilla clients use `/wathe_utils lobby` (`/lobby` as an optional alias).
- Returning to the lobby puts the player in adventure mode at the lobby spawn and closes any
  screen they had open. A living participant of a running round is refused: they are in the
  game, not in the lobby. Joining while no round is starting also gives a clean lobby
  inventory, so whatever was carried out of an earlier round does not come back. The separate
  Lobby Resident marker described below is still open — nothing yet exempts a returned player
  from Wathe's roleless-spectator handling.
- Wathe's "roleless player during a running game becomes a spectator" loop must skip Lobby
  Residents; otherwise they are converted back on the next tick.
- Lobby Residents play the lobby normally: chat, jump, perspective, drop, inventory, F3.
  They cannot attack or affect the running game.
- A Lobby Resident can re-enter spectating through the ready item.
- Dead players stay spectators by default; returning to the lobby is opt-in.

## 10. Client features

- HUD during lobby/vote: ready count vs minimum, phase and countdown, current/next map with
  icon, own vote (highlighted when unvoted). During the round the "Game Running: N Alive" line
  sits just below Wathe's top-centre round timer and is drawn for every viewer — the
  role-less, the eliminated and lobby residents — and suppressed only for a living
  participant, i.e. a rostered player holding a role who is neither eliminated nor in
  spectator mode. The map result is a card in the top-right corner with a teleport countdown,
  never a screen, so the player keeps control. Position/scale from the existing client config.
- Global render distance override: replaces `WatheClient.getLockedRenderDistance()` with a
  configurable 2–32 value; Wathe's ultra-performance mode remains a one-key 2-chunk option.
- Unlocks exactly one Wathe-locked vanilla option: the `ambient` sound category slider.
  `gamma`, subtitles, clouds, auto-jump and the other sound categories stay locked.
- Spectator feature: list all living killers' shop balances (server pushes a small snapshot
  to spectators; entity tracking alone is not reliable enough). Toggleable server-side.
- Lobby restrictions bypass is configurable (master switch + per-item where reasonable).

## 11. Server features

- Lithium compatibility: targeted mixin so only player-vs-player collision falls back to
  vanilla while Lithium's other optimizations stay. `compileOnly` dependency, runtime
  detection, default on, configurable off.
- Simple Voice Chat: during ACTIVE, living players cannot create/join/hide groups and are
  removed from existing ones; dead/spectating players join a server-created spectator group
  on death and leave it on return to lobby or re-spectate. Players who are not taking part
  in the round (spectators, Lobby Residents) may use groups freely, and op level >= 2 is
  exempt from both the SVC restriction and the inventory limits. Configurable.
- Inventory limits: at most `drinkLimit` drinks and `foodLimit` foods (default 1/1).
  Explicit id/tag whitelist; item with `UseAction.DRINK` counts as drink, `EAT` as food.
  Default whitelist: the five Wathe cocktails as drinks, empty food list.
  Enforcement at platter taking, ground pickup, and container transfers.
- Supporter lock untouched.

## 12. Configuration

- `config/wathe_utils-client.json`: MidnightLib, GUI, client-only.
- `config/wathe_utils-server.json`: plain JSON, `/wathe_utils reload`, editable in-game by an
  op through a snapshot → edit → submit GUI (server validates and writes).
- Every feature has a master toggle; map-level overrides exist for gameplay values
  (limits, environment, role item lists, MapEffect, bounds), not for client look.
- Server-only: SVC, Lithium, inventory limits, vote timings, mode pool, lobby geometry.
- Client-only: HUD position/scale, render distance, ambient unlock, spectator screen keys.

## 13. Commands

- Admin (`op level 2`, configurable):
  `/wathe_utils forcestart [<mode>]|stop|skip|map <id>|map enable <id>|map disable <id>|map toggle <id>|map list|reload|config|editor [open]|stage|bind [<x> <y> <z>]|unbind|pos1|pos2|anchor arrival|scankeys`
- `/wathe_utils lobby-area <from> <to>` (op 2) stores the lobby's play area and
  `/wathe_utils lobby-spawn` (op 2, player) stores the lobby spawn; both write the lobby
  snapshot (`config/wathe_utils-lobby-snapshot.json`). `/wathe_utils lobby-stock` (op 2)
  restores the shipped Harpy Express geometry instead: play area
  `(-140,118,-550.5)..(230,200,-520.5)`, offset `(963,121,-175)`, spawn `(-872.5,0,-323)`
  yaw 90, spectator `(-68,133,-535.5)` yaw -90 pitch 15, all read from the stock world's
  `wathe:mapvariables`. Needed once when a world's original lobby geometry was lost to an
  autosave taken while a map was staged.
- `/wathe_utils map list` prints one row per map with a clickable `[ON]`/`[OFF]` token;
  clicking it runs `/wathe_utils map toggle <id>`, which flips the state, saves the config
  and prints the refreshed row, so toggling never needs the id typed out.
- `/wathe_utils editor open` (op 2, creative) opens the editor screen for a map editor
  block within 8 blocks: the raycast target first, then the nearest block. It is the
  chat/script counterpart of sneak-right-clicking the block with the wand.
- `/wathe_utils bind [<x> <y> <z>]` / `unbind` (op 2, player, wand in either hand) binds
  the wand to the looked-at map editor block (or the given position, which must hold a map
  editor block entity) and clears the binding again. It is the fallback and the only way to
  rebind the wand to a different block.
- `/wathe_utils anchor arrival` (op 2, creative) applies the bound wand's arrival action at
  the looked-at block, storing the point one block above it. There is no spectator anchor to
  set: Wathe supplies its own spectator spawn.
- `/wathe_utils scankeys` (op 2, creative) prints the distinct Wathe door key names in the
  selection of the player's bound map editor, reading loaded chunks only; it is the chat
  fallback for the editor's Rooms tab scan.
- Player: `/vote <map>` and `/lobby` are registered both at the command root and under
  `/wathe_utils`. They are the chat fallbacks for the vote screen and for returning to the
  lobby; `/vote` requires the player to be effectively ready (queued or inside the ready
  area) and a vote to be open and answers every refusal with an action-bar message, while
  `/lobby` teleports to the configured lobby spawn facing west (yaw 90).
- `/wathe:start` is rejected while this system is active; `/wathe:stop` and settings
  commands still work.
- Admin overrides: `map <id>` locks the next round to that map and skips voting;
  `forcestart [<mode>]` from VOTING closes the open ballot, and from IDLE samples a
  candidate map and starts the paste path immediately even below the threshold (with every
  online player when nobody is ready, plus a chat warning below the minimum). An explicit
  mode overrides the mode pool for that round, and the below-minimum pre-check uses that
  mode's own minimum; it refuses while the system is disabled, no map is available or
  nobody is online. `stop` stops a running Wathe game through Wathe, abandons a cooldown,
  vote or warmup, clears the queue and returns to IDLE; `skip` ends only the current
  countdown — COOLDOWN opens the vote immediately, VOTING closes the ballot immediately,
  WARMUP starts the round immediately — and is a no-op in IDLE, PASTING, STARTING and
  RUNNING, answering with "There is no cooldown, vote or warmup countdown to skip."
- Horn: IDLE → start the pre-vote cooldown, VOTING → close vote, WARMUP → skip countdown,
  otherwise no-op; the existing op check is preserved.

## 14. Integration points (mixins and hooks)

| Target | Purpose |
|---|---|
| `GameFunctions.getReadyPlayerList` / `startGame` count | use the queue snapshot |
| `GameFunctions.startGame` entry | single choke point: reject/route unauthorized starts |
| `GameWorldComponent.serverTick` roleless loop | exempt Lobby Residents |
| `GameFunctions.baseInitialize` non-participant loop | do not force Lobby Residents into spectator / spectator spawn |
| `GameFunctions.finalizeGame` reset loop | skip Lobby Residents: no ending screen, no inventory clear |
| `GameWorldComponent.serverTick` idle reset | suspend during VOTING/PASTING/WARMUP |
| Wathe reset path (`tryResetTrain` / `queueMapReset`) | neutralize |
| `WatheClient.getLockedRenderDistance` | configurable render distance |
| Wathe client restriction mixins | restore normal behavior for Lobby Residents |
| `MinecraftClient` inventory key | spectator screen on E |
| Lithium entity collision path | player-vs-player vanilla fallback |
| `HornBlock.onUse` (or startGame choke) | phase actions |

All of these target Wathe internals, not its API; Wathe updates require a retest.

## 15. Milestones

1. Maps: file format, kitty import, paste/reset, editor wand + save block + validation.
   Acceptance: the three yoshiExpress maps are re-saved with the new editor; after
   `/reload` they appear in the pool, one is selected, and a full round runs through
   paste → teleport → start → end → re-paste. `/wathe_utils map <id>` + `forcestart` may
   stand in for the vote during M1.
2. Queue/ready item, phase state machine, voting + roulette HUD.
3. Spectator screen, return to lobby, Lobby Resident, spectator voice group.
4. Client QoL (render distance, ambient unlock, killer balances), server config GUI.
5. Lithium, inventory limits, release polish.

## 16. Open questions

- Warmup safety: what happens if a player walks off the map or takes damage before the game
  starts (proposed: no damage, teleport back to the arrival point; out-of-bounds elimination
  only after start).
- Exact look of the vote screen and result HUD.
- Ship `LICENSE` (LGPL-3.0) and a `NOTICE` about Wathe's ARR status.

## 17. Upstream Wathe issues this mod can cover

Checked against `doctor4t/Wathe` open issues on 2026-11-22:

| Issue | Covered by |
|---|---|
| #126 more than one food/drink on custom maps | inventory limits |
| #129 Lithium collision boxes | Lithium compat mixin |
| #145 shooting from beyond the grave | in-round alive check before gun payloads |
| #140 disconnect inventory exploit | inventory restore on rejoin |
| #133 swapping gamemode mid-round breaks rendering | mode changes only outside a round |
| #131 low performance mode hides entities | configurable render distance instead of hard 2 chunks |
| #123 another gamemode during STARTING switches modes | single start choke point |
| #77 spectators see more / lobby F5 | spectator screen and lobby residents |
| #66 stuck in spectator | `/wathe_utils lobby` |
| #142 rooms per map configurable | map variables |

## 18. Backlog after M1 (owner request, 2026-11-22)

- Custom knife skins: per-item skin selection beyond Wathe's built-in supporter skins,
  stored as a data component plus a resource-pack model override; needs research into
  `KnifeItem`'s existing skin handling before designing.
- Custom stab kill sounds: per knife (or per skin) sound event played on a successful stab,
  with a default fallback to `wathe:item.knife.stab`.
- Dead body compatibility with CPM (Custom Player Models) and Figura: Wathe's
  `PlayerBodyEntity` should render the victim's custom model instead of the vanilla player
  model when either mod is present; requires inspecting both mods' renderer APIs and
  deciding whether a soft compat module or a renderer hook is enough.
- Noelle's Roles compat: the chameleon role's invisibility does not work for players using
  Figura avatars; the fix likely lives in how invisibility is applied versus how Figura
  overrides the player renderer.
- Role chance calculation: improve the distribution algorithm itself (not just expose the
  numbers). Wathe exposes `killerDividend`, `vigilanteDividend` and `enableWeights`; read
  `MurderGameMode` and the role selector to find the degenerate cases (small lobbies,
  addon roles, uneven dividers) and replace the calculation with one that is predictable
  and configurable, including addon roles where possible.
- Role probability display: show the effective distribution for the current lobby ("your
  chance of being killer / vigilante / civilian / each addon role"), driven by the same
  improved calculation. Likely a command plus an optional HUD panel; only shown in the
  lobby before a round starts, never during or after one.
- Modded Harpy standalone game mode: the mode already exists, provided by `harpymodloader`.
  Our job is compatibility: do not intercept or double-register it, and allow admins to
  start it outside the vote flow (review that mod's registration and `GameFunctions.startGame`
  call path).

## 19. M1 as shipped (2026-11-22)

Commands, all using the shared `/wathe_utils` root registered through Fabric's
`CommandRegistrationCallback` so they survive a vanilla `/reload`:

- `/wathe_utils stage` — records the executing player's block position as the configured
  stage origin (overworld only). Historical: rounds now paste at the world's paste anchor
  plus the map's `pasteOffset`, so this value only feeds the `stageOrigin` config field and
  no longer decides where a map lands.
- `/wathe_utils paste <id>` — pastes and applies variables outside a round; disabled maps
  paste too. Refused while the lobby play area is unknown.
- `/wathe_utils lobby-area <from> <to>`, `/wathe_utils lobby-spawn`,
  `/wathe_utils lobby-stock` — store the lobby's play area/spawn or restore the shipped
  Harpy Express geometry (play area `-140,118,-550.5..230,200,-520.5`, offset
  `963,121,-175`, spawn `-872.5,0,-323`, spectator `-68,133,-535.5`), all persisted in the
  lobby snapshot.
- `/wathe_utils map save|enable|disable|list` — the map id argument is an
  `IdentifierArgumentType`; an unqualified id resolves in the configured map namespace.
- `/wathe_utils bind [<x> <y> <z>]` / `unbind` — op 2, player only, wand in either hand;
  binds the wand to the looked-at map editor block (or the given position) and clears it.
  Right-clicking a map editor block with an unbound wand is the ordinary first bind; the
  commands are the fallback and the only rebind path.
- `/wathe_utils scankeys` — op 2 and creative only; prints the sorted, unique Wathe door
  key names inside the selection of the player's bound map editor, reading loaded chunks
  only. This is the chat fallback for the Rooms tab scan.
- `/wathe_utils editor open` — op 2 and creative; opens the editor for a map editor block
  within 8 blocks (raycast target first, then the nearest block), so a script can drive the
  screen without a right-click.
- `/wathe_utils anchor arrival` — op 2 and creative; applies the bound wand's arrival action
  at the looked-at block, one block above it.
- `/wathe_utils reload` — reloads the server config and rescans the pool.

Paste behavior: structures are placed with `StructurePlacementData.setIgnoreEntities(true)`
and entities are restored from the raw NBT, skipping players and mobs. Hanging entities get
their `TileX/TileY/TileZ` rebased to the pasted location, because vanilla's entity spawn path
does not translate them. Re-pasting keeps the footprint loaded and runs in milliseconds once
the chunks are present. While one of our maps is staged, `GameWorldComponentMixin` cancels
Wathe's `queueMapReset`: resets belong to the stage manager (a re-paste), and Wathe's train
clone would otherwise retry "Clone positions not loaded" every tick in any world without its
train.

Round start: participants are placed at `MapVariables.arrival` from
`GameEvents.ON_FINISH_INITIALIZE`, which fires inside `initializeGame` after roles are
assigned and before the same tick's play-area enforcement. No `startGame` mixin is used in M1.
Wathe's own `/wathe:start <mode> <effect> <minutes>` sets the mode and effect but does not
activate a round on its own: the ready/queue flow that feeds `GameFunctions` is part of the
M2 lobby and voting system, which does not exist yet. The M1 round acceptance therefore used
the Carpet fake-player flow; editor-phase acceptance does not depend on a live round.

Editor screen: one 420×224 tabbed `HandledScreen` with four 80px tabs
(Map/Rooms/Items/Look). The Map tab has text fields for id, name and author, a Time cycle
button (Day 6000 / Sunset 12800 / Night 18000), motion (still/train) and doors
(open/locked) cycle buttons, the two-handle recommended-player-range slider, the arrival
count readout and the play-area hint. The Rooms tab shows the sorted door-key list as two
columns of six rows with wheel scrolling and a per-row Remove button, a text field with
Add (trim; reject empty and case-sensitive duplicates), Clear all, and Scan; overflow is
reported as a count line, not a truncated list. Scan uses the map's selection, loads those
chunks (capped at 1024), collects Wathe `DoorBlockEntity` key names, merges unique names,
writes them to the block entity and replies with the updated list; the client shows "No
keyed doors found in the selection." for an empty result. The Items tab has four role columns of five slots each (`all`, `civ`, `vigi`,
`killer`) plus the author's real 9x3 main inventory and hotbar; the shift-click hint wraps
in the left column beside the slot grid and the status sits right of the inventory so no
text overlaps a slot. Vanilla drag/drop, stacking, swapping and shift-click are enabled, every slot
change lands in the block entity immediately, and a "Copy held item" button fills the first
empty role slot. The Look tab holds the map's appearance: icon preview (1:1) and background
preview (4:3) with Choose buttons, a PNG path field as the dialog fallback, three colour
rows (Text, Border, Fallback) with a swatch and hex field each, a blurhash status line, and
two live previews (vote card and roulette card) rendered by `MapCardRenderer`. Choosing an
image opens the crop screen: drag pans, the wheel zooms around the cursor, Reset/Confirm/
Cancel, and Confirm bilinearly resamples the visible crop to 256×256 or 512×384, encodes
PNG, computes the 4×4 blurhash for backgrounds, and sends `upload_map_image`; images are
cached client-side by map id and content hash (memory and `config/wathe_utils/cache`) and
fetched on demand through `map_visuals_request`. The item slots are hidden and non-interactive on the other tabs. Ctrl+1..4
switch tabs without a pointer. The Save button is always visible at the bottom and is the
only path that validates and writes the datapack file; a successful save closes the
screen. Esc or any other close sends the current metadata, the four role lists and the room
list to the block entity as a draft without writing a file; the draft is accepted with op
level 2, creative mode, the same world and within 8 blocks, and deliberately does not
require the screen handler to still be open because the close packet can overtake it.
Selection corners and arrivals are not part of the draft: the wand writes them into the
block entity live, so the screen only displays them. On save the block entity's first
arrival becomes the primary arrival and is omitted from the extra arrival list; the map
file's required spectator point is written as a copy of that primary arrival rather than
authored separately. Every field and button has a tooltip; the wand's tooltip shows its binding (or
`Unbound - right-click a map editor block to bind`) and current mode, and the map editor
item also carries one. There is no icon capture and no weather field; the map effect and
doors lock are cycle buttons on the Map tab. Icon paths are resource-pack assets; an empty
path stores a map without an icon, and the mod ships no per-map icons. On save, the arrival
is nudged upward to the first two-block space inside the selection (both the feet and head
blocks must be collision-free), and a point with no such space rejects the save.

Map files are format 3. `items` is a compound of the four role lists (maximum five stacks
each), and `rooms` is a top-level sorted, de-duplicated string list. Loading a format-1
file still works, but its flat item list is dropped rather than migrated; only format-2
and format-3 files read the role lists and rooms.

Map visuals travel in two lanes: the once-per-second tally entry carries the three colors,
the blurhash and a 16-hex content hash (tiny), while `wathe_utils:map_visuals_request` /
`wathe_utils:map_visuals` exchange the icon and background bytes on demand (4 requests per
player per second). Uploads use `wathe_utils:upload_map_image` with the same op-level-2 and
creative checks as the rest of the editor; the server verifies the PNG dimensions before
storing and rejects oversize files.

Wand modes: with the wand bound, left-click applies the current mode — it sets corner A or
adds an arrival point on top of the clicked block (clicking that same block again removes
it). Right-click in selection mode sets corner B. Sneak-right-click cycles only selection
and arrival modes; no spectator point is collected or authored. The first recorded arrival
is the map's primary arrival and every extra anchor is stored beside it;
`MapVariables.spawnPoints` always lists the primary first, so `RoundGlue` and the warmup
staging spread participants over the primary and every extra anchor round-robin. Validation
requires every effective anchor inside the selection, and the saver writes the primary as
`arrival` plus only the extra anchors as `arrivals`.
Corners and arrivals are stored in the bound block entity, so they travel with the map
rather than with the player; only the mode is per player. While a bound wand is
held, the client draws the selection box and both corner markers from a small
server-to-client selection payload. The wand's item tooltip shows the binding or
`Unbound - right-click a map editor block to bind`, plus the current mode
(`AnchorsS2CPayload` carries it, refreshed on every cycle and anchor change) and that
mode's click actions; save validation checks the same effective arrival points the saver
writes, so wand-collected anchors alone are enough.

`/wathe_utils status` (op 2) reports Wathe's game phase, role count, ready players, and the
staged map; it exists so console-driven tests and admin checks do not need a client.

## 20. M2 as shipped (2026-11-23)

**Phase machine.** `RoundManager` is a singleton driven by the server tick and is the only
writer of the phase; clients mirror it from the phase payload. The transitions are:

- `IDLE` → `COOLDOWN` once effective ready reaches the effective vote threshold: `max(2,
  voteMinPlayers)` raised to the smallest `minPlayers` in the mode pool, with at least two
  maps enabled, map services installed and the lobby enabled (the map pool still applies
  the last-played exclusion, falling back to every enabled map). With two ready players
  and a pool whose smallest minimum is six the lobby therefore stays in `IDLE` instead of
  opening a vote that must cancel. `COOLDOWN` lasts `max(1, idleCooldownSeconds)` and is
  the last window to leave the queue; joining is still accepted during the vote.
- `COOLDOWN` → `VOTING` when the timer ends or `skip` is used, after re-validating map
  services, the map count and the candidate pool; the same effective threshold is
  re-checked, and a ready count below it returns to `IDLE` without clearing participants.
  Opening the ballot also requires a mode-pool entry that the ready count meets; otherwise
  the lobby returns to `IDLE` with "no mode can start with N ready players".
- `VOTING` → `IDLE` when the ready count drops below the minimum, a candidate map
  disappears or map services are lost; otherwise the timer (or `forcestart`) freezes the
  roster and enters `PASTING`.
- `PASTING` is synchronous and paste-only: paste into the yard, apply variables and clear
  non-player entities in one tick, with no Wathe start. Any failure returns to `IDLE`;
  success enters `WARMUP` for `warmupSeconds` with no roles assigned. `WARMUP` teleports the
  frozen roster onto the map's arrival points, swaps the ready area to the play area and
  stages the arena only: the map effect (motion, fog, snow, sky and the steel-door lock) is
  not applied yet.
- `WARMUP` counts down and becomes `STARTING`; `skip` ends it early and `STARTING` teleports
  nobody — the roster is already on the map and the ready-area swap makes Wathe read it.
  `STARTING` runs the effect and, once Wathe initializes, applies the light chosen for the
  mode (sundown for loose ends, noon for discovery, the map preset otherwise) and the scene's
  steel-door rule, and is the only path that calls
  `GameFunctions.startGame` (with the internal-start
  marker) and arms a 5s watchdog; the ready area is restored when Wathe finishes
  initialization (`ON_FINISH_INITIALIZE`). It becomes `RUNNING` on the first tick where
  Wathe's status is no longer INACTIVE or roles exist, and returns to `IDLE` with a chat
  warning if the watchdog expires; abandoning `WARMUP` or `STARTING` returns the frozen
  roster to the lobby spawn.
- `RUNNING` → `IDLE` on Wathe's game-stop event or a forced stop, always with cleared
  participants. Before `IDLE`, every player on the round's roster, standing inside the play
  area or still holding a Wathe role is teleported to the overworld lobby spawn at block
  center facing west (yaw 90), matching `/lobby`; that set is needed because Wathe clears the
  roles as it stops. Those players are marked as lobby residents so Wathe's own
  `finalizeGame` reset loop, which runs right after and would otherwise send everybody to the
  map spawn, skips them; the marks are dropped when that loop has run. Lobby bystanders and
  unrelated spectators are untouched. `RUNNING` also mirrors the phase once per second so the
  alive count reaches clients.

Timings and limits are read from the server config at each decision, so
`/wathe_utils reload` applies without a restart: `voteSeconds` (30 s, minimum 1),
`warmupSeconds` (20 s), `idleCooldownSeconds` (10 s), `voteMinPlayers` (5, never below 2),
`queueMaxPlayers` (12, advisory — over-capacity only warns), `voteTallyMode`
(`MOST_VOTES` or `ROULETTE`), `excludeLastPlayedMaps` (1), `enabledMaps` and `modePool`.
A server restart or stop resets the manager to `IDLE` and clears the queue, ballots and
last-played history.

**Effective readiness.** A player is effectively ready when they explicitly joined the
queue or stand inside Wathe's `readyArea` in the overworld. Leaving the area removes only
the area contribution; the item flag persists. `join` is accepted in `IDLE`, `COOLDOWN`
and `VOTING`, so a ready item used mid-round cannot queue anyone; `leave` is accepted only
in `IDLE` and `COOLDOWN` and clears the queue flag, the explicit ready flag and the
player's ballot. A ready count that falls below the minimum during `VOTING` cancels the
vote. Disconnecting removes the player from the queue and from the ballots with the
disconnecting player excluded from the count; a count that then falls below the minimum
cancels the vote. Only effectively ready players can vote, and a player who stops being
ready has their ballot pruned on the next tick.

**Vote rules.** The ballot stays open for `voteSeconds`; each ready player has one ballot
and may change it until close. At close the roster is frozen and every participant without
a ballot receives a uniformly random candidate, so there is no abstention. `MOST_VOTES`
picks the plurality and breaks ties uniformly at random; `ROULETTE` draws a candidate with
probability proportional to its vote count and draws uniformly when nobody voted. The pool
is every enabled map minus the last `excludeLastPlayedMaps` played maps, falling back to
the full enabled list when that leaves nothing; maps are no longer filtered by mode, and
the ballot is gated by the smallest mode-pool minimum instead. At close one mode-pool
entry that the roster meets is sampled and re-checked as the round's mode. The draft's
separate "random map" entry is
not shipped. Every accepted ballot is confirmed to the voter with `VotedS2CPayload`
(`wathe_utils:voted`, one map id) for both the screen and `/vote`, including a change; the
client closes the vote screen on it and treats itself as voted. The winner's card is
mirrored to clients before the paste, which starts the result scroll immediately.

**Force start, stop and skip.** `forcestart [<mode>]` during `VOTING` closes the ballot
and lets the normal close/paste path run. From `IDLE` it samples a map from the same
candidate pool, queues every online player when nobody is ready, warns in chat when the
count is below the minimum and starts the paste path directly. An explicit mode replaces
the pool sample for that round, and the pre-check uses that mode's own `minPlayerCount`.
It refuses while the system is disabled, no map is available or nobody is online. `stop`
stops a running Wathe game through `GameFunctions.stopGame`, abandons a cooldown, vote or
warmup, clears the queue and returns to `IDLE`. `skip` ends only the current countdown:
`COOLDOWN` opens the vote immediately, `VOTING` closes the ballot immediately, `WARMUP`
starts the round immediately, and it is a no-op in `IDLE`, `PASTING`, `STARTING` and
`RUNNING`.

**Vote screen and result scroll.** `VoteScreen` is a dark, non-pausing overlay with one
card per candidate showing name, author and live tally in a responsive grid. Clicking a
card sends a ballot; the server echoes the new tallies and rejects ballots from players
who are not ready. The screen cannot be closed while the player has not voted: Esc is
swallowed until the server confirms a ballot with `VotedS2CPayload`, which closes the
screen and leaves it closable afterwards; the phase leaving VOTING also closes it. It
opens only for effectively-ready players (a per-player `canVote` in the phase payload),
for late joiners on the next per-second phase snapshot when no other screen is open, and
losing readiness closes it, so a player outside the ready area is never trapped behind an
unclosable screen. Each card is drawn by `MapCardRenderer.drawVoteCard` from the entry's
accent, text and fallback colors over its blurhash, with the 48px icon and the background
resolved through `MapVisualsCache`; the open payload requests every candidate's images once
per id and hash, so a card upgrades from blurhash (or the fallback color) to the real
images as they arrive, and the card whose id matches the accepted ballot takes the accent
border.
`/vote <map>` still casts and changes a ballot. While VOTING and voted, the inventory
screen shows a "Change vote" button that closes the inventory and reopens the screen.
After close, `RouletteScreen` is a transparent HUD on the right edge: a vertical strip of
4:3 `drawRouletteCard` tiles (blurhash or the cached background, a white name strip whose
text scales down to fit, 2px accent borders on the framed card) scrolls downward past a
fixed selection frame at the vertical centre, tinted with the framed card's accent. For the
announced duration it spins over shuffled candidates (~70%), decelerates to a fake stop
(~200ms), then eases the winner into the frame and holds; the winner's background is
requested lazily and fades in, other cards keep their blurhash. No title, no input lock,
no early close.

**Client HUD.** Once a client has received at least one phase snapshot, it cancels
Wathe's `LobbyPlayersRenderer.renderHud` and draws the lobby lines itself at Wathe's
geometry, translated to the screen center at y=6. Line 1 at y=0 reads "Players Ready: %ss /
%ss" (effective ready count / online player count) and, during `RUNNING`, "Game Running:
%ss Alive" (the payload's alive count) with no second line. The `RUNNING` line is drawn for
every viewer and suppressed only for a living participant: a client on the round's roster
(phase snapshot) that holds a Wathe role, is not eliminated and is not in spectator mode.
Everyone else — the role-less, the eliminated and lobby residents — sees the count. Line 2
at y=10 depends on the
phase: "Waiting for players (%ss / %ss)" only while `IDLE` is below `minPlayers`, "Starting
in %ss" in `COOLDOWN`, "Voting ends in %ss" in `VOTING` (or the green "Teleporting in %ss"
once the winner card is up), "Loading map..." in `PASTING` (the same teleport countdown when
a result exists), "Game starts in %ss" in `WARMUP`, "Game starting" in `STARTING`, and
nothing in `RUNNING`. Line 1 is white, countdown lines teal and the waiting line gray; all text is
centered. While Wathe's game is not running, the cancelled renderer's credits block is
redrawn unchanged at the bottom of the screen. The phase payload carries `phase`,
`secondsLeft`, `ready`, `queued`, `maxPlayers`, `minPlayers`, `alive` and `mapId`;
`minPlayers` is the effective vote threshold (so the `IDLE` waiting line shows the count
that will actually open a vote) and `alive` counts role-holding, non-eliminated online
players.

**Ready item.** `wathe_utils:ready_item` (stack size 1) is granted to every player. The
server keeps hotbar slot 8 holding exactly one copy on every tick, on join and after
`ON_FINISH_FINALIZE`: copies elsewhere in the inventory are removed, a missing slot is
refilled, and the name, color and `custom_model_data` are rewritten only when the state
changes. The single exception is a living participant of a running round (Wathe role
present, not eliminated, not in spectator mode): every copy is removed from the inventory
without being stashed and the slot is left empty, so the item and its spectate action
cannot be used mid-round; the refill path runs again on `ON_FINISH_FINALIZE` (and on the
next tick once the phase has left `RUNNING`), restoring the item in its lobby state. Six
states are selected by phase and queue membership, and a living participant of `RUNNING`
holds no item at all:

| State | When | Label | Color | Model (`custom_model_data`) |
|---|---|---|---|---|
| Ready | IDLE/COOLDOWN not queued; VOTING not queued | Ready | green | green check (1) |
| Unready | IDLE/COOLDOWN queued | Unready | red | red quit (2) |
| Vote | VOTING queued | Vote | white | white map (3) |
| Round starting | PASTING/WARMUP/STARTING not queued | Round starting | gray | gray check (4) |
| You can't unready now | PASTING/WARMUP/STARTING queued | You can't unready now | gray | gray quit (5) |
| Spectate | RUNNING, spectator | Spectate | aqua | aqua eye (6) |
| None | RUNNING, living participant | — | — | — |

Right-click is contextual on the server. During `RUNNING` it puts a spectator-side holder
into spectator mode and teleports them to Wathe's own spectator spawn in the overworld
(`MapVariablesWorldComponent.getSpectatorSpawnPos`, never written by map application), with
an action-bar error when that spawn is unset; a living participant has no item,
and a stale stack is refused with an action-bar hint instead of changing their game mode.
While queued it leaves the queue with
"Left the queue."; otherwise it joins the queue and reports the result in the action bar,
answering "The queue is closed right now." during the closed phases. The use always reports
success, so the hand animation plays and the click never interacts with a block.
Right-click opens the vote screen while a ballot is open (the Vote state); the broader
vote/info panel is not implemented.

**Round start choke.** The map is pasted into the lobby yard and has its variables applied
in `PASTING`, before the warmup; `RoundManager.startWatheRound` is the only legitimate
Wathe start. Closing the ballot freezes the roster, and `WARMUP` places it on the map:
arrivals first (clamped into the map's play area, two blocks apart when several share one
anchor), then the scene (motion, time preset, steel-door lock). `startWatheRound` teleports
nobody.
Wathe's own minimum check and its participant filter count only players physically inside
the ready area, so for the handover the ready area is replaced by the map's play area (same
public component setters the map variables use) and restored from the saved value in
`ON_FINISH_INITIALIZE` — the participant filter runs about three seconds after `startGame`
returns, so restoring any earlier would drop the whole roster. A server shutdown inside the
window restores it at `SERVER_STOPPING`, before the world saves. It then sets `STARTING`,
calls `GameFunctions.startGame` with the round's sampled or forced mode, the map's effect
and the configured round length (the mode's own default when unset) while the
internal-start marker is set, and watches for initialization. A mixin on
`GameFunctions.startGame` cancels every call the manager did not authorize, so a command,
block or another mod cannot bypass the cooldown, vote, paste and warmup sequence. A start
that fails or times out returns the frozen roster to the lobby spawn.
`ON_FINISH_FINALIZE` refreshes the ready item after a game.

**Known gaps.** The ready item's right-click opens only the vote screen; the broader
vote/info panel with the auto-ready toggle is not implemented. The vote screen auto-opens
only when the client has no other screen open.

