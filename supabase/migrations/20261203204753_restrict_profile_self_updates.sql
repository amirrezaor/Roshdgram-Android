REVOKE UPDATE ON TABLE public.profiles FROM authenticated;
GRANT UPDATE (username, display_name, avatar_url, bio) ON TABLE public.profiles TO authenticated;
