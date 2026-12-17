import type { DialogDef } from './types';

// Editor side of the relay sync protocol. Payloads are AES-256-GCM
// ciphertext: base64url(iv || ciphertext || tag). The key arrives in the
// link fragment and never leaves the browser.

export interface SyncSession {
  id: string;
  key: string; // base64url, 32 bytes
  relayBase: string; // e.g. https://dialogdeck-nine.vercel.app/api/relay
}

export interface SyncPayload {
  version: 1;
  dialogs: DialogDef[];
}

/** Parses #/session/<id>?k=<key>[&r=<relay base, url-encoded>] */
export function parseSessionLink(hash: string): SyncSession | null {
  const match = hash.match(/^#\/session\/([A-Za-z0-9_-]{16,64})[?#](.+)$/);
  if (!match) return null;
  const params = new URLSearchParams(match[2]);
  const key = params.get('k');
  if (!key) return null;
  const relay = params.get('r');
  return {
    id: match[1],
    key,
    relayBase: relay ? relay.replace(/\/$/, '') : `${location.origin}/api/relay`,
  };
}

function b64urlToBytes(value: string): Uint8Array {
  const b64 = value.replaceAll('-', '+').replaceAll('_', '/');
  const padded = b64 + '='.repeat((4 - (b64.length % 4)) % 4);
  const binary = atob(padded);
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) bytes[i] = binary.charCodeAt(i);
  return bytes;
}

function bytesToB64url(bytes: Uint8Array): string {
  let binary = '';
  for (const byte of bytes) binary += String.fromCharCode(byte);
  return btoa(binary).replaceAll('+', '-').replaceAll('/', '_').replaceAll('=', '');
}

async function importKey(keyB64url: string): Promise<CryptoKey> {
  return crypto.subtle.importKey('raw', b64urlToBytes(keyB64url) as BufferSource, 'AES-GCM', false, [
    'encrypt',
    'decrypt',
  ]);
}

export async function decryptPayload(keyB64url: string, ciphertextB64url: string): Promise<SyncPayload> {
  const key = await importKey(keyB64url);
  const data = b64urlToBytes(ciphertextB64url);
  const iv = data.slice(0, 12);
  const ciphertext = data.slice(12);
  const plaintext = await crypto.subtle.decrypt(
    { name: 'AES-GCM', iv: iv as BufferSource },
    key,
    ciphertext as BufferSource,
  );
  return JSON.parse(new TextDecoder().decode(plaintext)) as SyncPayload;
}

export async function encryptPayload(keyB64url: string, payload: SyncPayload): Promise<string> {
  const key = await importKey(keyB64url);
  const iv = crypto.getRandomValues(new Uint8Array(12));
  const plaintext = new TextEncoder().encode(JSON.stringify(payload));
  const ciphertext = new Uint8Array(
    await crypto.subtle.encrypt({ name: 'AES-GCM', iv: iv as BufferSource }, key, plaintext as BufferSource),
  );
  const combined = new Uint8Array(iv.length + ciphertext.length);
  combined.set(iv);
  combined.set(ciphertext, iv.length);
  return bytesToB64url(combined);
}

export async function fetchSnapshot(session: SyncSession): Promise<SyncPayload> {
  const response = await fetch(`${session.relayBase}/session/${session.id}`);
  if (response.status === 404) throw new Error('This editor session does not exist. Run /dialogdeck editor again for a fresh link.');
  if (response.status === 410) throw new Error('This editor session expired. Run /dialogdeck editor again for a fresh link.');
  if (!response.ok) throw new Error(`Relay error (${response.status}).`);
  const body = (await response.json()) as { snapshot: string };
  return decryptPayload(session.key, body.snapshot);
}

export async function pushResult(session: SyncSession, dialogs: DialogDef[]): Promise<void> {
  const result = await encryptPayload(session.key, { version: 1, dialogs });
  const response = await fetch(`${session.relayBase}/session/${session.id}/result`, {
    method: 'POST',
    headers: { 'content-type': 'application/json' },
    body: JSON.stringify({ result }),
  });
  if (response.status === 410) throw new Error('This editor session expired. Run /dialogdeck editor again for a fresh link.');
  if (!response.ok) throw new Error(`Relay error (${response.status}).`);
}
