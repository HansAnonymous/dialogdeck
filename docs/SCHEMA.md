# Dialog file format

One JSON file per dialog in `plugins/DialogDeck/dialogs/`. The file name is
free; the `id` inside is what commands and other dialogs reference. Text
fields use MiniMessage formatting, for example `<gold>Warps</gold>`.

```json
{
  "id": "welcome",
  "title": "<gold>Welcome</gold>",
  "type": "multi_action",
  "columns": 2,
  "body": [
    { "type": "text", "text": "Pick somewhere to go." },
    { "type": "item", "material": "COMPASS", "amount": 1 }
  ],
  "inputs": [
    { "key": "nickname", "type": "text", "label": "Nickname", "maxLength": 32 }
  ],
  "buttons": [
    {
      "label": "Spawn",
      "tooltip": "Teleport to spawn",
      "actions": [{ "type": "player_command", "value": "spawn" }]
    },
    {
      "label": "Rules",
      "actions": [{ "type": "open_dialog", "value": "rules" }]
    }
  ],
  "exitButton": { "label": "Close", "actions": [{ "type": "close" }] }
}
```

## Top level fields

- `id` (required): lowercase letters, digits, `-`, `_`, `/`.
- `title` (required): MiniMessage.
- `externalTitle`: label shown on buttons that open this dialog from a list.
- `type`: `notice` (one button), `confirmation` (exactly two buttons),
  `multi_action` (default, any number), `inventory` (a chest menu, see
  below), or `drawn` (a picture screen on a native dialog, see below).
- `columns`: button grid columns for `multi_action`, 1 to 4, default 2.
- `canCloseWithEscape`: default true.
- `afterAction`: `close`, `none`, or `wait_for_response`. Default `close`.
- `permission`: optional permission node required to open this dialog.
- `body`: list of body elements.
- `inputs`: list of inputs.
- `buttons`: list of buttons.
- `exitButton`: optional separate exit button for `multi_action`.
- `rows`: menu rows for `inventory`, 1 to 6, default 3.
- `filler`: optional Bukkit material that fills empty menu slots.
- `slots`: menu items for `inventory`.
- `background`: optional drawn background for `inventory`, see below.
- `canvas`: drawn dialog canvas, see below.
- `elements`: drawn dialog elements, see below.

## Body elements

- `{ "type": "text", "text": "...", "width": 200 }`
- `{ "type": "item", "material": "DIAMOND", "amount": 1 }` using Bukkit
  material names.

## Inputs

Every input has a `key` (letters, digits, `_`) and a `label`.

- `text`: `initial`, `maxLength`, `width`, `labelVisible`.
- `bool`: `initial` (true/false), `onTrue`, `onFalse` template values.
- `single_option`: `options` list of `{ "id": "...", "label": "...",
  "initial": true }`, plus `width` and `labelVisible`.
- `number_range`: `min`, `max`, `initial`, `step`, `labelFormat`, `width`.

## Buttons and actions

A button has a `label`, optional `tooltip`, optional `width`, and a list of
`actions` run in order:

- `open`: value is another dialog or menu id. This is the generic form;
  dialogs and menus can open each other.
- `open_dialog` / `open_menu`: aliases of `open`, kept for older files and
  explicit intent.
- `player_command`: run as the clicking player, no leading slash.
- `console_command`: run as console. Treat dialog authors as console admins.
- `message`: MiniMessage sent to the player.
- `open_url`: value is a URL.
- `suggest_command`: fills the chat box, does not run.
- `copy_to_clipboard`: value is the text to copy.
- `sound`: value is a sound key like `minecraft:ui.button.click`.
- `close`: close the dialog.

Action values can contain `{player}`, `{uuid}`, and `{input:key}` for input
values from the same dialog. Player typed values have newlines stripped.
Putting `{input:...}` into a `console_command` lets players supply arguments
to that command, so only do it on purpose.

## Inventory menus

A menu is the same kind of file with `"type": "inventory"`. It lives in the
same folder, shows in the same editor list, and syncs the same way. Menus
have no inputs; that stays a dialog strength.

```json
{
  "id": "menu",
  "title": "<gold>Server menu</gold>",
  "type": "inventory",
  "rows": 3,
  "filler": "GRAY_STAINED_GLASS_PANE",
  "slots": [
    {
      "slot": 12,
      "material": "COMPASS",
      "name": "<aqua>Warps</aqua>",
      "lore": ["<gray>Left click: warp list.</gray>"],
      "glow": true,
      "actions": [{ "type": "open", "value": "warps" }],
      "rightActions": [{ "type": "player_command", "value": "spawn" }]
    },
    { "slot": 22, "material": "BARRIER", "name": "<red>Close</red>",
      "actions": [{ "type": "close" }] }
  ]
}
```

Slot fields:

- `slot` (required): 0-based, left to right, top to bottom. Slot 13 is the
  center of a 3 row menu.
- `material` (required): Bukkit material name.
- `amount`: 1 to 64, default 1.
- `name`: MiniMessage display name.
- `lore`: list of MiniMessage lines.
- `glow`: enchant glint without the enchant tooltip.
- `customModelData`: integer, for resource pack models.
- `actions`: run on left click.
- `rightActions` / `shiftActions`: run on right or shift click. When absent,
  those clicks run the plain `actions` instead.

`{player}` and `{uuid}` work in the menu title, item names, and lore. Every
click and drag while a menu is open is cancelled, so items can never be
taken or duplicated. Filler slots and items with no actions do nothing when
clicked.

## Menu backgrounds (resource pack)

A menu can carry a drawn background image, the way big servers skin their
chest menus. The image is a PNG on the server, not part of the JSON:

```json
"background": { "asset": "example_hub" }
```

- `asset` (required): name of `plugins/DialogDeck/assets/<asset>.png`.
  Lowercase letters, digits, `-`, `_`. The plugin ships `example_hub.png`
  for the example menu.
- `offsetX`: horizontal shift in GUI pixels, default `-8`, which puts a
  full width image on the chest's left edge (titles start 8px in).
- `offsetY`: vertical shift, default `0`. Positive moves the image down.
- `height`: drawn height in GUI pixels, default the PNG's own height. The
  width scales with it.
- `showTitle`: default true. Set false when the art already carries its
  own title text.

Draw at GUI pixel scale: a chest is 176 wide and `114 + 18 * rows` tall
(168 for 3 rows, 222 for 6). Slots start 7px from the left and 17px from
the top, each 18px. Paint the whole rectangle, including the player
inventory area below the menu slots, or leave parts transparent to let
the vanilla chest show through.

### How it reaches players

DialogDeck generates its own resource pack; there is no ItemsAdder, Nexo,
or Oraxen involved, and no export step.

1. Put PNGs in `plugins/DialogDeck/assets/`.
2. Reference them from menus (editor or JSON) and reload.
3. Run `/dialogdeck pack build`. It writes `plugins/DialogDeck/pack.zip`
   plus a `pack.zip.sha1` sidecar and prints the SHA-1. The zip is
   deterministic, so the hash only changes when assets or backgrounds do.
4. Host `pack.zip` at any static HTTPS URL players can download: a web
   server, object storage, a GitHub release asset, anywhere.
5. Set `pack-url` and `pack-sha1` in `config.yml`, run
   `/dialogdeck reload`, then `/dialogdeck pack send` to push it to
   yourself. Players also get it on join. `pack-required: true` kicks
   players who decline; `pack-prompt` sets the prompt text (MiniMessage).

Rebuild and re-host the pack after adding an asset or changing a
background `height` or `offsetY`, since glyphs are baked into the pack.
Changing only `offsetX` or `showTitle` needs no rebuild. Assets do not
travel through editor sync in this slice; the background fields do, the
PNG files are placed on the server by hand.

Without `pack-url`, or if the asset file is missing, menus open with
their plain title. A missing asset logs one console warning. Players who
decline the pack see placeholder boxes in the title of background menus,
which is what `pack-required` is for once you trust the setup.

`/dialogdeck pack info` shows the asset count, built pack hash, and the
configured URL. All pack commands need `dialogdeck.admin`.

## Drawn dialogs (picture screens)

A drawn dialog is a native dialog whose body is a picture: a background
image and image elements composed from resource pack font glyphs, with
native buttons in a grid under the picture. It is the same file, folder,
editor list, and sync as everything else.

```json
{
  "id": "drawn",
  "title": "<gold>Drawn hub</gold>",
  "type": "drawn",
  "columns": 3,
  "canvas": { "width": 256, "height": 144, "background": "drawn_example" },
  "elements": [
    { "type": "text", "x": 12, "y": 10, "text": "<gold><bold>Server hub</bold></gold>" },
    { "type": "image", "asset": "example_hub", "x": 18, "y": 86, "width": 34, "height": 34 }
  ],
  "buttons": [
    { "label": "Menu", "actions": [{ "type": "open", "value": "menu" }] },
    { "label": "Warps", "actions": [{ "type": "open", "value": "warps" }] }
  ],
  "exitButton": { "label": "Close", "actions": [{ "type": "close" }] }
}
```

- `canvas.width`: 64 to 512 GUI pixels. `canvas.height`: 32 to 512.
- `canvas.background`: optional asset name, stretched over the whole
  canvas. The plugin ships `drawn_example.png` (256x144) for the example.
- `elements`: at most 64, painted in list order, later over earlier.
  - image: `asset`, `x`, `y`, `width`, `height`. Must fit inside the
    canvas. The PNG is drawn at exactly that size, whatever its own
    resolution, so paint at 2x or 4x for crispness if you like.
  - text: `x`, `y`, `text` (MiniMessage, `{player}` and `{uuid}` work),
    optional `width`.
- `buttons`, `columns`, `exitButton`, `canCloseWithEscape`, `afterAction`,
  and `permission` work as on other dialogs. Zero or one button renders
  as a notice, more render as a multi_action grid. Buttons are not
  freeform; they stay in the native grid under the picture.
- Inputs and body do not apply to drawn dialogs.

Assets and delivery work exactly like menu backgrounds: PNGs in
`plugins/DialogDeck/assets/`, `/dialogdeck pack build`, host `pack.zip`,
set `pack-url` and `pack-sha1`. The pack builder bakes a glyph per drawn
size and position, generating padded textures where an element floats
above the canvas bottom, so rebuild and re-host after moving or resizing
image elements or changing the canvas. Assets do not travel through
editor sync; the canvas and element fields do.

Limitations, honestly:

- The picture needs the pack. Without `pack-url`, players see the title,
  text elements, and buttons with no picture and no placeholder boxes.
  A missing asset file skips just that element and logs one warning.
- Text elements render under the picture, shifted to their `x`. Native
  dialog text cannot float at an arbitrary `y` inside the picture, so
  bake fixed labels into the background art when exact placement matters.
  The editor preview shows this arrangement.
- Glyph alignment follows the font metrics the pack generates; check the
  example on your server and nudge element positions if your client
  renders a pixel off.
