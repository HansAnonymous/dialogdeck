// DialogDeck relay, self-hosted edition (Cloudflare Worker + KV).
//
// Same protocol as the public relay in editor/api/relay. The relay only
// stores AES-GCM ciphertext with a TTL; the session id is the capability
// and the decryption key never reaches this service.
//
//   POST   /session            {id, snapshot, ttlMinutes}
//   GET    /session/<id>       -> {snapshot, result, expiresAt}
//   POST   /session/<id>/result {result}
//   DELETE /session/<id>
//
// Deploy: create a KV namespace, bind it as SESSIONS (see wrangler.toml),
// then `wrangler deploy`. Point the plugin's relay-url at
// https://<your-worker> and, if your editor is hosted elsewhere, the
// plugin appends the relay to the link only when configured; the default
// editor expects the relay on its own origin under /api/relay.

const MAX_CIPHERTEXT = 1_500_000;
const MAX_TTL_MINUTES = 60;
const ID_PATTERN = /^[A-Za-z0-9_-]{16,64}$/;
const B64URL_PATTERN = /^[A-Za-z0-9_-]+$/;

function json(status, body) {
  return new Response(JSON.stringify(body), {
    status,
    headers: {
      'content-type': 'application/json',
      'cache-control': 'no-store',
      'access-control-allow-origin': '*',
    },
  });
}

function validCiphertext(value) {
  return typeof value === 'string'
    && value.length > 0
    && value.length <= MAX_CIPHERTEXT
    && B64URL_PATTERN.test(value);
}

export default {
  async fetch(request, env) {
    if (request.method === 'OPTIONS') {
      return new Response(null, {
        status: 204,
        headers: {
          'access-control-allow-origin': '*',
          'access-control-allow-methods': 'GET, POST, DELETE, OPTIONS',
          'access-control-allow-headers': 'content-type',
        },
      });
    }

    const parts = new URL(request.url).pathname.split('/').filter(Boolean);

    if (request.method === 'POST' && parts.length === 1 && parts[0] === 'session') {
      const body = await request.json().catch(() => null);
      if (!body || !ID_PATTERN.test(body.id ?? '') || !validCiphertext(body.snapshot)) {
        return json(400, { error: 'id and snapshot are required' });
      }
      const existing = await env.SESSIONS.get(body.id, 'json');
      if (existing && existing.expiresAt > Date.now()) {
        return json(409, { error: 'session already exists' });
      }
      const ttl = Math.min(Math.max(Number(body.ttlMinutes) || 30, 1), MAX_TTL_MINUTES);
      const session = {
        createdAt: Date.now(),
        expiresAt: Date.now() + ttl * 60_000,
        snapshot: body.snapshot,
        result: null,
      };
      await env.SESSIONS.put(body.id, JSON.stringify(session), {
        expirationTtl: ttl * 60,
      });
      return json(201, { ok: true, expiresAt: session.expiresAt });
    }

    if (parts.length >= 2 && parts[0] === 'session' && ID_PATTERN.test(parts[1])) {
      const id = parts[1];
      const session = await env.SESSIONS.get(id, 'json');

      if (request.method === 'GET' && parts.length === 2) {
        if (!session) return json(404, { error: 'no such session' });
        if (session.expiresAt <= Date.now()) {
          await env.SESSIONS.delete(id);
          return json(410, { error: 'session expired' });
        }
        return json(200, {
          snapshot: session.snapshot,
          result: session.result,
          expiresAt: session.expiresAt,
        });
      }

      if (request.method === 'POST' && parts.length === 3 && parts[2] === 'result') {
        const body = await request.json().catch(() => null);
        if (!body || !validCiphertext(body.result)) {
          return json(400, { error: 'result is required' });
        }
        if (!session) return json(404, { error: 'no such session' });
        if (session.expiresAt <= Date.now()) {
          await env.SESSIONS.delete(id);
          return json(410, { error: 'session expired' });
        }
        session.result = body.result;
        const remaining = Math.max(60, Math.floor((session.expiresAt - Date.now()) / 1000));
        await env.SESSIONS.put(id, JSON.stringify(session), { expirationTtl: remaining });
        return json(200, { ok: true });
      }

      if (request.method === 'DELETE' && parts.length === 2) {
        await env.SESSIONS.delete(id);
        return json(200, { ok: true });
      }
    }

    return json(404, { error: 'not found' });
  },
};
