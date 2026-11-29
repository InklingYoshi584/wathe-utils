# Map editor

The editor turns a selection in the world into a map file. No external program, no restart,
no hand-written NBT: you select, record where players stand, fill in the card, and save.

## Getting the tools

```mcfunction
/wathe_utils editor        # editor wand + map editor block
```

Both are given in creative mode; the command needs permission level 2. The wand selects the
corners and records anchors, the block holds the draft that you edit and save. One block is one
draft — two blocks are two independent maps in progress.

If several editor blocks are nearby and you want the wand to write into a specific one:

```mcfunction
/wathe_utils bind            # bind the wand to the block you look at
/wathe_utils unbind
```

## Selecting and anchoring

```mcfunction
/wathe_utils pos1 [pos]     # first corner (no argument: the block you look at)
/wathe_utils pos2 [pos]     # second corner
/wathe_utils anchor arrival # anchor where you stand
```

- The selection box **is** the play area; its minimum corner is the paste origin. A 40×20×40
  selection becomes a 40×20×40 structure with the play area starting at its minimum corner.
- `anchor arrival` stores the block you look at, raised one block so a player stands on top
  of it. Only the position is stored: the facing written to the file is the facing of whoever
  presses Save, and applies to every arrival point of that map.
- Record as many arrivals as you like; the first is the primary arrival, the rest become extra
  spawn points. When more players share an anchor than the play area can spread them, the
  spread happens inside the play area, not outside it.
- An anchor must be **inside** the selection. Saving refuses one that is not, because every
  anchor becomes a spawn point and an outside anchor spawns players off the map.
- `/wathe_utils scankeys` lists the Wathe door keys in the selection; the list is saved as the
  map's room metadata and drives the door-key rooms on the train.

## The editor screen

Right-click the map editor block, or `/wathe_utils editor open` while looking at it (within
8 blocks), to open the screen. It has three tabs:

| Tab | Fields |
| --- | --- |
| Map | id, name, author, mode, motion (still/train), doors (open/locked), time preset, min/max players, weather |
| Look | icon and background upload with a crop step, border colour, text colour, fallback colour |
| Items | four starting-inventory lists — All, Civ, Vigi, Killer, five slots each — edited with normal drag and drop |

The draft lives in the block, so closing the screen loses nothing and another player opening
the same block sees the same draft.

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
| `items` | one inventory list per role: civilian, vigilante, killer |
| `rooms` | door-key room ids from `/wathe_utils scankeys` |

The spectator point in the file mirrors the primary arrival. The editor no longer authors a
separate spectator spawn because Wathe's own spectator spawn is used in game; the field has to
exist for the format to stay valid.

### Where the file goes

```
<world>/datapacks/wathe_utils_generated/
    pack.mcmeta
    data/<mapNamespace>/wathe_utils/maps/<id>.nbt
```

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
touches the world. Saving that draft again reproduces the same file, including a map's stored
paste offset, so a round trip is lossless.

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
| the map pastes into the lobby | you saved in the overworld but staged the map elsewhere; check `/wathe_utils status` for `pasteAnchor` and the stage origin |
| the map is missing from the ballot | it is saved but disabled: `/wathe_utils map list` shows `[OFF]` |
| players spawn at the world origin | the map has no arrival point, typically an imported map; record one in the editor and save |
