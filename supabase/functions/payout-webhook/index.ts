// Amberly Edge Function: Provider-Independent Payout Webhook Boundary
// Security rules:
//   * Fails closed (503 Service Unavailable) while REAL_PAYMENTS_ENABLED is not enabled
//     or while PAYOUT_WEBHOOK_SIGNING_SECRET / provider configuration is absent.
//   * Never returns fake 200 OK success for unverified or unconfigured webhooks.
//   * Verifies HMAC-SHA256 signature using constant-time comparison before any processing.
//   * Designed for future activation after provider selection, sandbox tests, and approval.

const JSON_HEADERS = { "Content-Type": "application/json" };

function timingSafeEqualHex(a: string, b: string): boolean {
  if (a.length !== b.length || a.length === 0) return false;
  let diff = 0;
  for (let i = 0; i < a.length; i++) {
    diff |= a.charCodeAt(i) ^ b.charCodeAt(i);
  }
  return diff === 0;
}

async function computeHmacSha256Hex(secret: string, payload: string): Promise<string> {
  const encoder = new TextEncoder();
  const key = await crypto.subtle.importKey(
    "raw",
    encoder.encode(secret),
    { name: "HMAC", hash: "SHA-256" },
    false,
    ["sign"],
  );
  const sig = await crypto.subtle.sign("HMAC", key, encoder.encode(payload));
  return Array.from(new Uint8Array(sig))
    .map((b) => b.toString(16).padStart(2, "0"))
    .join("");
}

Deno.serve(async (req) => {
  if (req.method !== "POST") {
    return new Response(JSON.stringify({ error: "Method not allowed" }), {
      status: 405,
      headers: JSON_HEADERS,
    });
  }

  const realPaymentsEnabled = Deno.env.get("REAL_PAYMENTS_ENABLED") === "true";
  const signingSecret = Deno.env.get("PAYOUT_WEBHOOK_SIGNING_SECRET") ?? "";
  const providerCode = Deno.env.get("PAYOUT_PROVIDER_CODE") ?? "";

  if (!realPaymentsEnabled || !signingSecret || !providerCode) {
    return new Response(
      JSON.stringify({
        error: "Payout webhook endpoint is disabled until an approved payment provider and signing secret are configured.",
        status: "EXTERNAL_CONFIGURATION_REQUIRED",
      }),
      { status: 503, headers: JSON_HEADERS },
    );
  }

  const signatureHeader = req.headers.get("x-amberly-webhook-signature") ?? "";
  const rawBody = await req.text();
  if (!signatureHeader || !rawBody) {
    return new Response(JSON.stringify({ error: "Missing webhook signature or payload" }), {
      status: 401,
      headers: JSON_HEADERS,
    });
  }

  const expectedHex = await computeHmacSha256Hex(signingSecret, rawBody);
  const providedHex = signatureHeader.replace(/^sha256=/i, "").trim().toLowerCase();
  if (!timingSafeEqualHex(expectedHex, providedHex)) {
    return new Response(JSON.stringify({ error: "Invalid webhook signature" }), {
      status: 401,
      headers: JSON_HEADERS,
    });
  }

  // Provider adapter intentionally withheld until provider selection, legal review,
  // sandbox testing, and explicit production release approval are completed.
  return new Response(
    JSON.stringify({
      error: "Provider event handler not yet activated for " + providerCode,
      signature_verified: true,
      status: "PROVIDER_ADAPTER_PENDING",
    }),
    { status: 501, headers: JSON_HEADERS },
  );
});
