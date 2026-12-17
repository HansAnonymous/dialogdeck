// GET    /api/relay/session/<id> -> {snapshot, result, expiresAt}
// DELETE /api/relay/session/<id>
import {
  ID_PATTERN,
  cors,
  deleteSession,
  handleError,
  loadSession,
  send,
} from '../../_relay.js';

export default async function handler(req, res) {
  if (cors(req, res)) return;
  const id = req.query.id;
  if (!ID_PATTERN.test(id ?? '')) return send(res, 400, { error: 'bad session id' });
  try {
    if (req.method === 'GET') {
      const session = await loadSession(id);
      if (!session) return send(res, 404, { error: 'no such session' });
      if (session.expiresAt <= Date.now()) {
        await deleteSession(id);
        return send(res, 410, { error: 'session expired' });
      }
      return send(res, 200, {
        snapshot: session.snapshot,
        result: session.result,
        expiresAt: session.expiresAt,
      });
    }
    if (req.method === 'DELETE') {
      await deleteSession(id);
      return send(res, 200, { ok: true });
    }
    return send(res, 405, { error: 'method not allowed' });
  } catch (error) {
    return handleError(res, error);
  }
}
