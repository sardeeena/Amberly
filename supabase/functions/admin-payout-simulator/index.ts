// Amberly Edge Function: Simulated Payout Processor
// Strictly enforces:
//   * Verified JWT caller with WITHDRAWALS_REVIEW permission
//   * REAL_PAYMENTS_ENABLED hard-locked to false (no external payment gateways!)

import { createClient } from "https://esm.sh/@supabase/supabase-js@2";

const REAL_PAYMENTS_ENABLED = Deno.env.get("REAL_PAYMENTS_ENABLED") === "true";

Deno.serve(async (req) => {
  if (req.method !== "POST") {
    return new Response(JSON.stringify({ error: "Method not allowed" }), {
      status: 405,
      headers: { "Content-Type": "application/json" },
    });
  }

  if (REAL_PAYMENTS_ENABLED) {
    return new Response(
      JSON.stringify({ error: "Real payments are explicitly disabled in this build." }),
      { status: 403, headers: { "Content-Type": "application/json" } },
    );
  }

  const authHeader = req.headers.get("Authorization");
  if (!authHeader) {
    return new Response(JSON.stringify({ error: "Missing Authorization header" }), {
      status: 401,
      headers: { "Content-Type": "application/json" },
    });
  }

  const supabaseUrl = Deno.env.get("SUPABASE_URL") ?? "";
  const supabasePublishableKey = Deno.env.get("SUPABASE_PUBLISHABLE_KEY") ?? "";
  if (!supabaseUrl || !supabasePublishableKey) {
    return new Response(
      JSON.stringify({ error: "Server configuration missing SUPABASE_URL or SUPABASE_PUBLISHABLE_KEY" }),
      { status: 500, headers: { "Content-Type": "application/json" } },
    );
  }

  // User-scoped client verifies caller JWT and enforces RLS + backend RPC RBAC.
  const supabase = createClient(supabaseUrl, supabasePublishableKey, {
    global: { headers: { Authorization: authHeader } },
  });

  const body = await req.json().catch(() => null);
  if (!body?.request_id || typeof body?.approve !== "boolean") {
    return new Response(JSON.stringify({ error: "Invalid request payload" }), {
      status: 400,
      headers: { "Content-Type": "application/json" },
    });
  }

  const { data, error } = await supabase.rpc("admin_review_withdrawal", {
    p_request_id: body.request_id,
    p_approve: body.approve,
    p_note: typeof body.note === "string" ? body.note : "",
  });

  if (error) {
    return new Response(JSON.stringify({ error: error.message }), {
      status: 403,
      headers: { "Content-Type": "application/json" },
    });
  }

  return new Response(
    JSON.stringify({ ...data, mode: "SIMULATED_ONLY" }),
    { status: 200, headers: { "Content-Type": "application/json" } },
  );
});
