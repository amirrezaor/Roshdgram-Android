-- Configure the single Roshdgram owner identity.
-- The owner is bound to the verified Supabase Auth user created for this exact email.
-- All other newly created accounts receive the ordinary user role.

insert into public.app_settings(key, value)
values ('owner_email', jsonb_build_object('email', 'awjaqyradamyrrda@gmail.com'))
on conflict (key) do update set value = excluded.value;

create or replace function public.handle_new_user()
returns trigger
language plpgsql
security definer
set search_path = ''
as $function$
declare
  configured_owner_email text;
  is_configured_owner boolean;
begin
  select value->>'email'
    into configured_owner_email
  from public.app_settings
  where key = 'owner_email';

  is_configured_owner := lower(coalesce(new.email, '')) = lower(coalesce(configured_owner_email, ''));

  insert into public.profiles(id, username, display_name, role)
  values (
    new.id,
    case when is_configured_owner then 'amirreza' else null end,
    coalesce(nullif(new.raw_user_meta_data->>'display_name', ''), split_part(coalesce(new.email, 'کاربر'), '@', 1)),
    case when is_configured_owner then 'owner' else 'user' end
  )
  on conflict (id) do update
    set username = case when is_configured_owner then 'amirreza' else public.profiles.username end,
        role = case when is_configured_owner then 'owner' else public.profiles.role end;

  return new;
end;
$function$;

-- This function is trigger-only; it must not be callable through the public Data API.
revoke execute on function public.handle_new_user() from public, anon, authenticated;
