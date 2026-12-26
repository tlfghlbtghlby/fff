-- برنامج «حلاقي»: البنية الكاملة والصلاحيات
create extension if not exists pgcrypto;

create table public.app_config (
  id int primary key default 1 check (id = 1),
  whatsapp text not null default '',
  telegram text not null default '',
  trial_days int not null default 15 check (trial_days between 0 and 365)
);
insert into public.app_config (id) values (1);

create table public.admins (email text primary key);

create table public.shops (
  id uuid primary key default gen_random_uuid(),
  owner_id uuid not null unique references auth.users(id) on delete cascade,
  slug text not null unique check (slug ~ '^[a-z0-9][a-z0-9-]{2,29}$'
     and slug not in ('app','admin','api','lib','vendor','book','assets','static','index','config','icons')),
  name text not null check (char_length(name) between 1 and 60),
  owner_name text not null default '' check (char_length(owner_name) <= 60),
  phone text not null default '' check (char_length(phone) <= 30),
  city text not null default '' check (char_length(city) <= 60),
  address text not null default '' check (char_length(address) <= 200),
  about text not null default '' check (char_length(about) <= 500),
  hours jsonb not null default
    '{"0":{"on":true,"from":"10:00","to":"22:00"},"1":{"on":true,"from":"10:00","to":"22:00"},"2":{"on":true,"from":"10:00","to":"22:00"},"3":{"on":true,"from":"10:00","to":"22:00"},"4":{"on":true,"from":"10:00","to":"22:00"},"5":{"on":true,"from":"14:00","to":"23:00"},"6":{"on":true,"from":"10:00","to":"22:00"}}',
  slot_min int not null default 30 check (slot_min between 5 and 120),
  min_notice_min int not null default 30 check (min_notice_min between 0 and 10080),
  max_days_ahead int not null default 14 check (max_days_ahead between 0 and 90),
  auto_confirm boolean not null default false,
  booking_open boolean not null default true,
  expires_at timestamptz not null,
  blocked boolean not null default false,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create table public.staff (
  id uuid primary key default gen_random_uuid(),
  shop_id uuid not null references public.shops(id) on delete cascade,
  name text not null check (char_length(name) between 1 and 60),
  active boolean not null default true,
  sort int not null default 0,
  updated_at timestamptz not null default now(),
  deleted_at timestamptz,
  unique (shop_id, id)
);

create table public.services (
  id uuid primary key default gen_random_uuid(),
  shop_id uuid not null references public.shops(id) on delete cascade,
  name text not null check (char_length(name) between 1 and 60),
  price numeric(12,0) not null default 0 check (price >= 0),
  duration_min int not null default 30 check (duration_min between 5 and 480),
  active boolean not null default true,
  sort int not null default 0,
  updated_at timestamptz not null default now(),
  deleted_at timestamptz
);

create table public.time_off (
  id uuid primary key default gen_random_uuid(),
  shop_id uuid not null references public.shops(id) on delete cascade,
  staff_id uuid,
  start_at timestamptz not null,
  end_at timestamptz not null check (end_at > start_at),
  note text not null default '' check (char_length(note) <= 200),
  updated_at timestamptz not null default now(),
  deleted_at timestamptz,
  foreign key (shop_id, staff_id) references public.staff(shop_id, id) on delete cascade
);

create table public.bookings (
  id uuid primary key default gen_random_uuid(),
  shop_id uuid not null references public.shops(id) on delete cascade,
  staff_id uuid not null,
  customer_name text not null check (char_length(customer_name) between 1 and 60),
  customer_phone text not null default '' check (char_length(customer_phone) <= 20),
  start_at timestamptz not null,
  end_at timestamptz not null check (end_at > start_at),
  service_ids uuid[] not null default '{}' check (cardinality(service_ids) <= 20),
  service_names text not null default '' check (char_length(service_names) <= 500),
  price numeric(12,0) not null default 0 check (price >= 0),
  status text not null default 'confirmed' check (status in ('pending','confirmed','done','cancelled','no_show')),
  source text not null default 'manual' check (source in ('manual','web')),
  note text not null default '' check (char_length(note) <= 300),
  public_token uuid not null default gen_random_uuid() unique,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  deleted_at timestamptz,
  foreign key (shop_id, staff_id) references public.staff(shop_id, id) on delete cascade
);

create table public.attempts (
  id bigint generated always as identity primary key,
  kind text not null, key text not null,
  at timestamptz not null default now()
);
create index attempts_idx on public.attempts (kind, key, at);

create index staff_sync on public.staff (shop_id, updated_at, id);
create index services_sync on public.services (shop_id, updated_at, id);
create index time_off_sync on public.time_off (shop_id, updated_at, id);
create index bookings_sync on public.bookings (shop_id, updated_at, id);
create index bookings_time on public.bookings (shop_id, staff_id, start_at);

create function public.touch() returns trigger language plpgsql set search_path = '' as $$
begin new.updated_at := clock_timestamp(); return new; end $$;
create trigger t_touch before insert or update on public.shops for each row execute function public.touch();
create trigger t_touch before insert or update on public.staff for each row execute function public.touch();
create trigger t_touch before insert or update on public.services for each row execute function public.touch();
create trigger t_touch before insert or update on public.time_off for each row execute function public.touch();
create trigger t_touch before insert or update on public.bookings for each row execute function public.touch();

-- ===== الصلاحيات =====
create function public.my_shop_id() returns uuid language sql stable security definer set search_path = '' as
$$ select id from public.shops where owner_id = auth.uid() $$;

create function public.my_shop_writable() returns boolean language sql stable security definer set search_path = '' as
$$ select exists(select 1 from public.shops where owner_id = auth.uid() and not blocked and expires_at > now()) $$;

create function public.is_admin() returns boolean language sql stable security definer set search_path = '' as
$$ select exists(select 1 from auth.users u join public.admins a on lower(a.email) = lower(u.email)
   where u.id = auth.uid() and u.email_confirmed_at is not null) $$;

alter table public.app_config enable row level security;
alter table public.admins enable row level security;
alter table public.shops enable row level security;
alter table public.staff enable row level security;
alter table public.services enable row level security;
alter table public.time_off enable row level security;
alter table public.bookings enable row level security;
alter table public.attempts enable row level security;

revoke all on all tables in schema public from anon, authenticated;

grant select on public.shops to authenticated;
grant update (slug,name,owner_name,phone,city,address,about,hours,slot_min,min_notice_min,max_days_ahead,auto_confirm,booking_open)
  on public.shops to authenticated;
create policy shops_read on public.shops for select to authenticated using (owner_id = (select auth.uid()));
create policy shops_write on public.shops for update to authenticated
  using (owner_id = (select auth.uid()) and (select public.my_shop_writable()))
  with check (owner_id = (select auth.uid()));

do $$
declare t text;
begin
  foreach t in array array['staff','services','time_off','bookings'] loop
    execute format('grant select, insert, update on public.%I to authenticated', t);
    execute format('create policy %I_read on public.%I for select to authenticated using (shop_id = (select public.my_shop_id()))', t, t);
    execute format('create policy %I_ins on public.%I for insert to authenticated with check (shop_id = (select public.my_shop_id()) and (select public.my_shop_writable()))', t, t);
    execute format('create policy %I_upd on public.%I for update to authenticated using (shop_id = (select public.my_shop_id()) and (select public.my_shop_writable())) with check (shop_id = (select public.my_shop_id()))', t, t);
  end loop;
end $$;

-- ===== حساب صاحب المحل =====
create function public.me() returns json language sql stable security definer set search_path = '' as $$
  select json_build_object(
    'shop', (select row_to_json(s) from public.shops s where s.owner_id = auth.uid()),
    'is_admin', public.is_admin(),
    'writable', public.my_shop_writable(),
    'contact', (select json_build_object('whatsapp', whatsapp, 'telegram', telegram) from public.app_config where id = 1),
    'now', now())
$$;

create function public.purge_trash() returns void language plpgsql security definer set search_path = '' as $$
declare sid uuid := public.my_shop_id(); lim timestamptz := now() - interval '30 days';
begin
  if sid is null then return; end if;
  delete from public.bookings where shop_id = sid and deleted_at < lim;
  delete from public.time_off where shop_id = sid and deleted_at < lim;
  delete from public.services where shop_id = sid and deleted_at < lim;
  -- الحلاق المحذوف يبقى إن كانت له حجوزات، حفاظاً على السجل
  delete from public.staff s where s.shop_id = sid and s.deleted_at < lim
    and not exists (select 1 from public.bookings b where b.staff_id = s.id);
end $$;

create function public.create_shop(p_user uuid, p_name text, p_owner text, p_phone text) returns uuid
language plpgsql security definer set search_path = '' as $$
declare v_id uuid; v_slug text; v_days int;
begin
  select trial_days into v_days from public.app_config where id = 1;
  loop
    v_slug := 'h-' || substr(replace(gen_random_uuid()::text, '-', ''), 1, 6);
    exit when not exists (select 1 from public.shops where slug = v_slug);
  end loop;
  insert into public.shops (owner_id, slug, name, owner_name, phone, expires_at)
  values (p_user, v_slug, p_name, p_owner, p_phone, now() + make_interval(days => v_days))
  returning id into v_id;
  insert into public.staff (shop_id, name) values (v_id, coalesce(nullif(p_owner, ''), 'الحلاق'));
  insert into public.services (shop_id, name, price, duration_min, sort) values
    (v_id, 'حلاقة شعر', 10000, 30, 1), (v_id, 'حلاقة لحية', 5000, 20, 2), (v_id, 'شعر ولحية', 13000, 45, 3);
  return v_id;
end $$;

create function public.hit_limit(p_kind text, p_key text, p_max int, p_window interval) returns boolean
language plpgsql security definer set search_path = '' as $$
declare n int;
begin
  perform pg_advisory_xact_lock(hashtext(p_kind || ':' || p_key));
  delete from public.attempts where at < now() - interval '2 days';
  select count(*) into n from public.attempts where kind = p_kind and key = p_key and at > now() - p_window;
  if n >= p_max then return true; end if;
  insert into public.attempts (kind, key) values (p_kind, p_key);
  return false;
end $$;

-- ===== الحجز العام (بلا تسجيل دخول) =====
create function public.norm_phone(p text) returns text language sql immutable set search_path = '' as $$
  select case
    when d ~ '^07[0-9]{9}$' then '964' || substr(d, 2)
    when d ~ '^009647[0-9]{9}$' then substr(d, 3)
    when d ~ '^7[0-9]{9}$' then '964' || d
    else d end
  from (select regexp_replace(translate(coalesce(p,''), '٠١٢٣٤٥٦٧٨٩', '0123456789'), '[^0-9]', '', 'g') d) x
$$;

create function public.free_slots(p_shop uuid, p_date date, p_duration int, p_staff uuid)
returns table (slot_time text, start_at timestamptz, staff_id uuid)
language plpgsql stable security definer set search_path = '' as $$
declare
  s public.shops; h jsonb; d int; o timestamptz; c timestamptz; bf timestamptz; bt timestamptz;
  t timestamptz; e timestamptz; today date; st record; off int;
  tz constant text := 'Asia/Baghdad';
begin
  select * into s from public.shops where id = p_shop;
  if not found or s.blocked or s.expires_at <= now() or not s.booking_open then return; end if;
  today := (now() at time zone tz)::date;
  if p_duration <= 0 or p_date > today + s.max_days_ahead or p_date < today - 1 then return; end if;
  -- off = -1 يغطي دوام الأمس الممتد بعد منتصف الليل
  for off in -1..0 loop
    d := extract(dow from p_date + off)::int;
    h := s.hours -> d::text;
    if h is null or not coalesce((h->>'on')::boolean, false) then continue; end if;
    o := ((p_date + off) + (h->>'from')::time) at time zone tz;
    c := ((p_date + off) + (h->>'to')::time) at time zone tz;
    if c <= o then c := c + interval '1 day'; end if;
    bf := null; bt := null;
    if coalesce(h->>'bfrom','') <> '' and coalesce(h->>'bto','') <> '' then
      bf := ((p_date + off) + (h->>'bfrom')::time) at time zone tz;
      if bf < o then bf := bf + interval '1 day'; end if;
      bt := ((p_date + off) + (h->>'bto')::time) at time zone tz;
      while bt <= bf loop bt := bt + interval '1 day'; end loop;
    end if;
    t := o;
    while t + make_interval(mins => p_duration) <= c loop
      e := t + make_interval(mins => p_duration);
      if (t at time zone tz)::date = p_date
         and t >= now() + make_interval(mins => s.min_notice_min)
         and (bf is null or e <= bf or t >= bt) then
        select f.id into st from public.staff f
        where f.shop_id = p_shop and f.active and f.deleted_at is null
          and (p_staff is null or f.id = p_staff)
          and not exists (select 1 from public.bookings b where b.staff_id = f.id and b.deleted_at is null
                and b.status in ('pending','confirmed','done') and b.start_at < e and b.end_at > t)
          and not exists (select 1 from public.time_off x where x.shop_id = p_shop and x.deleted_at is null
                and (x.staff_id is null or x.staff_id = f.id) and x.start_at < e and x.end_at > t)
        order by (select count(*) from public.bookings b where b.staff_id = f.id and b.deleted_at is null
                  and b.status in ('pending','confirmed') and (b.start_at at time zone tz)::date = p_date), f.sort, f.id
        limit 1;
        if found then
          slot_time := to_char(t at time zone tz, 'HH24:MI'); start_at := t; staff_id := st.id; return next;
        end if;
      end if;
      t := t + make_interval(mins => s.slot_min);
    end loop;
  end loop;
end $$;

create function public.public_shop(p_slug text) returns json language sql stable security definer set search_path = '' as $$
  select json_build_object(
    'name', s.name, 'phone', s.phone, 'city', s.city, 'address', s.address, 'about', s.about,
    'hours', s.hours, 'max_days_ahead', s.max_days_ahead,
    'open', (not s.blocked and s.expires_at > now() and s.booking_open),
    'today', (now() at time zone 'Asia/Baghdad')::date,
    'services', coalesce((select json_agg(json_build_object('id', v.id, 'name', v.name, 'price', v.price, 'duration_min', v.duration_min) order by v.sort, v.name)
        from public.services v where v.shop_id = s.id and v.active and v.deleted_at is null), '[]'::json),
    'staff', coalesce((select json_agg(json_build_object('id', f.id, 'name', f.name) order by f.sort, f.name)
        from public.staff f where f.shop_id = s.id and f.active and f.deleted_at is null), '[]'::json))
  from public.shops s where s.slug = lower(p_slug)
$$;

create function public.public_slots(p_slug text, p_date date, p_services uuid[], p_staff uuid default null)
returns json language sql stable security definer set search_path = '' as $$
  select coalesce(json_agg(f.slot_time order by f.start_at), '[]'::json)
  from public.shops s
  cross join lateral (select coalesce(sum(duration_min), 0)::int d from public.services
     where shop_id = s.id and active and deleted_at is null and id = any(p_services)) du
  cross join lateral public.free_slots(s.id, p_date, du.d, p_staff) f
  where s.slug = lower(p_slug)
$$;

create function public.public_book(p_slug text, p_date date, p_time text, p_services uuid[], p_staff uuid,
                                   p_name text, p_phone text) returns json
language plpgsql security definer set search_path = '' as $$
declare s public.shops; v_dur int; v_price numeric; v_names text; v_ids uuid[]; v_phone text; v_name text;
  f record; v_ip text; v_token uuid; v_status text;
begin
  select * into s from public.shops where slug = lower(p_slug);
  if not found then return json_build_object('error', 'المحل غير موجود'); end if;
  v_name := trim(coalesce(p_name, ''));
  v_phone := public.norm_phone(p_phone);
  if char_length(v_name) < 2 or char_length(v_name) > 60 then return json_build_object('error', 'اكتب اسمك'); end if;
  if v_phone !~ '^9647[0-9]{9}$' then return json_build_object('error', 'رقم الهاتف غير صحيح، اكتبه بصيغة 07XXXXXXXXX'); end if;
  select coalesce(sum(duration_min),0)::int, coalesce(sum(price),0), coalesce(string_agg(name, '، ' order by sort),''), array_agg(id)
    into v_dur, v_price, v_names, v_ids
    from public.services where shop_id = s.id and active and deleted_at is null and id = any(p_services);
  if v_dur = 0 then return json_build_object('error', 'اختر خدمة'); end if;

  perform pg_advisory_xact_lock(hashtext(s.id::text));
  if (select count(*) from public.bookings where shop_id = s.id and customer_phone = v_phone and deleted_at is null
        and status in ('pending','confirmed') and start_at > now()) >= 3 then
    return json_build_object('error', 'لديك حجوزات قادمة في هذا المحل، ألغِ أحدها أو اتصل بالمحل');
  end if;
  select * into f from public.free_slots(s.id, p_date, v_dur, p_staff) where slot_time = p_time order by start_at desc limit 1;
  if not found then return json_build_object('error', 'هذا الموعد لم يعد متاحاً، اختر وقتاً آخر'); end if;
  v_ip := split_part(coalesce(nullif(current_setting('request.headers', true), '')::json ->> 'x-forwarded-for', 'local'), ',', 1);
  if public.hit_limit('book_ip', v_ip, 20, interval '1 hour') or public.hit_limit('book_shop', s.id::text, 200, interval '1 day') then
    return json_build_object('error', 'محاولات كثيرة، حاول لاحقاً');
  end if;
  v_status := case when s.auto_confirm then 'confirmed' else 'pending' end;
  insert into public.bookings (shop_id, staff_id, customer_name, customer_phone, start_at, end_at, service_ids, service_names, price, status, source)
  values (s.id, f.staff_id, v_name, v_phone, f.start_at, f.start_at + make_interval(mins => v_dur), v_ids, left(v_names, 500), v_price, v_status, 'web')
  returning public_token into v_token;
  return json_build_object('token', v_token, 'status', v_status);
end $$;

create function public.public_booking(p_token uuid) returns json language sql stable security definer set search_path = '' as $$
  select json_build_object(
    'status', case when b.deleted_at is not null then 'cancelled' else b.status end,
    'start_at', b.start_at, 'customer_name', b.customer_name, 'services', b.service_names, 'price', b.price,
    'staff', f.name, 'shop', s.name, 'slug', s.slug, 'phone', s.phone, 'address', trim(both ' ،' from s.city || '، ' || s.address))
  from public.bookings b join public.shops s on s.id = b.shop_id join public.staff f on f.id = b.staff_id
  where b.public_token = p_token
$$;

create function public.public_cancel(p_token uuid) returns boolean language plpgsql security definer set search_path = '' as $$
begin
  update public.bookings set status = 'cancelled'
   where public_token = p_token and deleted_at is null and status in ('pending','confirmed') and start_at > now();
  return found;
end $$;

-- ===== الإدارة =====
create function public.admin_shops() returns json language plpgsql stable security definer set search_path = '' as $$
begin
  if not public.is_admin() then raise exception 'forbidden' using errcode = '42501'; end if;
  return (select coalesce(json_agg(x order by x.created_at desc), '[]'::json) from (
    select s.id, s.name, s.owner_name, s.phone, s.slug, s.city, s.expires_at, s.blocked, s.created_at, u.email,
      (select count(*) from public.bookings b where b.shop_id = s.id) as bookings,
      (select count(*) from public.bookings b where b.shop_id = s.id and b.source = 'web') as web_bookings
    from public.shops s join auth.users u on u.id = s.owner_id) x);
end $$;

create function public.admin_set_shop(p_shop uuid, p_add_days int default null, p_expires timestamptz default null, p_blocked boolean default null)
returns void language plpgsql security definer set search_path = '' as $$
begin
  if not public.is_admin() then raise exception 'forbidden' using errcode = '42501'; end if;
  update public.shops set
    expires_at = coalesce(p_expires, case when p_add_days is null then expires_at else greatest(expires_at, now()) + make_interval(days => p_add_days) end),
    blocked = coalesce(p_blocked, blocked)
  where id = p_shop;
end $$;

create function public.admin_config(p_whatsapp text default null, p_telegram text default null, p_trial_days int default null)
returns json language plpgsql security definer set search_path = '' as $$
begin
  if not public.is_admin() then raise exception 'forbidden' using errcode = '42501'; end if;
  update public.app_config set whatsapp = coalesce(p_whatsapp, whatsapp), telegram = coalesce(p_telegram, telegram),
    trial_days = coalesce(p_trial_days, trial_days) where id = 1;
  return (select row_to_json(c) from public.app_config c where id = 1);
end $$;

-- ===== من يستدعي ماذا =====
revoke execute on all functions in schema public from public, anon, authenticated;
grant execute on function public.public_shop(text), public.public_slots(text,date,uuid[],uuid),
  public.public_book(text,date,text,uuid[],uuid,text,text), public.public_booking(uuid), public.public_cancel(uuid)
  to anon, authenticated;
grant execute on function public.me(), public.purge_trash(), public.is_admin(), public.my_shop_id(), public.my_shop_writable(),
  public.admin_shops(), public.admin_set_shop(uuid,int,timestamptz,boolean), public.admin_config(text,text,int)
  to authenticated;
grant execute on function public.create_shop(uuid,text,text,text), public.hit_limit(text,text,int,interval) to service_role;
