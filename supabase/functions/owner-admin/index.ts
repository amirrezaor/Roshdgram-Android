import "jsr:@supabase/functions-js/edge-runtime.d.ts";
import { createClient } from "https://esm.sh/@supabase/supabase-js@2.49.1";

const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};

Deno.serve(async (req: Request) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: cors });
  if (req.method !== "POST") return Response.json({ error: "method_not_allowed" }, { status: 405, headers: cors });

  const url = Deno.env.get("SUPABASE_URL");
  const anon = Deno.env.get("SUPABASE_ANON_KEY");
  const service = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
  if (!url || !anon || !service) return Response.json({ error: "server_not_configured" }, { status: 500, headers: cors });

  const authHeader = req.headers.get("Authorization") ?? "";
  const userClient = createClient(url, anon, {
    global: { headers: { Authorization: authHeader } },
    auth: { persistSession: false, autoRefreshToken: false },
  });
  const { data: authData, error: authError } = await userClient.auth.getUser();
  if (authError || !authData.user) return Response.json({ error: "unauthorized" }, { status: 401, headers: cors });

  const admin = createClient(url, service, { auth: { persistSession: false, autoRefreshToken: false } });
  const { data: actor, error: actorError } = await admin.from("profiles")
    .select("id,role,is_banned").eq("id", authData.user.id).maybeSingle();
  if (actorError || !actor || actor.role !== "owner" || actor.is_banned) {
    return Response.json({ error: "owner_only" }, { status: 403, headers: cors });
  }

  const body = await req.json().catch(() => ({}));
  const action = String(body.action ?? "");

  try {
    if (action === "list_users") {
      const { data, error } = await admin.from("profiles")
        .select("id,username,display_name,telegram_username,role,is_verified,is_premium,premium_until,is_banned,created_at")
        .order("created_at", { ascending: false }).limit(250);
      if (error) throw error;
      return Response.json({ users: data }, { headers: { ...cors, "Cache-Control": "no-store" } });
    }

    if (action === "update_user") {
      const targetId = String(body.target_id ?? "");
      if (!targetId || targetId === actor.id) return Response.json({ error: "invalid_target" }, { status: 400, headers: cors });
      const { data: target, error: targetError } = await admin.from("profiles")
        .select("id,role").eq("id", targetId).maybeSingle();
      if (targetError || !target || target.role === "owner") return Response.json({ error: "target_not_allowed" }, { status: 403, headers: cors });

      const patch: Record<string, unknown> = {};
      if (typeof body.is_verified === "boolean") patch.is_verified = body.is_verified;
      if (typeof body.is_premium === "boolean") patch.is_premium = body.is_premium;
      if (typeof body.is_banned === "boolean") patch.is_banned = body.is_banned;
      if (typeof body.role === "string") {
        if (!["user", "moderator", "admin"].includes(body.role)) return Response.json({ error: "invalid_role" }, { status: 400, headers: cors });
        patch.role = body.role;
      }
      if (body.premium_until === null || typeof body.premium_until === "string") patch.premium_until = body.premium_until;
      if (patch.is_premium === false) patch.premium_until = null;
      if (Object.keys(patch).length === 0) return Response.json({ error: "no_changes" }, { status: 400, headers: cors });

      const { data, error } = await admin.from("profiles").update(patch).eq("id", targetId)
        .select("id,username,display_name,telegram_username,role,is_verified,is_premium,premium_until,is_banned").single();
      if (error) throw error;
      await admin.from("admin_audit_logs").insert({
        actor_id: actor.id, target_user_id: targetId, action: "update_user",
        metadata: patch,
      });
      return Response.json({ user: data }, { headers: cors });
    }

    if (action === "list_reports") {
      const { data, error } = await admin.from("user_reports")
        .select("id,reporter_id,reported_user_id,message_id,reason,status,created_at,message:messages!user_reports_message_id_fkey(id,content,sender_id,recipient_id,created_at)")
        .order("created_at", { ascending: false }).limit(200);
      if (error) throw error;
      return Response.json({ reports: data }, { headers: { ...cors, "Cache-Control": "no-store" } });
    }

    if (action === "set_report_status") {
      const id = String(body.report_id ?? "");
      const status = String(body.status ?? "");
      if (!id || !["open", "reviewing", "resolved", "dismissed"].includes(status)) {
        return Response.json({ error: "invalid_report_update" }, { status: 400, headers: cors });
      }
      const { data, error } = await admin.from("user_reports").update({ status }).eq("id", id)
        .select("id,status").single();
      if (error) throw error;
      await admin.from("admin_audit_logs").insert({
        actor_id: actor.id, action: "set_report_status",
        metadata: { report_id: id, status },
      });
      return Response.json({ report: data }, { headers: cors });
    }

    if (action === "list_groups_channels") {
      const [groups, channels] = await Promise.all([
        admin.from("chat_groups").select("id,title,description,created_by,is_private,created_at").order("created_at", { ascending: false }).limit(200),
        admin.from("channels").select("id,title,description,created_by,is_private,created_at").order("created_at", { ascending: false }).limit(200),
      ]);
      if (groups.error) throw groups.error;
      if (channels.error) throw channels.error;
      return Response.json({ groups: groups.data, channels: channels.data }, { headers: cors });
    }

    if (action === "create_group" || action === "create_channel") {
      const title = String(body.title ?? "").trim();
      const description = String(body.description ?? "").trim();
      const isPrivate = body.is_private !== false;
      if (title.length < 2 || title.length > 80 || description.length > 500) {
        return Response.json({ error: "invalid_group_or_channel" }, { status: 400, headers: cors });
      }
      const table = action === "create_group" ? "chat_groups" : "channels";
      const { data, error } = await admin.from(table).insert({
        title, description, is_private: isPrivate, created_by: actor.id,
      }).select("id,title,description,is_private,created_at").single();
      if (error) throw error;
      const membershipTable = action === "create_group" ? "group_members" : "channel_members";
      const membership = await admin.from(membershipTable).insert({
        [action === "create_group" ? "group_id" : "channel_id"]: data.id,
        user_id: actor.id,
        member_role: "admin",
      });
      if (membership.error) {
        await admin.from(table).delete().eq("id", data.id);
        throw membership.error;
      }
      await admin.from("admin_audit_logs").insert({
        actor_id: actor.id, action, metadata: { id: data.id, title },
      });
      return Response.json({ item: data }, { status: 201, headers: cors });
    }

    if (action === "list_audit_logs") {
      const { data, error } = await admin.from("admin_audit_logs")
        .select("id,actor_id,target_user_id,action,metadata,created_at")
        .order("created_at", { ascending: false }).limit(100);
      if (error) throw error;
      return Response.json({ logs: data }, { headers: cors });
    }

    return Response.json({ error: "unknown_action" }, { status: 400, headers: cors });
  } catch (error) {
    return Response.json({ error: "admin_action_failed", detail: String(error?.message ?? error) }, { status: 400, headers: cors });
  }
});
