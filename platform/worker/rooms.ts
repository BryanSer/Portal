const ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

export function generateCode(length: number): string {
  const bytes = crypto.getRandomValues(new Uint8Array(length));
  return Array.from(bytes, (byte) => ALPHABET[byte % ALPHABET.length]).join("");
}

export function randomId(prefix: string): string {
  return prefix + crypto.randomUUID().replace(/-/g, "").slice(0, 10);
}

export function responses(allowHeaders = "Content-Type, Authorization") {
  const CORS_HEADERS = {
    "access-control-allow-origin": "*",
    "access-control-allow-methods": "GET, POST, DELETE, OPTIONS",
    "access-control-allow-headers": allowHeaders,
  };
  function jsonResponse(body: unknown, status = 200, extraHeaders?: Record<string, string>): Response {
    return new Response(typeof body === "string" ? body : JSON.stringify(body), {
      status,
      headers: {
        "content-type": "application/json; charset=utf-8",
        ...CORS_HEADERS,
        ...extraHeaders,
      },
    });
  }
  return { CORS_HEADERS, jsonResponse };
}
