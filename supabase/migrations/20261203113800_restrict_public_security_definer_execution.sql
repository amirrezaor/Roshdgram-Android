-- Restrict exposed SECURITY DEFINER helpers to the roles that need them.
-- handle_new_user is invoked by the auth.users trigger; clients must not call it as RPC.
revoke execute on function public.handle_new_user() from public, anon, authenticated;

-- These helpers are referenced by RLS policies and therefore remain executable
-- by authenticated sessions. Anonymous clients do not need them.
revoke execute on function public.is_channel_admin(uuid) from public, anon;
grant execute on function public.is_channel_admin(uuid) to authenticated, service_role;

revoke execute on function public.is_channel_member(uuid) from public, anon;
grant execute on function public.is_channel_member(uuid) to authenticated, service_role;

revoke execute on function public.is_group_admin(uuid) from public, anon;
grant execute on function public.is_group_admin(uuid) to authenticated, service_role;

revoke execute on function public.is_group_member(uuid) from public, anon;
grant execute on function public.is_group_member(uuid) to authenticated, service_role;

revoke execute on function public.is_owner() from public, anon;
grant execute on function public.is_owner() to authenticated, service_role;

revoke execute on function public.is_staff() from public, anon;
grant execute on function public.is_staff() to authenticated, service_role;
