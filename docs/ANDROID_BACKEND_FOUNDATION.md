# Roshdgram Android backend foundation

This branch now contains the first isolated Android-side Supabase Auth client.

## Configuration

Add these entries to the local, untracked `local.properties` file:

```properties
SUPABASE_URL=https://oebghdluwthxfbrjfqgh.supabase.co
SUPABASE_ANON_KEY=your-public-anon-or-publishable-key
ROSHDGRAM_WORKER_URL=https://your-worker.example.workers.dev
```

For CI builds, pass the same values through protected GitHub Actions secrets and generate the Gradle properties at build time. Do not commit `local.properties`.

Only the Supabase anon/publishable key may be shipped in the Android app. It is not a secret; access must be constrained by Postgres Row Level Security. Never put a Supabase service-role key, Cloudflare API token, or other privileged credential in the APK or repository.

## First implemented slice

- `BackendConfig` exposes the configured public Supabase URL/key and optional Cloudflare Worker base URL.
- `SupabaseAuthClient` implements asynchronous email sign-up and password sign-in over Supabase Auth REST.
- Network calls run off the main thread; callbacks return on the Android main thread.
- Telegram login, MTProto, message storage, and existing account flows are unchanged.

## Current limitations

This is backend plumbing, not a finished migration. The existing Telegram login screen and Telegram message controllers are not yet wired to this client. Auth session persistence/refresh, profile creation, RLS verification, messaging APIs, realtime subscriptions, media uploads, push notifications, and end-to-end build/device tests remain to be implemented before Telegram transport can be safely retired.

## Cloudflare state

The Cloudflare account already contains a Worker named `roshdgram-api`. Its current script exposes a health route and proxies `/rest/v1/*` requests to the configured Supabase project. Its control-plane settings show a Supabase URL binding and a publishable-key secret binding. The public worker endpoint could not be verified from this execution environment, so treat external reachability as unconfirmed.

R2 provisioning was attempted for a private media bucket named `roshdgram-media`, but Cloudflare returned error 10042 because R2 has not yet been enabled for the account. No bucket was created. Enable R2 in the Cloudflare dashboard before retrying; keep public object access disabled and serve media through authenticated/signed flows.

## Supabase session and database security

The Android backend package includes AES-GCM encrypted session persistence using an Android Keystore key, refresh-token renewal, a valid-access-token helper, and local-first sign-out. Signup responses without tokens (for example, when email confirmation is required) are not treated as an authenticated session.

The existing Supabase `on_auth_user_created` trigger already creates the matching profile row. The Android app must not assign profile roles or create privileged profiles itself.

A database migration also restricted execution of exposed SECURITY DEFINER functions: the `handle_new_user()` trigger function is no longer callable through the public API roles, and the RLS helper functions are executable by authenticated/service roles rather than anonymous clients.

## One-to-one text message REST slice

`SupabaseMessageClient` now supports sending a direct text message and loading a direct conversation through PostgREST. It obtains a valid access token from the auth client, resolves the sender identity from the authenticated Supabase user endpoint, and relies on the existing RLS rules to enforce that `sender_id` matches `auth.uid()`. Conversation reads are limited to direct-message rows and capped at 200 per request.

This is REST-based request/response messaging only. Realtime subscriptions, delivery/read state, pagination cursors, attachments, and app UI wiring are not implemented yet.
