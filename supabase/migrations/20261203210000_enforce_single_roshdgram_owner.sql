CREATE OR REPLACE FUNCTION public.guard_reserved_owner_username()
RETURNS trigger
LANGUAGE plpgsql
SET search_path TO ''
AS $function$
BEGIN
  IF lower(coalesce(NEW.username, '')) = 'amirreza' AND NEW.role <> 'owner' THEN
    RAISE EXCEPTION 'This username is reserved for the owner.' USING errcode = '23505';
  END IF;

  IF NEW.role = 'owner' AND lower(coalesce(NEW.username, '')) <> 'amirreza' THEN
    RAISE EXCEPTION 'The owner account must use the reserved username.' USING errcode = '23514';
  END IF;

  RETURN NEW;
END;
$function$;

CREATE UNIQUE INDEX IF NOT EXISTS profiles_single_owner_idx
ON public.profiles ((role))
WHERE role = 'owner';
