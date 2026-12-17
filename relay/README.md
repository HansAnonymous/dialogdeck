# Relay

Stateless ciphertext store for editor sync sessions. See
`docs/ARCHITECTURE.md` for the protocol and security model.

Two implementations of the same protocol:

- **Public relay**: `editor/api/relay/[...segments].js`, Vercel Functions
  backed by a private Blob store, deployed with the editor at
  `https://dialogdeck-nine.vercel.app/api/relay`. This is the plugin default.
- **Self-hosted relay**: `worker.js` in this folder, a Cloudflare Worker
  with a KV namespace. Deploy it with wrangler (see `wrangler.toml`), then
  set `relay-url` in the plugin config to your worker URL. The plugin adds
  the relay address to the editor link automatically when it differs from
  the editor's own origin.

Either way the relay only ever stores AES-GCM ciphertext with a TTL of at
most 60 minutes. Sessions are deleted when edits are applied or discarded.
