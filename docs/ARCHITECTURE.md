# DialogDeck architecture

## Why this exists

Minecraft 1.21.6 added native server dialogs and Paper 1.21.7 added the API.
The polished menu plugins built on it are mostly paid, and the free ones
either edit in game, export files you paste by hand, or only run an editor on
the server computer itself. DialogDeck's wedge is LuckPerms style sync: run a
command in game, get a link, edit in the browser, apply back to the live
server. Free and open source, editor and relay included.

## Pieces

### Plugin (Paper, Java 25)

- Loads dialog definitions from `plugins/DialogDeck/dialogs/*.json`.
- Renders native dialogs with Paper's dialog API and chest inventory menus
  with the Bukkit inventory API. No client mod. A resource pack is optional
  and only needed for drawn menu backgrounds (slice 6a) and drawn picture
  dialogs (slice 7a).
- One collection, three kinds: a menu is a definition with
  `"type": "inventory"`, a drawn dialog `"type": "drawn"`, same folder,
  editor list, and sync payload.
  The generic `open` action resolves either kind, so dialogs and menus open
  each other (`open_dialog` and `open_menu` are aliases).
- Buttons and menu items run the same actions through one runner: open,
  player command, console command, message, open URL, suggest command, copy
  to clipboard, sound, close. Menu items add right and shift click action
  lists with fallback to the plain list.
- Menus are guarded by a custom inventory holder: every click and drag
  while a menu is open is cancelled, including shift-clicks from the player
  inventory, so items cannot be taken or duplicated.
- Inputs: text, boolean, single option, number range. Input values can be
  substituted into action values with `{input:key}`.
- Hot reload with `/dialogdeck reload`. Bad files are skipped with a clear
  console error, the rest still load.

### Editor (static web app)

- React and TypeScript, hosted as a static site, no account.
- Edits the same JSON schema the plugin reads (`shared/dialog.schema.json`).
- Approximate live preview, templates, import and export as files. Menus get
  a 9-wide grid editor with a searchable material picker, filler and border
  helpers, and per-click-type action editors. Grid slots show material names
  in v1; item sprites need an image source we can ship. Drawn dialogs get a
  drag canvas with element list and button zone preview.
- With a sync session it can also push a draft to the admin in game for a
  real preview ("preview on me").

### Relay (slice 3, done)

LuckPerms solves editor sync with two small services: a blob store for
payloads and a websocket channel for realtime messages, so the Minecraft
server never opens a port. DialogDeck uses the same shape with one hardening
step: payloads are encrypted end to end.

Session flow:

1. Admin runs `/dialogdeck editor` in game or console.
2. The plugin generates a random session id and an AES-GCM key, encrypts a
   snapshot of the current dialogs, and uploads the ciphertext to the relay
   with a short TTL.
3. The plugin prints a link like
   `https://editor.example/#/session/<id>?k=<key>`. The key lives in the URL
   fragment, so it never reaches the editor host or the relay.
4. The editor fetches the ciphertext, decrypts it in the browser, and the
   admin edits.
5. On save, the editor encrypts the edited set and uploads it to the relay
   under the same session. The plugin polls the relay (or holds a websocket)
   and notices.
6. The plugin shows the admin a diff summary in game. Nothing applies until
   the admin confirms with `/dialogdeck apply` or a clickable confirm.
   Applied dialogs are written back to the JSON files and hot reloaded.
7. Sessions expire quickly and are single use after apply.

The relay only ever stores ciphertext with a TTL. It needs no accounts and no
database of users. Anyone can self-host it; the plugin config points at a
relay URL, defaulting to the public one. The public relay runs as Vercel
Functions next to the editor (`editor/api/relay/`, private Blob storage);
`relay/worker.js` is the same protocol as a Cloudflare Worker for
self-hosting. Polling is what shipped; a websocket channel is a possible
later upgrade, not a requirement.

## Security model

A dialog button can run console commands, so anyone who can edit dialogs has
console access. That drives three rules:

- Editor sessions are capabilities. The link is the credential, it expires,
  and it is single use. Treat it like a password.
- The relay and editor host never see plaintext. Encryption keys stay in the
  URL fragment and in the plugin.
- Applying edits always needs an in-game confirmation from an admin, with a
  diff summary that calls out new or changed console command actions.

Input substitution into commands is the dialog author's choice. Values typed
by players are stripped of newlines before substitution, and the docs warn
that putting `{input:...}` into a console command hands players that command
with their own arguments.

## Slices

1. Plugin renders dialogs from JSON. Commands, permissions, examples, tests.
2. Editor with preview, templates, import and export.
3. Relay sync sessions with encrypted payloads and in-game apply. Done.
4. Preview on me, version history with diffs, shareable templates.
5. Inventory menus: chest GUIs in the same collection, grid editor, sync
   included. Done.
6. Resource pack, our own generation (no ItemsAdder/Nexo/Oraxen exports):
   6a drawn menu backgrounds, done. The plugin builds a deterministic
   pack.zip from PNGs in plugins/DialogDeck/assets/ (font dialogdeck:gui,
   bitmap glyph per asset variant, space provider for negative shifts,
   pack format 97.1 for Minecraft 26.3), the admin hosts the zip anywhere
   and sets pack-url/pack-sha1, players get it on join. Backgrounds render
   as a glyph in the inventory title with the text title shifted back to
   its usual place; without a configured pack menus fall back to the plain
   title. Assets do not sync through the editor yet. Next: 6b editor asset
   library with drag positioning, 6c custom item textures.
7. Drawn dialogs (7a, done): picture screens on native dialogs. Canvas
   plus ordered image/text elements; background and images compose into
   one plain message body line from font glyphs (baseline at canvas
   bottom, ascent lifts each element to its y, negative spaces place x,
   later elements paint over earlier). The pack builder generates padded
   derived textures for elements floating above the canvas bottom so the
   client ascent rule holds. Buttons stay native grid buttons under the
   picture; text elements render under the picture shifted to x, since
   dialog text cannot float inside it. Without a configured pack the
   picture is skipped and title, text, and buttons still show. Later:
   settings controls, instant pages, conditions and lists.
8. Later, maybe: per-dialog custom commands, PlaceholderAPI, Folia check,
   Bedrock form fallback through Floodgate, item sprites in the grid
   editor, preview on me and history (slice 4).
