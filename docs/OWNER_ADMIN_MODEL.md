# Roshdgram Owner and Administration Model

## Identity
- The sole owner identity is the Supabase Auth account whose email is exactly `awjaqyradamyrrda@gmail.com`.
- Its profile username is `amirreza` and its role is `owner`.
- Ownership is attached to the immutable Supabase Auth UUID after account creation, not to a client-supplied username or user metadata.
- Every other account is created with the ordinary `user` role.
- Authentication is email-based only; phone-number login is not part of this design.

## Owner console
The Android client should show an Owner Console only when the authenticated UUID is the configured owner. The console is intended to provide:
- Find and manage users.
- Grant or revoke Premium, including an optional expiry.
- Grant or revoke the verified badge.
- Suspend/ban and restore accounts; remove a user from the app without confusing that action with deleting their identity permanently.
- Manage groups, channels, memberships, and moderators.
- Review user requests and reports, including requests for Premium or verification.
- Review administrative audit history and app-wide settings.

## User experience
- Ordinary users do not receive owner privileges or owner-only controls.
- Users can send a Premium or verification request to the owner through an in-app support/request flow.
- The owner reviews requests in the Owner Console and decides whether to approve or reject them.
- Premium and verification are granted by the owner; a client cannot grant these to itself.

## Security requirements
- Hiding owner controls in the UI is not authorization. Every privileged mutation must be checked server-side against the authenticated UUID and owner role.
- Never trust username, display name, user metadata, or client-provided role fields for authorization.
- Keep service-role credentials off Android clients. Use authenticated server-side functions and RLS.
- Record privileged actions in `admin_audit_logs` with actor, target, action, and timestamp.
- Protect the owner account from ordinary ban, role downgrade, or removal actions.
- Do not delete Auth users as a shortcut for ordinary moderation; use a reversible suspension/ban state unless permanent deletion is explicitly required.

## Implementation status
The Supabase owner-email setting and new-user trigger are configured by migration `20261203115339_set_roshdgram_owner_identity`. The owner account itself does not yet exist; it will receive the owner profile when this exact email registers and completes the configured email verification flow. The Android Owner Console and privileged server-side operations still need implementation and testing.
