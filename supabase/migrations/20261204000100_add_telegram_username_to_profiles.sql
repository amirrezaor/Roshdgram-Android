alter table public.profiles
  add column if not exists telegram_username text;

alter table public.profiles
  drop constraint if exists profiles_telegram_username_format;

alter table public.profiles
  add constraint profiles_telegram_username_format
  check (telegram_username is null or telegram_username ~ '^@[A-Za-z0-9_]{5,32}$');

create unique index if not exists profiles_telegram_username_unique
  on public.profiles (lower(telegram_username))
  where telegram_username is not null;
