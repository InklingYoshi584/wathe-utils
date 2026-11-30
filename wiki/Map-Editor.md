# Making a map

The map editor lets you build a map in the world and save it as a file the server can load. You do
not need any other program, and you do not have to restart anything.

- [Getting the tools](#getting-the-tools)
- [The wand](#the-wand)
- [The four tabs](#the-four-tabs)
- [Saving](#saving)
- [Where the map ends up in the world](#where-the-map-ends-up-in-the-world)
- [Loading a map back in](#loading-a-map-back-in)
- [Pictures for the vote cards](#pictures-for-the-vote-cards)
- [Commands](#commands)
- [Things to watch out for](#things-to-watch-out-for)

## Getting the tools

Run `/wathe_utils editor` while you are an operator. You get two things: a wand and a map editor
block. You can also find them in the creative inventory under **Wathe Utils**.

You need creative mode to use them. One block holds one map you are working on — place two blocks
if you want to work on two maps at once.

## The wand

The wand does nothing until you bind it. Right-click an editor block with it once; from then on
the wand writes into that block, and right-clicking editor blocks opens their screen as normal.

![The editor screen with the four tabs](images/editor-map-tab.png)

| What you do | What happens |
| --- | --- |
| Right-click an editor block with an unbound wand | binds the wand to that block |
| Left-click a block | sets the first corner (or adds an arrival point, see below) |
| Right-click a block | sets the second corner |
| Right-click the air | sets the second corner on whatever you are looking at, up to 64 blocks away |
| Sneak and right-click | switches between picking corners and placing arrival points |
| Left-click in arrival mode | adds an arrival point, or removes it if it is already there |

A few details you only find out by using it:

- The wand has two modes, and a message tells you which one you are in. Reconnecting puts you back
  in corner mode.
- Left-click only works as a tool while the wand is bound; otherwise you mine like normal.
- An arrival point goes on **top** of the block you click — aim at the floor, not the air above it.
- Holding the button does not stack arrival points; you have to click again for another.
- If the block the wand points at is gone, broken or in another world, the wand says so and you
  bind it again to a new block.
- The outline you see belongs to you. Nobody else sees your corners or arrival points.

## Picking the area and where players stand

The corners you pick are the map: that box is the area players can walk in and everything inside
it is copied.

- Pick two corners of the box.
- Switch to arrival mode and left-click the floor where players should appear. Do it more than
  once if you want several spawn spots; players are spread between them.
- Arrival points have to be inside the box. A point outside would put players off the map, so the
  editor refuses to save.
- `/wathe_utils anchor arrival` does the same from chat, using the block you are looking at.

## The four tabs

### Map

![The Map tab](images/editor-map-tab.png)

| Field | What it is for |
| --- | --- |
| Id | the name of the file and the map's internal name. Lowercase letters, numbers, `_`, `-` and `.` only; no slashes. |
| Name | what players see on the vote card. Leave it empty and the id is used. |
| Author | who made it, shown on the card. Leave it empty and your player name is used. |
| Time | Day, Sunset or Night. Some game modes ignore it: loose ends is always at sunset, discovery always at noon. |
| Players | a suggested player range, saved with the map. It is not shown anywhere and does not affect anything yet; the vote uses the server settings. |
| Motion | Static keeps the train standing. Dynamic runs it, with the scenery moving past. |
| Doors | Locked jams the steel doors for the whole round. Open leaves them usable; a lockpick opens either. |

### Rooms

![The Rooms tab](images/editor-rooms-tab.png)

This tab keeps a list of door key names the map uses. Type a name and press Add, or press Scan to
look for doors inside your selected area and add their keys. Nothing in the game uses this list
yet — it is a note stored with the map.

### Items

![The Items tab](images/editor-items-tab.png)

Four columns of five slots: All, Civ, Vigi, Killer. Drag items in, or press **Copy held** to put
what you are holding into the first free slot. Like the rooms list, this is stored with the map and
not handed out to players yet, so the game mode's own items are what people actually get.

### Look

![The Look tab](images/editor-look-tab.png)

This is the picture on the vote card. Choose an icon (square, 256×256) and a background (512×384);
both are cropped in game from any PNG. The background gives the card its blurred colour preview
before the real picture loads.

The colours are three `#RRGGBB` values: the text colour on the card, the border around the icon,
and the colour behind the card when there is no background picture. The two cards on the right
update as you type, so you can see what players will see.

## Saving

Press **Save map** when the corners, the arrival points and the card look right.

Before it saves, the editor checks a few things:

- you are in creative mode and in the overworld,
- both corners are set and the box is not empty,
- there is at least one arrival point, and all of them are inside the box,
- the id is filled in and has only allowed characters,
- the area's chunks are loaded, so move closer if it complains,
- the block under the first arrival point has room for a player (it walks up to eight blocks to
  find two empty ones).

If something is wrong, it lists every problem at once instead of stopping at the first.

What gets saved: the blocks you selected, where players appear, the area, the time and weather,
the doors setting, the card picture and colours, the item lists and the room names. Air inside the
box is ignored, so the map does not punch holes in the lobby when it is pasted.

The map is written into a folder inside your world:

```
<world>/datapacks/wathe_utils_generated/
    pack.mcmeta
    data/wathe_utils/wathe_utils/maps/<id>.nbt
```

The first `wathe_utils` is your `mapNamespace` setting and the second one is always the same, so
the doubled name is normal. The mod switches this folder on by itself; nothing to install.

After saving, the game tells you the file path. If `reloadOnSave` is on, the map is ready
immediately; otherwise run `/reload`. Either way a new map starts **off** — enable it with
`/wathe_utils map list` and the ON button, or `/wathe_utils map enable <id>`.

Saving again with the same id replaces the file without asking. If you want to keep both versions,
change the id before you save.

## Where the map ends up in the world

The map's own coordinates are relative to the corner of your selection, so where it appears depends
on the server's paste anchor, not on where you built it.

- The anchor is `/wathe_utils paste-anchor <pos>` if someone set one; otherwise it is a block above
  the lobby floor, in the middle of the lobby.
- The map lines up with the anchor on two axes, and on the third it is centred on the map's wheels,
  so trains land on the same track every time.
- A nudge saved with the map (its "paste offset") is added on top, which is how a map keeps a small
  adjustment between saves.

You only have to care about this if maps appear in the wrong place; `/wathe_utils status` shows the
anchor it will use.

## Loading a map back in

Type the id into the Id box and press **Load…**. There is no list — the id you typed is what loads.
If you have unsaved changes in the editor, it asks first, because loading replaces what is in the
block.

Everything comes back: corners, arrival points, the area, the card, the pictures, the item lists
and the saved nudge. Loading never changes the world; only saving and pasting do.

Saving that loaded map again is safe: you keep what you authored plus the nudge, though the
direction players face is taken from whoever presses Save, and the first arrival point may move up
a block if there is a ceiling in the way.

## Pictures for the vote cards

| Picture | Size | Limit |
| --- | --- | --- |
| Icon | 256×256 | 256 KB |
| Background | 512×384 | 512 KB |

Any PNG works; screenshots are fine. The crop screen lets you zoom and pan before you confirm, and
the size limit applies to the cropped result, not the file you started with.

## Commands

Everything the screen does also has a command, for scripts or for when a screen is inconvenient:

```mcfunction
/wathe_utils map save <id> <name>     # save the current work with simple defaults
/wathe_utils map list                 # every map, with an ON/OFF button on each row
/wathe_utils map enable <id>
/wathe_utils map disable <id>
/wathe_utils map toggle <id>
/wathe_utils pos1 [pos] / pos2 [pos]  # set the corners without clicking
/wathe_utils anchor arrival           # arrival point on the block you look at
/wathe_utils scankeys                 # list door key names in the selected area
/wathe_utils editor open              # open the editor block you look at
/wathe_utils bind [pos] / unbind      # point the wand at a different block
```

`/wathe_utils map save` fills in simple values for you: the first arrival point, 2–12 players, a
plain map effect, time set to day and the weather left alone. Use the screen when you want to choose
those yourself.

## Things to watch out for

| Problem | What to do |
| --- | --- |
| It says some chunks are not loaded | stand nearer the middle of your map; the box is outside the area the game keeps loaded |
| It says the arrival point has no room | move the point up or find a spot with two empty blocks above the floor |
| The map appears in the wrong place | check `pasteAnchor=` in `/wathe_utils status`; that is where the next paste goes |
| The map is missing from the vote | it is saved but switched off — look for `[OFF]` in `/wathe_utils map list` |
| Players appear at the corner of the lobby | the map has no arrival point, usually an imported one; add one and save |
| The vote card has no picture | only an icon and a background are used; a missing background falls back to the colour you picked |
