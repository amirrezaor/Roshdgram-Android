-- Restrict profile self-service edits to public profile fields only.
-- Authorization flags must only be changed by trusted server-side administration.
REVOKE UPDATE ON TABLE public.profiles FROM authenticated;
REVOKE UPDATE (id, username, display_name, avatar_url, bio, role, is_verified, is_premium, premium_until, is_banned, created_at, updated_at)
    ON TABLE public.profiles FROM authenticated;
GRANT UPDATE (username, display_name, avatar_url, bio)
    ON TABLE public.profiles TO authenticated;
