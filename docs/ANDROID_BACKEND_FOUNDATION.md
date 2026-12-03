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
