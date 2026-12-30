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
    // 2. Restrict profile immediately so concurrent financial ops are blocked.
    const { error: restrictErr } = await adminClient
      .from("profiles")
      .update({ account_status: "RESTRICTED", status_reason: "Account deletion in progress" })
      .eq("id", uid);
    if (restrictErr) {
      throw new Error(`Failed to restrict profile: ${restrictErr.message}`);
    }

    // 3. Remove FCM device tokens linked to this user completely.
    const { error: tokenDeleteErr } = await adminClient
      .from("device_tokens")
      .delete()
      .eq("user_id", uid);
    if (tokenDeleteErr) {
      throw new Error(`Failed to delete device tokens: ${tokenDeleteErr.message}`);
    }

    // 4. Archive anonymized financial records BEFORE deleting the auth user.
    // Abort immediately on any read/upsert error so immutable financial history is never lost.
    const { data: ledgerRows, error: ledgerReadErr } = await adminClient
      .from("wallet_ledger_entries")
      .select("id, amount_cents, fee_cents, points_delta, status, created_at")
      .eq("user_id", uid);
    if (ledgerReadErr) {
      throw new Error(`Failed to read wallet ledger for archival: ${ledgerReadErr.message}`);
    }

    if (ledgerRows && ledgerRows.length > 0) {
      const { error: ledgerArchiveErr } = await adminClient
        .from("retained_financial_records")
        .upsert(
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
      if (ledgerArchiveErr) {
        throw new Error(`Failed to archive wallet ledger records: ${ledgerArchiveErr.message}`);
      }
    }

    const { data: withdrawalRows, error: wdReadErr } = await adminClient
      .from("withdrawal_requests")
      .select("id, amount_cents, fee_cents, status, created_at")
      .eq("user_id", uid);
    if (wdReadErr) {
      throw new Error(`Failed to read withdrawal requests for archival: ${wdReadErr.message}`);
    }

    if (withdrawalRows && withdrawalRows.length > 0) {
      const { error: wdArchiveErr } = await adminClient
        .from("retained_financial_records")
        .upsert(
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
      if (wdArchiveErr) {
        throw new Error(`Failed to archive withdrawal records: ${wdArchiveErr.message}`);
      }
    }

    const { data: redemptionRows, error: redReadErr } = await adminClient
      .from("reward_redemptions")
      .select("id, points_spent, cash_converted_cents, status, created_at")
      .eq("user_id", uid);
    if (redReadErr) {
      throw new Error(`Failed to read reward redemptions for archival: ${redReadErr.message}`);
    }

    if (redemptionRows && redemptionRows.length > 0) {
      const { error: redArchiveErr } = await adminClient
        .from("retained_financial_records")
        .upsert(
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
      if (redArchiveErr) {
        throw new Error(`Failed to archive redemption records: ${redArchiveErr.message}`);
      }
    }

    // 5. Remove private support attachment objects owned by this user (`<uid>/<ticketId>/<file>`).
    const bucket = adminClient.storage.from("amberly-private-attachments");
    const { data: ticketFolders, error: folderListErr } = await bucket.list(uid, { limit: 100 });
    if (folderListErr) {
      throw new Error(`Failed to list private attachments: ${folderListErr.message}`);
    }
    const pathsToRemove: string[] = [];
    for (const entry of ticketFolders ?? []) {
      const subPath = `${uid}/${entry.name}`;
      if (entry.id) {
        pathsToRemove.push(subPath);
      } else {
        const { data: files, error: fileListErr } = await bucket.list(subPath, { limit: 100 });
        if (fileListErr) {
          throw new Error(`Failed to list attachment folder ${subPath}: ${fileListErr.message}`);
        }
        for (const f of files ?? []) {
          pathsToRemove.push(`${subPath}/${f.name}`);
        }
      }
    }
    if (pathsToRemove.length > 0) {
      const { error: removeErr } = await bucket.remove(pathsToRemove);
      if (removeErr) {
        throw new Error(`Failed to delete private attachments: ${removeErr.message}`);
      }
    }

    // 6. Write redacted audit trail before deleting the auth user.
    const { error: auditErr } = await adminClient.from("audit_logs").insert({
      actor_id: uid,
      actor_email: "deleted-user@redacted",
      action: "ACCOUNT_DELETED",
      target_type: "ACCOUNT",
      target_id: accountHash,
      details: {
        request_id: reqRow.id,
        reason,
        removed_attachments: pathsToRemove.length,
        archived_ledger_entries: ledgerRows?.length ?? 0,
        archived_withdrawals: withdrawalRows?.length ?? 0,
        archived_redemptions: redemptionRows?.length ?? 0,
      },
    });
    if (auditErr) {
      throw new Error(`Failed to record audit log: ${auditErr.message}`);
    }

    // 7. Delete Supabase Auth user (requires migration 20261230000800 ON DELETE SET NULL guards
    //    so immutable ledger/audit rows survive cleanly with NULL user_id/actor_id).
    const { error: deleteErr } = await adminClient.auth.admin.deleteUser(uid);
    if (deleteErr) {
      throw new Error(`auth.admin.deleteUser failed: ${deleteErr.message}`);
    }

    const completedAt = new Date().toISOString();
    const { error: statusUpdateErr } = await adminClient
      .from("account_deletion_requests")
      .update({ status: "COMPLETED", completed_at: completedAt, error_message: null })
      .eq("id", reqRow.id);
    if (statusUpdateErr) {
      console.error("Auth user deleted, but failed to update deletion request row:", statusUpdateErr.message);
    }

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
