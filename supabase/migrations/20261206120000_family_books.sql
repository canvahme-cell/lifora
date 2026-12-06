-- Lifora family books: a shared expense book for a few people.
-- Every entry is encrypted on the phone with a key that only travels inside the invite QR code, so the server stores
-- ciphertext only. Membership is proven with a join token whose SHA-256 the server keeps (never the token itself).
-- Safe to run more than once.

create extension if not exists pgcrypto with schema extensions;

create table if not exists public.shared_book (
    id          uuid primary key,
    created_by  uuid not null default auth.uid() references auth.users (id) on delete cascade,
    join_hash   text not null,
    created_at  timestamptz not null default now()
);

create table if not exists public.shared_member (
    book_id    uuid not null references public.shared_book (id) on delete cascade,
    user_id    uuid not null default auth.uid() references auth.users (id) on delete cascade,
    -- The member's display name, encrypted with the book key.
    name_enc   text not null default '',
    joined_at  timestamptz not null default now(),
    primary key (book_id, user_id)
);
create index if not exists shared_member_user on public.shared_member (user_id);

create sequence if not exists public.shared_rev_seq;

create table if not exists public.shared_entry (
    book_id     uuid not null references public.shared_book (id) on delete cascade,
    id          text not null,
    author      uuid not null default auth.uid() references auth.users (id) on delete cascade,
    payload     text not null,
    updated_at  bigint not null default 0,
    deleted     boolean not null default false,
    rev         bigint not null default nextval('public.shared_rev_seq'),
    primary key (book_id, id)
);
create index if not exists shared_entry_book_rev on public.shared_entry (book_id, rev);
create index if not exists shared_entry_author on public.shared_entry (author);

create or replace function public.shared_entry_bump_rev() returns trigger
language plpgsql set search_path = public as $$
begin
    new.rev := nextval('public.shared_rev_seq');
    return new;
end;
$$;
drop trigger if exists shared_entry_rev on public.shared_entry;
create trigger shared_entry_rev before insert or update on public.shared_entry
for each row execute function public.shared_entry_bump_rev();

-- Membership check used by the policies (definer, in a schema the API does not expose).
create schema if not exists private;
create or replace function private.is_book_member(p_book uuid) returns boolean
language sql stable security definer set search_path = public as $$
    select exists (select 1 from public.shared_member m where m.book_id = p_book and m.user_id = (select auth.uid()));
$$;
revoke all on function private.is_book_member(uuid) from public, anon;
grant usage on schema private to authenticated;
grant execute on function private.is_book_member(uuid) to authenticated;

alter table public.shared_book enable row level security;
alter table public.shared_member enable row level security;
alter table public.shared_entry enable row level security;

drop policy if exists "members see their books" on public.shared_book;
create policy "members see their books" on public.shared_book for select to authenticated using ((select private.is_book_member(id)));

drop policy if exists "members see members" on public.shared_member;
create policy "members see members" on public.shared_member for select to authenticated using ((select private.is_book_member(book_id)));
drop policy if exists "a member renames self" on public.shared_member;
create policy "a member renames self" on public.shared_member for update to authenticated
    using (user_id = (select auth.uid())) with check (user_id = (select auth.uid()));
drop policy if exists "a member leaves" on public.shared_member;
create policy "a member leaves" on public.shared_member for delete to authenticated using (user_id = (select auth.uid()));

drop policy if exists "members read entries" on public.shared_entry;
create policy "members read entries" on public.shared_entry for select to authenticated using ((select private.is_book_member(book_id)));
drop policy if exists "members add entries" on public.shared_entry;
create policy "members add entries" on public.shared_entry for insert to authenticated
    with check ((select private.is_book_member(book_id)) and author = (select auth.uid()));
drop policy if exists "members change entries" on public.shared_entry;
create policy "members change entries" on public.shared_entry for update to authenticated
    using ((select private.is_book_member(book_id))) with check ((select private.is_book_member(book_id)));

revoke all on public.shared_book, public.shared_member, public.shared_entry from anon;
grant select on public.shared_book to authenticated;
grant select, update, delete on public.shared_member to authenticated;
grant select, insert, update on public.shared_entry to authenticated;
grant usage, select on sequence public.shared_rev_seq to authenticated;

-- Create a book and become its first member.
create or replace function public.create_book(p_id uuid, p_join_hash text, p_name_enc text) returns void
language plpgsql security definer set search_path = public as $$
begin
    if (select auth.uid()) is null then raise exception 'not signed in'; end if;
    insert into public.shared_book (id, created_by, join_hash) values (p_id, (select auth.uid()), p_join_hash);
    insert into public.shared_member (book_id, user_id, name_enc) values (p_id, (select auth.uid()), p_name_enc);
end;
$$;

-- Join with the token from the invite; the server only compares hashes.
create or replace function public.join_book(p_id uuid, p_token text, p_name_enc text) returns boolean
language plpgsql security definer set search_path = public, extensions as $$
begin
    if (select auth.uid()) is null then raise exception 'not signed in'; end if;
    if not exists (select 1 from public.shared_book b where b.id = p_id and b.join_hash = encode(extensions.digest(p_token, 'sha256'), 'hex')) then
        return false;
    end if;
    insert into public.shared_member (book_id, user_id, name_enc) values (p_id, (select auth.uid()), p_name_enc)
        on conflict (book_id, user_id) do update set name_enc = excluded.name_enc;
    return true;
end;
$$;

-- Upload entries; the newer edit wins. Runs with the caller's rights, so the policies apply.
create or replace function public.push_book_entries(p_book uuid, p_rows jsonb) returns integer
language sql security invoker set search_path = public as $$
    with input as (
        select r->>'id' as id, r->>'payload' as payload,
               coalesce((r->>'updated_at')::bigint, 0) as updated_at, coalesce((r->>'deleted')::boolean, false) as deleted
        from jsonb_array_elements(p_rows) r
    ), saved as (
        insert into public.shared_entry as e (book_id, id, author, payload, updated_at, deleted)
        select p_book, id, (select auth.uid()), payload, updated_at, deleted from input
        on conflict (book_id, id) do update
            set payload = excluded.payload, updated_at = excluded.updated_at, deleted = excluded.deleted
            where excluded.updated_at >= e.updated_at
        returning 1
    )
    select count(*)::integer from saved;
$$;

revoke all on function public.create_book(uuid, text, text) from public, anon;
revoke all on function public.join_book(uuid, text, text) from public, anon;
revoke all on function public.push_book_entries(uuid, jsonb) from public, anon;
grant execute on function public.create_book(uuid, text, text) to authenticated;
grant execute on function public.join_book(uuid, text, text) to authenticated;
grant execute on function public.push_book_entries(uuid, jsonb) to authenticated;
