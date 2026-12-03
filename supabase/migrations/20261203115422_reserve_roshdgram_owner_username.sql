-- Prevent ordinary users from claiming the reserved owner username.
create or replace function public.guard_reserved_owner_username()
returns trigger
language plpgsql
set search_path = ''
as $function$
begin
  if lower(coalesce(new.username, '')) = 'amirreza' and new.role <> 'owner' then
    raise exception 'This username is reserved.' using errcode = '23505';
  end if;
  return new;
end;
$function$;

revoke execute on function public.guard_reserved_owner_username() from public, anon, authenticated;

drop trigger if exists profiles_guard_reserved_owner_username on public.profiles;
create trigger profiles_guard_reserved_owner_username
before insert or update of username, role on public.profiles
for each row execute function public.guard_reserved_owner_username();
