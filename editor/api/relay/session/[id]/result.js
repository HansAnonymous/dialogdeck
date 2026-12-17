// POST /api/relay/session/<id>/result {result}
import {
  ID_PATTERN,
  cors,
  deleteSession,
  handleError,
  loadSession,
  readJsonBody,
  saveSession,
  send,
  validCiphertext,
} from '../../../_relay.js';

export default async function handler(req, res) {
  if (cors(req, res)) return;
  if (req.method !== 'POST') return send(res, 405, { error: 'method not allowed' });
  const id = req.query.id;
  if (!ID_PATTERN.test(id ?? '')) return send(res, 400, { error: 'bad session id' });
  try {
    const body = await readJsonBody(req);
    if (!validCiphertext(body.result)) {
      return send(res, 400, { error: 'result is required' });
    }
    const session = await loadSession(id);
    if (!session) return send(res, 404, { error: 'no such session' });
    if (session.expiresAt <= Date.now()) {
      await deleteSession(id);
      return send(res, 410, { error: 'session expired' });
    }
    session.result = body.result;
    await saveSession(id, session);
    return send(res, 200, { ok: true });
  } catch (error) {
    return handleError(res, error);
  }
}
