# Map editor

The editor turns a selection in the world into a map file. No external program, no restart,
no hand-written NBT: you select, record where players stand, fill in the card, and save.

- [Getting the tools](#getting-the-tools)
- [The editor wand](#the-editor-wand) — bind, the two modes, arrival toggles, dangling bindings
- [Selecting and anchoring from commands](#selecting-and-anchoring-from-commands)
- [The editor screen](#the-editor-screen) — one table per tab
- [Saving a map](#saving-a-map) — checks, file contents, where it goes, where it pastes
- [Loading a saved map back into the draft](#loading-a-saved-map-back-into-the-draft)
- [Uploading art](#uploading-art)
- [Commands](#commands)
- [Limits](#limits) and [common mistakes](#common-mistakes)

## Getting the tools

```mcfunction
/wathe_utils editor        # editor wand + map editor block
```

Both are given in creative mode; the command needs permission level 2. They are also in the
creative tab **Wathe Utils**, so nothing has to be typed. The wand selects corners and records
anchors, the block holds the draft you edit and save. One block is one draft — two blocks are
two independent maps in progress.

## The editor wand

The wand (`wathe_utils:editor_wand`) does nothing until it is bound to an editor block. The
binding lives on the wand itself, as a dimension and a position, so a bound wand keeps writing
into **that** block even while you stand at another one.

| Action | Unbound | Bound, selection mode | Bound, arrival mode |
| --- | --- | --- | --- |
| Right-click a map editor block | binds the wand to it; later clicks open its screen | passes through: the block's screen opens | passes through: the block's screen opens |
| Right-click any other block | vanilla | sets corner **B** | says to left-click instead |
| Right-click in the air | `Bind the wand to a map editor block first` | raycasts up to 64 blocks and sets corner **B** | says to left-click instead |
| Left-click a block | vanilla mining | sets corner **A**; the block is not broken | adds or removes an arrival point on **top** of the clicked block |
| Sneak + right-click (block or air) | nothing | switches to arrival mode | switches to selection mode |

Details that follow from the code:

- **Two modes share one wand.** Selection is the default and the only mode that moves corners;
  arrival mode only toggles arrival points. Sneaking cycles them and the action bar names the
  new one (`Wand mode: arrival points (3) - left-click to apply`). The mode is per player and in
  memory: reconnecting starts you in selection mode.
- **Left-click is intercepted only while the wand is bound.** An unbound wand leaves mining
  alone, so a stray click cannot move a corner.
- **Arrival points are toggles.** Left-clicking a block whose top is already an arrival removes
  it, and chat says how many are left. Holding the button does not stack points: a repeat attack
  within two ticks of the previous one counts as the same click.
- **An arrival is stored one block above the clicked block**, so a player teleported there stands
  on the top face. Aim at the floor block, not the air above it.
- **A bound wand passes right-clicks on editor blocks**, so the block always opens its screen
  instead of losing a corner.
- **A dangling binding is recoverable.** If the bound block is gone, in another dimension or in
  an unloaded chunk, every click reports
  `Bound editor block is gone - /wathe_utils bind to rebind` (at most once every five seconds per
  player); `/wathe_utils bind` on a new block fixes it.
- **The tooltip is the state.** Hovering the wand shows `Unbound - right-click a map editor block
  to bind`, or `Bound to sunset @ 120 64 -300`. The id comes from the block, so it reads
  `unnamed` while the draft has no id.
- **The overlay belongs to the wand.** Corners and markers are drawn only for the holder; nobody
  else sees your selection. It is re-sent after a rebind, a join and a world change.

## Selecting and anchoring from commands

```mcfunction
/wathe_utils pos1 [pos]     # first corner (no argument: your own position)
/wathe_utils pos2 [pos]     # second corner
/wathe_utils anchor arrival # arrival one block above the block you look at
```

These write through the same binding: they act on the block the wand is bound to, so an unbound
wand means the commands change nothing (`Corner A set:` with an empty selection is that case).
`anchor arrival` is the chat form of the arrival left-click and needs creative mode.

- The selection box **is** the play area. Its minimum corner is the coordinate origin the file
  stores everything relative to; where the build lands in the world is a different origin — see
  [Where the paste lands](#where-the-paste-lands).
- Anchors store only the position. The facing written to the file is the facing of whoever
  presses Save, and applies to every arrival point of that map.
- Record as many arrivals as you like; the first is the primary arrival, the rest become extra
  spawn points. When more players share an anchor than the play area can spread them, the
  spread happens inside the play area, not outside it.
- An anchor must be **inside** the selection. Saving refuses one that is not, because every
  anchor becomes a spawn point and an outside anchor spawns players off the map.
- `/wathe_utils scankeys` lists the Wathe door keys in the selection; the list is saved as the
  map's room metadata. Nothing in the game applies it to the train yet, so treat it as a record of
  which keys the map uses.

## The editor screen

Right-click the map editor block, or `/wathe_utils editor open` while looking at it (within
8 blocks), to open the screen. It has four tabs — **Map**, **Rooms**, **Items**, **Look** — and a
row of buttons under them: *Save map*, *Load…*, *Paste*, and *Cancel paste* while a paste is
armed.

The draft lives in the block, so closing the screen loses nothing and another player opening
the same block sees the same draft.

![The editor's Map tab, with the four tabs above the fields](images/editor-map-tab.png)

### Map tab

| Field | Values | What it does |
| --- | --- | --- |
| Id | a file name, no `/` | The map's id and file name, `<mapNamespace>:<id>`. Lowercase letters, digits, `_`, `-`, `.`; a trailing `.nbt` is stripped. Saving with an id that already exists replaces that file. |
| Name | free text | Shown in `/wathe_utils map list`, the vote cards and the winner card. Blank falls back to the id. |
| Author | free text | Shown on the cards. Blank falls back to your player name at save time. |
| Time | Day / Sunset / Night | The time of day the round runs at: ticks 6000, 12800, 18000. Written to the world at the start; the mode can override it (loose ends always runs at sundown, discovery at noon). |
| Players | a min–max range, 1…24 | Recorded in the file as the map's recommended range. **It is not enforced**: the vote threshold comes from `voteMinPlayers` and the mode pool's minimums, and the queue cap is `queueMaxPlayers`. 24 means "24 or more". |
| Motion | Static (still) / Dynamic (train) | Switches the map effect: `wathe:generic` keeps the train still, the Harpy Express effect runs it. A running train moves the scenery and the steel doors behave like a train's. |
| Doors | Open / Locked | Only meaningful for a steel door: **Locked** jams every steel door in the map for the whole round, **Open** leaves them usable (a lockpick opens a jammed door either way). Wooden and glass doors are never jammed. |

Under the fields the tab shows a read-only line: the arrival count and whether both corners are
set. Those come from the wand, which owns the actual points.

### Rooms tab

| Control | What it does |
| --- | --- |
| Key field + **Add** | Adds a Wathe door key name to this map's room list. Leading and trailing spaces are removed. |
| **Scan** | Finds the Wathe doors inside the wand selection and merges their keys into the list. |
| **Clear all** | Empties the list. |
| **Remove** (per row) | Drops one key. Twelve rows fit at a time, two columns of six; more than that scrolls with the mouse wheel and a line under the list says how many there are. |

Rooms are wathe_utils metadata: the keys are saved with the map and are what `/wathe_utils
scankeys` prints. Nothing reads them at round time, so they record which door keys a map uses
rather than changing the round.

### Items tab

Four lists — **All**, **Civ**, **Vigi**, **Killer** — five slots each, edited with normal drag
and drop; **Copy held** drops your held item into the first free slot of the selected list.

They are written to the map file, but **nothing hands them out in game yet**: the round gives a
player the mode's own kit and never reads these lists. Treat the tab as authoring for later.

### Look tab

| Field | Values | What it does |
| --- | --- | --- |
| Icon | **Choose icon**, or a PNG path typed in the path box | Cropped square to 256×256, capped at 256 KiB. Shown on the vote card and the winner card. |
| Background | **Choose background** | Cropped to 4:3 and stored at 512×384, capped at 512 KiB. Drawn behind the card; a blurhash preview is generated from it. |
| Path box | a PNG path, `~` expanded | The fallback when the native file dialog is unavailable; also works as a shortcut with a Choose button. |
| Text color | `#RRGGBB` | Name, author and vote color on the cards. |
| Icon border color | `#RRGGBB` | Accent border of the icon and of the selected card. |
| Fallback color | `#RRGGBB` | Card background when the map has no background image. |

The right side of the tab previews both cards live — the roulette card and the vote card — so a
colour or crop that reads badly is visible before saving.

### The bottom row

| Button | What it does |
| --- | --- |
| **Save map** | Validates the draft and writes the file (see [Saving a map](#saving-a-map)). |
| **Load…** | Fills the draft from the map named in the Id box; asks first when the draft has unsaved changes. |
| **Paste** | Arms a structure paste of the loaded map at the editor block, then asks you to reopen the editor to confirm. There is no paste of an unsaved draft. |
| **Cancel paste** | Disarms it. Only visible while a paste is armed. |

## Saving a map

Saving writes one NBT file into a datapack the mod generates inside the world folder. There is
no export step and no separate pack to install.

### Before you press save

| Requirement | Why |
| --- | --- |
| Creative mode | the save is an authoring action, not a player one |
| Overworld | the stage and the paste origin are overworld coordinates |
| Both corners set | the selection is the structure and the play area |
| At least one arrival inside the selection | it is where players are placed |
| A map id | it becomes the file name and the map id |
| Every chunk of the selection loaded | the structure is copied from loaded chunks |
| No second save within one second | per-player save cooldown |

The play area is recorded relative to the selection's minimum corner, and the arrival points are
recorded relative to the same corner, so the file does not depend on where in the world you
built the map.

### Checks the save runs

Validation reads the block, not the player, and returns every problem at once:

- `Select both corners with the editor wand first.` — no selection.
- `The selection is empty.` — corners in the same block.
- `Record an arrival point.` — no anchor.
- `Arrival point must be inside the selection.` — an anchor outside the box.
- `Minimum players must be at least 1.` / `Maximum players must be at least the minimum.`
- `Set a map id.` / `Map id must be a single file name without '/'` /
  `Map id may only contain lowercase letters, digits, '_', '-' and '.'.`
- `Maps can only be saved in the overworld.`
- `Some chunks in the selection are not loaded; move closer or load them first.`
- `The arrival point has no free space above it.` — the saver walks up to eight blocks from the
  **primary** anchor looking for two collision-free blocks (a player is 1.8 blocks tall) and
  stops at the top of the selection. Extra arrivals are written as recorded, so a bad extra
  anchor is not caught: place them on solid ground with two free blocks above.
- `Saving requires creative mode.` / `Wait a moment before saving again.`

### What the file contains

| Part | Contents |
| --- | --- |
| `structure` | the selection as a vanilla structure template; air is written as structure void, so the paste does not carve holes in the lobby |
| `meta` | name, author, icon PNG bytes, background bytes, blurhash preview, border/text/fallback colours |
| `variables` | arrival point with yaw and pitch, extra arrivals, play area relative to the corner, map effect, time of day, weather, min/max players, steel-door flag, paste offset |
| `items` | four inventory lists: all, civilian, vigilante, killer |
| `rooms` | door-key room ids from `/wathe_utils scankeys` |

The spectator point in the file mirrors the primary arrival. The editor no longer authors a
separate spectator spawn because Wathe's own spectator spawn is used in game; the field has to
exist for the format to stay valid.

### Where the paste lands

The file's coordinates are relative to the selection's minimum corner, but the paste does not put
that corner at the world's origin. The world origin is computed from the **paste anchor**:

- The anchor is `/wathe_utils paste-anchor <pos>` if it was recorded with the component;
  otherwise it is one block above the lobby play area's floor at the play area's Z centre.
- A structure's minimum X and Y land at the anchor's X and Y. Its Z is aligned by the map's wheel
  centre (or half its depth when it has no `wathe:wheel` blocks), so a train sits on the same track
  regardless of how deep the selection was.
- The map's stored `pasteOffset` is added on top of that, which is how a map keeps an authored
  nudge between saves.
- A **static** map (no structure) skips the anchor entirely and uses the lobby play area's minimum
  corner plus the offset.

Adding an anchor is the only world-geometry decision you make for a map; the play area it belongs
to comes from the lobby world.

### Where the file goes

```
<world>/datapacks/wathe_utils_generated/
    pack.mcmeta
    data/<mapNamespace>/wathe_utils/maps/<id>.nbt
```

The two `wathe_utils` levels are not a typo: the first is the namespace (`mapNamespace`), the second
is the fixed folder the mod scans.

- `pack.mcmeta` is written once, with the running game's data pack format.
- `<mapNamespace>` is `mapNamespace` from the server config (`wathe_utils` by default), so a map
  saved as `sunset` becomes `wathe_utils:sunset`.
- A trailing `.nbt` in the id you type is removed; the saver adds the extension.
- `pack.mcmeta` and the folder are created on the first save. The generated pack is enabled
  automatically, so a fresh world needs no manual data pack step.

### After saving

| Config | What happens |
| --- | --- |
| `reloadOnSave: true` | the data packs reload immediately; the map is in `/wathe_utils map list` right away |
| `reloadOnSave: false` (default) | the chat line tells you to run `/reload`; the map appears after it |

The chat line always shows the path it wrote, relative to the world folder, so you can back the
file up or copy it to another server:

```
Saved map sunset to datapacks/wathe_utils_generated/data/wathe_utils/wathe_utils/maps/sunset.nbt. Run /reload to load it.
```

Saving again under the same id replaces that file, without asking. To keep both, change the id
before saving — nothing suggests a new one for you. Renaming an id does not rename the old
file: save under the new id and delete the old file.

### Loading a saved map back into the draft

Type the map id into the Map tab's id box and press **Load**. There is no list to pick from: the
id you typed is the map that loads. If the draft differs from the last saved, loaded or opened
state, a confirmation screen asks first — loading overwrites your unsaved editor input, and that
is the only thing it can lose.

Loading copies the file into the block: selection corners, anchors, play area, items, colours,
icon and background, restored into world coordinates through the map's paste origin. It never
touches the world. Saving that draft again preserves what you authored plus the map's stored
paste offset — but the facing is taken from whoever saves, and the primary arrival is snapped
upward if its headroom is blocked, so the file is equivalent rather than byte-identical.

## Uploading art

| Kind | Output size | Cap after cropping |
| --- | --- | --- |
| Icon | 256×256 | 256 KiB |
| Background | 512×384 | 512 KiB |

Pick any PNG — a screenshot works. The crop screen shows the whole image with zoom and pan and
draws the preview with sharp pixels so you can frame the subject. The source image may be much
larger than the cap; only the cropped result is stored, and the crop screen refuses one that
would exceed it.

The background also gets a blurhash preview, which is what the vote card shows before the image
arrives.

## Commands

Everything the screen does has a command, for scripted or headless work:

```mcfunction
/wathe_utils map save <id> <name>       # save the current draft
/wathe_utils map list                   # every loaded map, ON/OFF, clickable to toggle
/wathe_utils map enable|disable|toggle <id>
/wathe_utils bind [pos] / unbind
/wathe_utils editor open
```

`/wathe_utils map save` uses command defaults instead of the screen's fields: arrival at the
first recorded anchor (or where you stand), players 2–12, the generic map effect, and the
current time and weather. Use the screen when you want to choose those.

`/wathe_utils map list` prints one row per loaded map:

```
- wathe_utils:sunset | Sunset Express | [ON]
```

Clicking the row toggles the map in the pool and prints the refreshed row. `enable`, `disable`
and `toggle` write `enabledMaps` in the server config immediately, so the choice survives a
restart without editing JSON.

## Limits

- Five non-empty stacks per list, four lists (All, Civ, Vigi, Killer): 20 stacks per map.
- The item lists are **authored and saved but not handed out yet**: the round does not give a
  player the All or role list, so a map's starting inventory has no effect in game. Keep using
  the mode's own kit until this is implemented.
- One map is one file; there is no map folder or multi-part map.
- Imports from old kittyWathe datapacks (`data/kittywathe/maps/*.json`) are read-only and keep
  the `kittywathe:` namespace; saving one gives you a normal map file you own.
- A broken map file is logged and skipped, so one bad file cannot empty the pool.

## Common mistakes

| Symptom | Cause |
| --- | --- |
| `Some chunks in the selection are not loaded` | the box reaches past your render/simulation distance; stand closer or load the chunks |
| `The arrival point has no free space above it` | the anchor is inside a block, or the ceiling is right above it; record the anchor one block higher or lower the headroom requirement by moving the map |
| the map pastes somewhere unexpected | the anchor is not where you think; check `pasteAnchor=` in `/wathe_utils status` (explicit anchor, else the lobby play area's floor centre) |
| the map is missing from the ballot | it is saved but disabled: `/wathe_utils map list` shows `[OFF]` |
| players spawn at the world origin | the map has no arrival point, typically an imported map; record one in the editor and save |
