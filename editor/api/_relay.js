// Shared relay logic. The relay only ever sees AES-GCM ciphertext; the
// session id in the URL is the capability and the decryption key never
// leaves the plugin and the editor link fragment.
import { put, get, del } from '@vercel/blob';

export const MAX_CIPHERTEXT = 1_500_000; // base64url chars, roughly 1.1 MB of JSON
export const MAX_TTL_MINUTES = 60;
export const ID_PATTERN = /^[A-Za-z0-9_-]{16,64}$/;
const B64URL_PATTERN = /^[A-Za-z0-9_-]+$/;

export function pathname(id) {
  return `sessions/${id}.json`;
}

export function send(res, status, body) {
  res.statusCode = status;
  res.setHeader('content-type', 'application/json');
  res.setHeader('cache-control', 'no-store');
  res.end(JSON.stringify(body));
}

export function cors(req, res) {
  res.setHeader('access-control-allow-origin', '*');
  res.setHeader('access-control-allow-methods', 'GET, POST, DELETE, OPTIONS');
  res.setHeader('access-control-allow-headers', 'content-type');
  if (req.method === 'OPTIONS') {
    res.statusCode = 204;
    res.end();
    return true;
  }
  return false;
}

export async function readJsonBody(req) {
  const chunks = [];
  let size = 0;
  for await (const chunk of req) {
    size += chunk.length;
    if (size > MAX_CIPHERTEXT + 4096) throw new Error('too-large');
    chunks.push(chunk);
  }
  return JSON.parse(Buffer.concat(chunks).toString('utf8'));
}

export async function loadSession(id) {
  const result = await get(pathname(id), { access: 'private', useCache: false });
  if (!result || result.statusCode !== 200) return null;
  const text = await new Response(result.stream).text();
  return JSON.parse(text);
}

export async function saveSession(id, session) {
  await put(pathname(id), JSON.stringify(session), {
    access: 'private',
    addRandomSuffix: false,
    allowOverwrite: true,
    contentType: 'application/json',
    cacheControlMaxAge: 0,
  });
}

export async function deleteSession(id) {
  await del(pathname(id)).catch(() => {});
}

export function validCiphertext(value) {
  return typeof value === 'string'
    && value.length > 0
    && value.length <= MAX_CIPHERTEXT
    && B64URL_PATTERN.test(value);
}

export function handleError(res, error) {
  if (error?.message === 'too-large') {
    return send(res, 413, { error: 'payload too large' });
  }
  console.error('relay error', error);
  return send(res, 500, { error: 'relay error' });
}
