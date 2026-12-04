# Roshdgram Android — independent backend v1

## Intended architecture

- Android client UI is based on the Telegram Android source tree.
- Account creation and login use Supabase Auth through the Roshdgram Cloudflare Worker.
- Profiles and direct messages use the Roshdgram Supabase PostgREST API.
- Telegram MTProto is not the Roshdgram backend and must not be used for account, chat, contact, message, upload, or sync operations.

Worker base URL: `https://roshdgram-api.saelin-bot.workers.dev`

## Current backend contract

- `POST /auth/v1/signup`: email/password registration. User metadata may include `username` and `display_name`.
- `POST /auth/v1/token?grant_type=password`: login to an existing account. Do not call signup as a login fallback.
- `GET /rest/v1/profiles`: read profile data with the user's access token.
- `PATCH /rest/v1/profiles?id=eq.<user-id>`: set the username after authentication. A uniqueness conflict is a real username collision and must be shown as such.
- `GET /rest/v1/messages`: load direct messages between two profile IDs.
- `POST /rest/v1/messages`: send a direct text message.

The Worker injects the Supabase publishable key. The Android app must never contain a Supabase service-role/secret key.

## Scope reduction

The lite client must not expose group creation or channel creation. The existing database tables are intentionally left untouched; removing UI entry points must not delete existing data or schema.

## Important migration status

This branch adds the first Android-side HTTP client and removes the ordinary New Group entry point from the dialogs menu. This is a migration foundation, not a finished replacement of Telegram's transport.

The upstream source still contains Telegram MTProto/native networking and phone-based login code. Before calling the APK independent, the app entry/login flow, dialogs, chat history, message send/edit/delete, contacts, media upload/download, notifications, and background sync must all be switched to Roshdgram APIs. Do not ship a build as independent while any of those paths still call Telegram's servers.

## Session and security requirements

- Keep access/refresh tokens in Android Keystore-backed storage when session persistence is integrated.
- Never log passwords, access tokens, refresh tokens, or email verification codes.
- Keep Supabase RLS enabled and enforce sender/recipient ownership in database policies.
- Username availability must be checked separately from email account existence.
- Existing account login must call the token endpoint, not signup.
