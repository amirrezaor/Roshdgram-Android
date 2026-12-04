import "jsr:@supabase/functions-js/edge-runtime.d.ts";
import { createClient } from "https://esm.sh/@supabase/supabase-js@2.49.1";

const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};

const OWNER_TELEGRAM_USERNAME = "amirreza777or";

Deno.serve(async (req: Request) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: cors });
  if (req.method !== "POST") {
    return Response.json({ error: "method_not_allowed" }, { status: 405, headers: cors });
  }

  const supabaseUrl = Deno.env.get("SUPABASE_URL");
  const anonKey = Deno.env.get("SUPABASE_ANON_KEY");
  const serviceRoleKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
  if (!supabaseUrl || !anonKey || !serviceRoleKey) {
    return Response.json({ error: "server_not_configured" }, { status: 500, headers: cors });
  }

  const authHeader = req.headers.get("Authorization") ?? "";
  const userClient = createClient(supabaseUrl, anonKey, {
    global: { headers: { Authorization: authHeader } },
    auth: { persistSession: false, autoRefreshToken: false },
  });
  const { data: authData, error: authError } = await userClient.auth.getUser();
  if (authError || !authData.user || !authData.user.is_anonymous) {
    return Response.json({ error: "unauthorized" }, { status: 401, headers: cors });
  }

  const body = await req.json().catch(() => ({}));
  const code = String(body.code ?? "").trim();
  const rawTelegram = String(body.telegram_username ?? "").trim();
  const telegramUsername = rawTelegram.replace(/^@/, "").toLowerCase();

  if (![60, 70].includes(code.length) || !/^[a-z0-9_]{5,32}$/.test(telegramUsername)) {
    return Response.json({ error: "invalid_input" }, { status: 400, headers: cors });
  }

  const digest = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(code));
  const codeHash = Array.from(new Uint8Array(digest))
    .map((b) => b.toString(16).padStart(2, "0")).join("");

  const admin = createClient(supabaseUrl, serviceRoleKey, {
    auth: { persistSession: false, autoRefreshToken: false },
  });

  const { data: codeRow, error: lookupError } = await admin
    .from("access_codes")
    .select("id, role, redeemed_by")
    .eq("code_hash", codeHash)
    .maybeSingle();

  if (lookupError || !codeRow || codeRow.redeemed_by) {
    return Response.json({ error: "invalid_or_used_code" }, { status: 403, headers: cors });
  }
  if ((codeRow.role === "owner" && code.length !== 70) ||
      (codeRow.role === "user" && code.length !== 60)) {
    return Response.json({ error: "wrong_code_type" }, { status: 403, headers: cors });
  }

  if (codeRow.role === "owner" && telegramUsername !== OWNER_TELEGRAM_USERNAME) {
    return Response.json({ error: "owner_telegram_mismatch" }, { status: 403, headers: cors });
  }
  if (codeRow.role !== "owner" && telegramUsername === OWNER_TELEGRAM_USERNAME) {
    return Response.json({ error: "reserved_telegram_username" }, { status: 403, headers: cors });
  }

  const username = codeRow.role === "owner" ? "amirreza" : telegramUsername;
  const displayName = codeRow.role === "owner" ? "Amirreza" : telegramUsername;
  const telegramHandle = "@" + telegramUsername;

  const { data: claimed, error: claimError } = await admin
    .from("access_codes")
    .update({ redeemed_by: authData.user.id, redeemed_at: new Date().toISOString() })
    .eq("id", codeRow.id)
    .is("redeemed_by", null)
    .select("id")
    .maybeSingle();

  if (claimError || !claimed) {
    return Response.json({ error: "already_redeemed" }, { status: 409, headers: cors });
  }

  const { data: profile, error: profileError } = await admin
    .from("profiles")
    .insert({
      id: authData.user.id,
      username,
      display_name: displayName,
      telegram_username: telegramHandle,
      role: codeRow.role === "owner" ? "owner" : "user",
    })
    .select("id, username, display_name, telegram_username, role")
    .single();

  if (profileError) {
    await admin.from("access_codes")
      .update({ redeemed_by: null, redeemed_at: null })
      .eq("id", codeRow.id)
      .eq("redeemed_by", authData.user.id);
    const status = profileError.code === "23505" ? 409 : 400;
    const error = profileError.code === "23505" ? "telegram_username_already_registered" : "profile_creation_failed";
    return Response.json({ error }, { status, headers: cors });
  }

  return Response.json(profile, {
    status: 201,
    headers: { ...cors, "Content-Type": "application/json", "Cache-Control": "no-store" },
  });
});
