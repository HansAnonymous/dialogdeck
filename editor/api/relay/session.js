// POST /api/relay/session {id, snapshot, ttlMinutes}
import {
  ID_PATTERN,
  MAX_TTL_MINUTES,
  cors,
  handleError,
  loadSession,
  readJsonBody,
  saveSession,
  send,
  validCiphertext,
} from '../_relay.js';

export default async function handler(req, res) {
  if (cors(req, res)) return;
  if (req.method !== 'POST') return send(res, 405, { error: 'method not allowed' });
  try {
    const body = await readJsonBody(req);
    if (!ID_PATTERN.test(body.id ?? '') || !validCiphertext(body.snapshot)) {
      return send(res, 400, { error: 'id and snapshot are required' });
    }
    const existing = await loadSession(body.id);
    if (existing && existing.expiresAt > Date.now()) {
      return send(res, 409, { error: 'session already exists' });
    }
    const ttl = Math.min(Math.max(Number(body.ttlMinutes) || 30, 1), MAX_TTL_MINUTES);
    const session = {
      createdAt: Date.now(),
      expiresAt: Date.now() + ttl * 60_000,
      snapshot: body.snapshot,
      result: null,
    };
    await saveSession(body.id, session);
    return send(res, 201, { ok: true, expiresAt: session.expiresAt });
  } catch (error) {
    return handleError(res, error);
  }
}
