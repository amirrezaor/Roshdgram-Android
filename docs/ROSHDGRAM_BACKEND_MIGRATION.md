# Roshdgram backend migration

## Goal
Replace Telegram MTProto services with Roshdgram-owned infrastructure. Keep the existing Telegram-derived UI temporarily, but do not ship a build that still authenticates against Telegram while presenting itself as an independent service.

## Target architecture
- Android client: Roshdgram application.
- Supabase Auth: account registration, sign-in, session refresh and account recovery.
- Supabase Postgres + RLS: profiles, direct messages, groups, channels, memberships, reports and admin settings.
- Supabase Realtime: message and membership updates; validate reconnect, ordering, duplicate delivery and offline sync.
- Cloudflare Workers: public API gateway for privileged operations, rate limits, abuse controls, signed upload/download URLs and webhooks.
- Cloudflare R2: user media and file objects. Keep object metadata and authorization in the backend; never expose storage credentials in the APK.
- Push: use a provider-neutral notification interface. Existing Firebase push delivery may remain temporarily as a transport, but Telegram push endpoints must be removed.

## Current verified state
- Supabase project oebghdluwthxfbrjfqgh is connected.
- Existing tables include profiles, chat_groups, group_members, channels, channel_members, messages, user_reports, admin_audit_logs and app_settings.
- RLS is enabled on the listed public tables.
- The current schema has no demonstrated end-to-end Android client integration yet.
- Supabase security advisor currently reports public execution grants on SECURITY DEFINER helper functions. Review and narrow EXECUTE grants before production use.
- Cloudflare account connection is available. No Worker or R2 bucket has been provisioned as part of this migration.
- Android source still contains Telegram's MTProto stack, including org.telegram.tgnet.ConnectionsManager, native jni/tgnet code, Telegram login flow and controllers built around TLRPC.

## Migration phases
1. Freeze production changes to the Telegram transport and create this isolated migration branch.
2. Harden Supabase policies and RPC grants; add missing schema for device sessions, message delivery/read state, attachments, blocks, and notification tokens as required by the agreed MVP.
3. Add a Roshdgram backend module using Supabase Auth and Postgres/Realtime. Store only the public Supabase URL and publishable/anon key in client configuration; never put service-role keys or Cloudflare API tokens in Android.
4. Provision a Cloudflare Worker with secrets configured outside Git, plus an R2 bucket and scoped upload/download flow.
5. Implement a thin vertical slice: sign-in, profile creation, one-to-one text message, realtime receive, offline persistence and push notification.
6. Implement groups/channels, media, message edits/deletes, moderation and admin controls.
7. Replace Telegram-specific screens/controllers and remove MTProto/native Telegram transport only after feature parity tests pass.
8. Build, test on multiple devices, perform security review, then release a migration build. Do not disable Telegram code in the production branch before this gate.

## Non-negotiable security rules
- Never ship Supabase service-role keys, Cloudflare API tokens, or R2 secrets in the Android app or repository.
- Enforce authorization in Postgres RLS and Worker endpoints; UI checks are not authorization.
- Validate sender identity from the authenticated session, not a client-supplied user ID.
- Apply rate limits, payload limits, upload size/type checks, abuse reporting and audit logging.
- Use private R2 objects and short-lived signed URLs for private media.
- Test direct messages, group membership, channel roles, blocked users and admin escalation against unauthorized access.

## First implementation milestone
Deliver an isolated backend foundation and a working authentication + direct-message vertical slice. This is the first point at which the Android app can be said to use Roshdgram infrastructure. Until then, the app still depends on Telegram's MTProto backend.