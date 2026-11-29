# Map editor

The editor is an in-game tool: no external program, no restart, no manual NBT.

## Getting the tools

```mcfunction
/wathe_utils editor        # editor wand + map editor block
```

Both require creative mode. The wand selects corners and adds anchors; the block is the draft
that you edit and save.

## Selecting and anchoring

```mcfunction
/wathe_utils pos1 [pos]    # first corner (no argument: the block you look at)
/wathe_utils pos2 [pos]    # second corner
/wathe_utils anchor arrival
```

- The selection box **is** the play area; its minimum corner is the paste origin.
- Aim at the block the player should stand on and run `anchor arrival`: the anchor is stored
  one block above it, with your current yaw and pitch.
- Add as many arrivals as you like. When several players share one anchor they are spread
  inside the play area instead of stacking.
- `/wathe_utils scankeys` lists the Wathe door keys found in the selection, which becomes the
  map's room metadata.

## The editor screen

Right-click the map editor block (or `/wathe_utils editor open` while looking at it) to open
the editor. It has tabs for the map's identity, its look and its contents:

- **Map tab** — id, name, author, mode, motion (still/train), doors (open/locked), time preset.
- **Look tab** — icon and background upload with a crop step, border colour, fallback colour.
  "Choose icon" opens a file dialog (or takes a typed path; `~` is expanded).
- **Items tab** — the role-scoped starting inventories, edited with normal drag and drop.

Saving writes the map into the generated datapack and prompts `/reload`; the map appears in
`/wathe_utils map list` immediately after the reload.

## Uploading art

| Kind | Output size | Notes |
| --- | --- | --- |
| Icon | 256×256 | Cropped square, shown on vote cards |
| Background | 512×384 | Cropped 4:3, shown behind the card; downsampled for the blurhash preview |

Pick any PNG — a screenshot works. The crop screen shows the whole image with zoom and pan;
the preview is drawn with sharp pixels so you can frame the subject.

## Command equivalents

Everything the screen does has a command, for scripted or headless work:

```mcfunction
/wathe_utils map save <id> <name>
/wathe_utils map enable|disable|toggle <id>
/wathe_utils bind [pos] / /wathe_utils unbind
```

`bind` links the wand to an editor block when several are nearby.

## Limits

- The map format stores at most five non-empty stacks per role list.
- Uploads are capped at 512 KiB for a background and 256 KiB for an icon after cropping;
  the source image may be much larger.
- Renaming an id does not move the file: save again under the new id.
