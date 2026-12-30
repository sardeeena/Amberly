// Trusted server-side FCM HTTP v1 push dispatch Edge Function.
// - Verifies caller JWT and requires CAMPAIGNS_MANAGE RBAC permission.
// - Reads Firebase service account credentials strictly from server env (`FCM_PROJECT_ID`,
//   `FCM_CLIENT_EMAIL`, `FCM_PRIVATE_KEY`). Never embedded in Android.
// - Tracks delivery outcomes in `notification_deliveries`.
// - Automatically deactivates invalid / UNREGISTERED tokens in `device_tokens`.

import { createClient } from "https://esm.sh/@supabase/supabase-js@2.49.4";

function jsonResponse(body: Record<string, unknown>, status = 200): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { "Content-Type": "application/json" },
  });
}

function base64UrlEncode(data: Uint8Array | string): string {
  const bytes = typeof data === "string" ? new TextEncoder().encode(data) : data;
  let binary = "";
  for (const byte of bytes) binary += String.fromCharCode(byte);
  return btoa(binary).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}

function pemToDer(pem: string): ArrayBuffer {
  const cleaned = pem
    .replace(/\\n/g, "\n")
    .replace("-----BEGIN PRIVATE KEY-----", "")
    .replace("-----END PRIVATE KEY-----", "")
    .replace(/\s+/g, "");
  const raw = atob(cleaned);
  const out = new Uint8Array(raw.length);
  for (let i = 0; i < raw.length; i++) out[i] = raw.charCodeAt(i);
  return out.buffer;
}

async function getFcmAccessToken(clientEmail: string, privateKeyPem: string): Promise<string> {
  const now = Math.floor(Date.now() / 1000);
  const header = base64UrlEncode(JSON.stringify({ alg: "RS256", typ: "JWT" }));
  const claim = base64UrlEncode(
    JSON.stringify({
      iss: clientEmail,
      scope: "https://www.googleapis.com/auth/firebase.messaging",
      aud: "https://oauth2.googleapis.com/token",
      iat: now,
      exp: now + 3600,
    }),
  );
  const signingInput = `${header}.${claim}`;
  const cryptoKey = await crypto.subtle.importKey(
    "pkcs8",
    pemToDer(privateKeyPem),
    { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" },
    false,
    ["sign"],
  );
  const signature = new Uint8Array(
    await crypto.subtle.sign("RSASSA-PKCS1-v1_5", cryptoKey, new TextEncoder().encode(signingInput)),
  );
  const jwt = `${signingInput}.${base64UrlEncode(signature)}`;

  const tokenRes = await fetch("https://oauth2.googleapis.com/token", {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({
      grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer",
      assertion: jwt,
    }),
  });
  const tokenJson = await tokenRes.json();
  if (!tokenRes.ok || !tokenJson.access_token) {
    throw new Error(`FCM OAuth token exchange failed: ${JSON.stringify(tokenJson)}`);
  }
  return tokenJson.access_token as string;
}

Deno.serve(async (req: Request) => {
  if (req.method !== "POST") {
    return jsonResponse({ error: "Method not allowed" }, 405);
  }

  const supabaseUrl = Deno.env.get("SUPABASE_URL") ?? "";
  const serviceKey =
    Deno.env.get("SUPABASE_SECRET_KEY") ??
    Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") ??
    "";
  const publishableKey =
    Deno.env.get("SUPABASE_PUBLISHABLE_KEY") ??
    Deno.env.get("SUPABASE_ANON_KEY") ??
    "";

  const fcmProjectId = Deno.env.get("FCM_PROJECT_ID") ?? "";
  const fcmClientEmail = Deno.env.get("FCM_CLIENT_EMAIL") ?? "";
  const fcmPrivateKey = Deno.env.get("FCM_PRIVATE_KEY") ?? "";

  if (!supabaseUrl || !serviceKey || !publishableKey) {
    return jsonResponse({ error: "Supabase server configuration missing." }, 503);
  }

  const authHeader = req.headers.get("Authorization") ?? "";
  if (!authHeader.startsWith("Bearer ")) {
    return jsonResponse({ error: "Missing Bearer token." }, 401);
  }

  const callerClient = createClient(supabaseUrl, publishableKey, {
    global: { headers: { Authorization: authHeader } },
  });
  const { data: userData, error: authErr } = await callerClient.auth.getUser();
  if (authErr || !userData.user) {
    return jsonResponse({ error: "Invalid or expired JWT." }, 401);
  }

  const { data: hasPerm } = await callerClient.rpc("has_permission", {
    p_permission_code: "CAMPAIGNS_MANAGE",
  });
  if (!hasPerm) {
    return jsonResponse({ error: "Forbidden: CAMPAIGNS_MANAGE permission required." }, 403);
  }

  if (!fcmProjectId || !fcmClientEmail || !fcmPrivateKey) {
    return jsonResponse(
      {
        error: "FCM HTTP v1 server credentials (FCM_PROJECT_ID, FCM_CLIENT_EMAIL, FCM_PRIVATE_KEY) are not configured.",
      },
      503,
    );
  }

  let body: {
    campaign_id?: string;
    user_id?: string;
    title?: string;
    body?: string;
    category?: string;
    route?: string;
  } = {};
  try {
    body = await req.json();
  } catch {
    return jsonResponse({ error: "Invalid JSON body." }, 400);
  }

  const allowedCategories = new Set([
    "REWARDS",
    "TASKS",
    "OFFERS",
    "WITHDRAWALS",
    "PAYOUTS",
    "ACCOUNT",
    "ACHIEVEMENTS",
    "SUPPORT",
  ]);
  const allowedRoutes = new Set([
    "home",
    "tasks",
    "rewards",
    "wallet",
    "notifications",
    "help_support",
    "withdraw",
  ]);

  const title = (body.title ?? "").trim().slice(0, 120);
  const messageBody = (body.body ?? "").trim().slice(0, 500);
  if (!title || !messageBody) {
    return jsonResponse({ error: "Both title and body are required." }, 400);
  }
  const normalizedCategory = (body.category ?? "OFFERS").trim().toUpperCase();
  const category = allowedCategories.has(normalizedCategory) ? normalizedCategory : "OFFERS";
  const normalizedRoute = (body.route ?? "notifications").trim().toLowerCase();
  const route = allowedRoutes.has(normalizedRoute) ? normalizedRoute : "notifications";

  const adminClient = createClient(supabaseUrl, serviceKey);
  let tokenQuery = adminClient
    .from("device_tokens")
    .select("id, user_id, token")
    .eq("is_active", true);

  if (body.user_id) {
    tokenQuery = tokenQuery.eq("user_id", body.user_id);
  }

  const { data: tokens, error: tokenErr } = await tokenQuery;
  if (tokenErr) {
    return jsonResponse({ error: `Failed to fetch active device tokens: ${tokenErr.message}` }, 500);
  }
  if (!tokens || tokens.length === 0) {
    return jsonResponse({ sent: 0, failed: 0, deactivated: 0, message: "No active device tokens." });
  }

  const accessToken = await getFcmAccessToken(fcmClientEmail, fcmPrivateKey);
  const fcmUrl = `https://fcm.googleapis.com/v1/projects/${fcmProjectId}/messages:send`;

  let sent = 0;
  let failed = 0;
  let deactivated = 0;
  let deliveryLogErrors = 0;

  for (const row of tokens) {
    const res = await fetch(fcmUrl, {
      method: "POST",
      headers: {
        Authorization: `Bearer ${accessToken}`,
        "Content-Type": "application/json",
      },
      body: JSON.stringify({
        message: {
          token: row.token,
          notification: { title, body: messageBody },
          data: { category, route },
        },
      }),
    });

    if (res.ok) {
      sent++;
      const { error: logErr } = await adminClient.from("notification_deliveries").insert({
        campaign_id: body.campaign_id ?? null,
        user_id: row.user_id,
        token_id: row.id,
        status: "SENT",
      });
      if (logErr) deliveryLogErrors++;
    } else {
      const errText = await res.text();
      const isInvalidToken =
        errText.includes("UNREGISTERED") || errText.includes("INVALID_ARGUMENT");
      if (isInvalidToken) {
        deactivated++;
        await adminClient.from("device_tokens").update({ is_active: false }).eq("id", row.id);
      } else {
        failed++;
      }
      const { error: logErr } = await adminClient.from("notification_deliveries").insert({
        campaign_id: body.campaign_id ?? null,
        user_id: row.user_id,
        token_id: row.id,
        status: isInvalidToken ? "TOKEN_INVALID" : "FAILED",
        error_code: String(res.status),
        error_message: errText.slice(0, 500),
      });
      if (logErr) deliveryLogErrors++;
    }
  }

  return jsonResponse({
    sent,
    failed,
    deactivated,
    delivery_log_errors: deliveryLogErrors,
    total: tokens.length,
  });
});
