# Full Telegram Client Migration — Status

## Target

Roshdgram must use the complete Telegram Android client source as its UI and application foundation, while using **only Roshdgram-owned services** for identity, profiles, conversations, messages, media, and notifications.

The Android package must be built for `arm64-v8a`. A multi-megabyte APK is expected because it contains the real Android client and native components; APK size alone is not proof that Telegram networking has been removed.

## Current baseline

This branch is based on the full Telegram-derived source tree and retains the native submodules required by the Android client. The existing Roshdgram Supabase/Cloudflare Java clients are an initial backend transport layer only.

The migration is **not complete**. In particular, the following Telegram-dependent paths still need to be replaced or isolated before an installable Roshdgram APK can be published:

- Login and account/session state currently depend on Telegram's application flow.
- `ConnectionsManager` and the native `tgnet` layer still implement Telegram MTProto networking.
- Dialog, contact, message, upload/download, and notification controllers still assume Telegram data models and services.
- The Roshdgram API client is not yet the complete data source for the Telegram-derived UI.

## Build validation

The workflow `.github/workflows/full-client-compile-check.yml` compiles the full Telegram-derived Android application for the ARM64 flavor. It is a compile check only and deliberately does not publish an APK while Telegram networking remains active.

## Release gate

Do not publish an APK as Roshdgram until all of these are true:

1. Email/code authentication and persistent Roshdgram sessions replace Telegram login.
2. The app cannot initialize or contact Telegram MTProto/DC endpoints.
3. Dialogs, profiles, contacts, and direct messages use Roshdgram APIs and RLS-protected backend access.
4. Media upload/download and push notifications use Roshdgram-owned infrastructure.
5. A clean ARM64 build installs and passes smoke tests without Telegram credentials or Telegram network access.

## Licensing

This project contains code derived from Telegram for Android. Keep the upstream license and copyright notices, publish corresponding source changes, and do not use Telegram's name or standard logo in a way that suggests this is an official Telegram app.
