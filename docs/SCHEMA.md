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
  `multi_action` (default, any number), or `inventory` (a chest menu, see
  below).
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
