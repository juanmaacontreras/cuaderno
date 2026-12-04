// Linking the tablet: Claude asks for a 6-digit code (vincular_tablet), he types it on the
// tablet, the tablet trades it for a long token it keeps. Only the token's hash is stored here.
// One tablet: a new link replaces the old one. A code lasts 10 minutes and dies after 5 wrong
// tries, so it cannot be guessed. Plain JS over a storage with async get/put/delete (the
// Durable Object's, or a Map in the tests).

export const CODE_LIFE = 10 * 60 * 1000;
export const TRIES = 5;

export class Vinculo {
  constructor(storage, now = () => Date.now()) {
    this.storage = storage;
    this.now = now;
  }

  /** A fresh code; the one before stops working. */
  async code() {
    const n = crypto.getRandomValues(new Uint32Array(1))[0] % 1_000_000;
    const code = String(n).padStart(6, "0");
    await this.storage.put("codigo", { code, until: this.now() + CODE_LIFE, tries: 0 });
    return code;
  }

  /** The tablet's token for [code], or null. A right code works once. */
  async redeem(code) {
    const kept = await this.storage.get("codigo");
    if (!kept || this.now() > kept.until) return null;
    if (typeof code !== "string" || !equal(code, kept.code)) {
      const tries = kept.tries + 1;
      if (tries >= TRIES) await this.storage.delete("codigo");
      else await this.storage.put("codigo", { ...kept, tries });
      return null;
    }
    await this.storage.delete("codigo");
    const token = base64url(crypto.getRandomValues(new Uint8Array(32)));
    await this.storage.put("token", await sha256(token));
    return token;
  }

  /** Whether [token] is the linked tablet's. */
  async valid(token) {
    const kept = await this.storage.get("token");
    if (!kept || typeof token !== "string" || token.length < 20) return false;
    return equal(await sha256(token), kept);
  }
}

/** Same length and same characters, in time that does not depend on where they differ. */
export function equal(a, b) {
  if (a.length !== b.length) return false;
  let diff = 0;
  for (let i = 0; i < a.length; i++) diff |= a.charCodeAt(i) ^ b.charCodeAt(i);
  return diff === 0;
}

export async function sha256(s) {
  const d = new Uint8Array(await crypto.subtle.digest("SHA-256", new TextEncoder().encode(s)));
  return [...d].map((b) => b.toString(16).padStart(2, "0")).join("");
}

function base64url(bytes) {
  let s = "";
  for (const b of bytes) s += String.fromCharCode(b);
  return btoa(s).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}

/** The token in `Authorization: Bearer …`, or null. */
export function bearer(request) {
  const h = request.headers.get("authorization") ?? "";
  const m = /^Bearer\s+(.+)$/i.exec(h);
  return m ? m[1].trim() : null;
}

/** The key Claude sent, in whichever header claude.ai's dialog chose. */
export function claudeKey(request) {
  return request.headers.get("x-api-key") ?? bearer(request) ?? request.headers.get("authorization");
}
