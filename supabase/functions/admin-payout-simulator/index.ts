// Amberly Edge Function: Payout Review Processor (Simulated Lock Mode)
// Strictly enforces:
//   * Explicit server-side JWT verification via supabase.auth.getUser()
//   * Backend RBAC check (WITHDRAWALS_REVIEW) via admin_review_withdrawal RPC
//   * REAL_PAYMENTS_ENABLED hard-locked to false until provider selection & approval

import { createClient } from "https://esm.sh/@supabase/supabase-js@2";

const REAL_PAYMENTS_ENABLED = Deno.env.get("REAL_PAYMENTS_ENABLED") === "true";
const JSON_HEADERS = { "Content-Type": "application/json" };
const UUID_REGEX = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

Deno.serve(async (req) => {
  if (req.method !== "POST") {
    return new Response(JSON.stringify({ error: "Method not allowed" }), {
      status: 405,
      headers: JSON_HEADERS,
    });
  }

  // Fail closed if someone toggles the env flag without deploying a verified provider module.
  if (REAL_PAYMENTS_ENABLED) {
    return new Response(
      JSON.stringify({
        error: "Real payout provider is not activated in this deployment. External payouts remain locked off.",
      }),
      { status: 503, headers: JSON_HEADERS },
    );
  }

  const authHeader = req.headers.get("Authorization");
  if (!authHeader?.startsWith("Bearer ")) {
    return new Response(JSON.stringify({ error: "Missing Bearer Authorization header" }), {
      status: 401,
      headers: JSON_HEADERS,
    });
  }

  const supabaseUrl = Deno.env.get("SUPABASE_URL") ?? "";
  const supabasePublishableKey = Deno.env.get("SUPABASE_PUBLISHABLE_KEY") ?? "";
  if (!supabaseUrl || !supabasePublishableKey) {
    return new Response(
      JSON.stringify({ error: "Server configuration missing SUPABASE_URL or SUPABASE_PUBLISHABLE_KEY" }),
      { status: 500, headers: JSON_HEADERS },
    );
  }

  // User-scoped client verifies caller JWT and enforces RLS + backend RPC RBAC.
  const supabase = createClient(supabaseUrl, supabasePublishableKey, {
    global: { headers: { Authorization: authHeader } },
  });

  const { data: userData, error: userError } = await supabase.auth.getUser();
  if (userError || !userData?.user) {
    return new Response(JSON.stringify({ error: "Invalid or expired session token" }), {
      status: 401,
      headers: JSON_HEADERS,
    });
  }

  const body = await req.json().catch(() => null);
  const requestId = typeof body?.request_id === "string" ? body.request_id.trim() : "";
  if (!UUID_REGEX.test(requestId) || typeof body?.approve !== "boolean") {
    return new Response(JSON.stringify({ error: "Invalid request payload: UUID request_id and boolean approve required." }), {
      status: 400,
      headers: JSON_HEADERS,
    });
  }

  const note = typeof body?.note === "string" ? body.note.slice(0, 500) : "";

  const { data, error } = await supabase.rpc("admin_review_withdrawal", {
    p_request_id: requestId,
    p_approve: body.approve,
    p_note: note,
  });

  if (error) {
    return new Response(JSON.stringify({ error: error.message }), {
      status: 403,
      headers: JSON_HEADERS,
    });
  }

  return new Response(
    JSON.stringify({
      ...data,
      mode: "PROVIDER_INACTIVE_REVIEW",
      real_payments_enabled: false,
    }),
    { status: 200, headers: JSON_HEADERS },
  );
});
