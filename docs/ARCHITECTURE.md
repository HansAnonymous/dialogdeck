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
- Renders them with Paper's dialog API. No resource pack, no client mod.
- Buttons run actions: open another dialog, player command, console command,
  message, open URL, suggest command, copy to clipboard, sound, close.
- Inputs: text, boolean, single option, number range. Input values can be
  substituted into action values with `{input:key}`.
- Hot reload with `/dialogdeck reload`. Bad files are skipped with a clear
  console error, the rest still load.

### Editor (static web app)

- React and TypeScript, hosted as a static site, no account.
- Edits the same JSON schema the plugin reads (`shared/dialog.schema.json`).
- Approximate live preview, templates, import and export as files.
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
5. Later, maybe: per-dialog custom commands, PlaceholderAPI, Folia check,
   Bedrock form fallback through Floodgate, drawn resource pack screens.

Out of scope for v1: chest inventory menus, freeform resource pack GUIs.
Native dialogs only.
