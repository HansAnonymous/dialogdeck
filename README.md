# DialogDeck

Free, open source custom GUIs for Minecraft: native dialogs and chest
inventory menus, with a web editor that syncs edits into a live server the
way LuckPerms does.

Native dialogs arrived in Minecraft 1.21.6 and Paper shipped a developer API
for them in 1.21.7. Most polished dialog menu plugins are paid. DialogDeck is
the free alternative: no client mods, no resource pack required, no account
needed to edit.

Working name, not final.

## Status

Early, but the core loop works: the plugin renders dialogs and inventory
menus from JSON files, the web editor edits both (menus in a 9-wide grid)
with a live preview, and editor sessions sync
edits back to a live server through an encrypted relay with in-game apply
confirmation. Public editor and relay run at
https://dialogdeck-nine.vercel.app. See `docs/ARCHITECTURE.md` for the
protocol and security model and `docs/SCHEMA.md` for the dialog file format.

## Layout

- `plugin/` Paper plugin, Java 25, Maven. Targets Paper 26.3.
- `editor/` Web editor, React and TypeScript, no account. Includes the
  public relay as Vercel Functions under `editor/api/relay/`.
- `relay/` Self-hosted relay, a Cloudflare Worker with the same protocol.
- `shared/` The dialog JSON schema shared by plugin and editor.
- `docs/` Architecture, schema, and security notes.

## Plugin quick start

1. Build: `cd plugin && mvn package` (needs JDK 25 and Maven).
2. Drop `plugin/target/DialogDeck-*.jar` into your Paper server's
   `plugins/` folder and start the server.
3. Example dialogs and a menu land in `plugins/DialogDeck/dialogs/`. Edit
   the JSON, then run `/dialogdeck reload`.
4. Open one in game with `/dialogdeck open welcome`, or the chest menu with
   `/dialogdeck open menu`. Dialogs and menus can open each other with the
   `open` action.
5. Or run `/dialogdeck editor`, open the link it prints, edit in the
   browser, Save to server, then confirm with `/dialogdeck apply`. The link
   is a credential and expires in 30 minutes by default; editor and relay
   URLs are configurable in `plugins/DialogDeck/config.yml`.

Commands:

- `/dialogdeck open <id> [player]`
- `/dialogdeck list`
- `/dialogdeck reload`
- `/dialogdeck editor` (start a web editor sync session)
- `/dialogdeck apply [session]` / `/dialogdeck discard [session]`

Permissions: `dialogdeck.open`, `dialogdeck.open.others`,
`dialogdeck.admin`. A dialog file can also set its own `permission` node.

## License

GPL-3.0, same as LuckPerms. Free forever, including the editor and relay.
