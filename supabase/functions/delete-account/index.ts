// Trusted server-side account deletion Edge Function.
// - Verifies caller JWT (`auth.getUser()`).
// - Requires explicit confirmation phrase: "DELETE MY ACCOUNT".
// - Records `account_deletion_requests` with status REQUESTED -> COMPLETED | FAILED.
// - Archives anonymized financial ledger/withdrawal/redemption records into append-only
//   `retained_financial_records` BEFORE deleting the auth user so immutable audit history survives.
// - Uses server-only `SUPABASE_SERVICE_ROLE_KEY` (or `SUPABASE_SECRET_KEY`). Never embedded in Android.

import { createClient } from "https://esm.sh/@supabase/supabase-js@2.49.4";

const EXPECTED_PHRASE = "DELETE MY ACCOUNT";

async function sha256Hex(input: string): Promise<string> {
  const bytes = new TextEncoder().encode(input);
  const digest = await crypto.subtle.digest("SHA-256", bytes);
  return Array.from(new Uint8Array(digest))
    .map((b) => b.toString(16).padStart(2, "0"))
    .join("");
}

function jsonResponse(body: Record<string, unknown>, status = 200): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { "Content-Type": "application/json" },
  });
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

  if (!supabaseUrl || !serviceKey || !publishableKey) {
    return jsonResponse(
      { error: "Server credentials are not configured for account deletion." },
      503,
    );
  }

  const authHeader = req.headers.get("Authorization") ?? "";
  if (!authHeader.startsWith("Bearer ")) {
    return jsonResponse({ error: "Missing Bearer authorization token." }, 401);
  }

  let payload: { confirm_phrase?: string; reason?: string } = {};
  try {
    payload = await req.json();
  } catch {
    return jsonResponse({ error: "Invalid JSON body." }, 400);
  }

  if ((payload.confirm_phrase ?? "").trim() !== EXPECTED_PHRASE) {
    return jsonResponse(
      { error: `Confirmation phrase must equal "${EXPECTED_PHRASE}".` },
      400,
    );
  }

  const callerClient = createClient(supabaseUrl, publishableKey, {
    global: { headers: { Authorization: authHeader } },
  });
  const { data: userData, error: userErr } = await callerClient.auth.getUser();
  if (userErr || !userData.user) {
    return jsonResponse({ error: "Invalid or expired session." }, 401);
  }

  const uid = userData.user.id;
  const reason = (payload.reason ?? "User requested account deletion").trim().slice(0, 500);
  const accountHash = await sha256Hex(`amberly:${uid}`);
  const adminClient = createClient(supabaseUrl, serviceKey);

  // 1. Insert REQUESTED record first so failures are tracked accurately.
  const { data: reqRow, error: reqInsertErr } = await adminClient
    .from("account_deletion_requests")
    .insert({
      user_id: uid,
      account_hash: accountHash,
      status: "REQUESTED",
      reason,
    })
    .select("id, requested_at")
    .single();

  if (reqInsertErr || !reqRow) {
    return jsonResponse(
      { error: `Failed to log deletion request: ${reqInsertErr?.message ?? "unknown"}` },
      500,
    );
  }

  try {
    // 2. Restrict profile immediately and deactivate push tokens.
    await adminClient
      .from("profiles")
      .update({ account_status: "RESTRICTED", status_reason: "Account deletion in progress" })
      .eq("id", uid);

    await adminClient
      .from("device_tokens")
      .update({ is_active: false })
      .eq("user_id", uid);

    // 3. Archive anonymized financial records so immutable ledger history is preserved.
    const { data: ledgerRows } = await adminClient
      .from("wallet_ledger_entries")
      .select("id, amount_cents, fee_cents, points_delta, status, created_at")
      .eq("user_id", uid);

    if (ledgerRows && ledgerRows.length > 0) {
      await adminClient.from("retained_financial_records").upsert(
        ledgerRows.map((row) => ({
          account_hash: accountHash,
          source_table: "wallet_ledger_entries",
          source_id: row.id,
          amount_cents: row.amount_cents ?? 0,
          fee_cents: row.fee_cents ?? 0,
          points_delta: row.points_delta ?? 0,
          status: row.status,
          recorded_at: row.created_at,
        })),
        { onConflict: "source_table,source_id", ignoreDuplicates: true },
      );
    }

    const { data: withdrawalRows } = await adminClient
      .from("withdrawal_requests")
      .select("id, amount_cents, fee_cents, status, created_at")
      .eq("user_id", uid);

    if (withdrawalRows && withdrawalRows.length > 0) {
      await adminClient.from("retained_financial_records").upsert(
        withdrawalRows.map((row) => ({
          account_hash: accountHash,
          source_table: "withdrawal_requests",
          source_id: row.id,
          amount_cents: row.amount_cents ?? 0,
          fee_cents: row.fee_cents ?? 0,
          points_delta: 0,
          status: row.status,
          recorded_at: row.created_at,
        })),
        { onConflict: "source_table,source_id", ignoreDuplicates: true },
      );
    }

    const { data: redemptionRows } = await adminClient
      .from("reward_redemptions")
      .select("id, points_spent, cash_converted_cents, status, created_at")
      .eq("user_id", uid);

    if (redemptionRows && redemptionRows.length > 0) {
      await adminClient.from("retained_financial_records").upsert(
        redemptionRows.map((row) => ({
          account_hash: accountHash,
          source_table: "reward_redemptions",
          source_id: row.id,
          amount_cents: row.cash_converted_cents ?? 0,
          fee_cents: 0,
          points_delta: -(row.points_spent ?? 0),
          status: row.status,
          recorded_at: row.created_at,
        })),
        { onConflict: "source_table,source_id", ignoreDuplicates: true },
      );
    }

    // 4. Write audit trail before deleting the auth user.
    await adminClient.from("audit_logs").insert({
      actor_id: uid,
      actor_email: "deleted-user@redacted",
      action: "ACCOUNT_DELETED",
      target_type: "ACCOUNT",
      target_id: accountHash,
      details: { request_id: reqRow.id, reason },
    });

    // 5. Delete Supabase Auth user (cascades profile; retained_financial_records remain intact).
    const { error: deleteErr } = await adminClient.auth.admin.deleteUser(uid);
    if (deleteErr) {
      throw new Error(`auth.admin.deleteUser failed: ${deleteErr.message}`);
    }

    const completedAt = new Date().toISOString();
    await adminClient
      .from("account_deletion_requests")
      .update({ status: "COMPLETED", completed_at: completedAt, error_message: null })
      .eq("id", reqRow.id);

    return jsonResponse({
      request_id: reqRow.id,
      status: "COMPLETED",
      requested_at: reqRow.requested_at,
      completed_at: completedAt,
    });
  } catch (err) {
    const message = err instanceof Error ? err.message : String(err);
    await adminClient
      .from("account_deletion_requests")
      .update({ status: "FAILED", error_message: message.slice(0, 500) })
      .eq("id", reqRow.id);

    return jsonResponse(
      {
        request_id: reqRow.id,
        status: "FAILED",
        requested_at: reqRow.requested_at,
        error: message,
      },
      500,
    );
  }
});
