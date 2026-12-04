-- Lifora sync storage: every synced row of the app, per user.
-- The phone keeps the real tables; the server only stores each row as JSON, so new app tables sync without new SQL.
-- Secrets arrive already encrypted on the phone (end-to-end): the server never sees a secret or the vault key.

create table if not exists public.sync_row (
    user_id    uuid    not null default auth.uid() references auth.users (id) on delete cascade,
    tbl        text    not null,
    pk         text    not null,
    data       jsonb,
    updated_at bigint  not null default 0,
    deleted    boolean not null default false,
    rev        bigint  not null default 0,
    primary key (user_id, tbl, pk)
);

create index if not exists sync_row_user_rev on public.sync_row (user_id, rev);

-- Every change gets a new revision number, so a phone can ask "what changed since revision N".
create sequence if not exists public.sync_rev_seq;

create or replace function public.sync_row_bump_rev() returns trigger
language plpgsql as $$
begin
    new.rev := nextval('public.sync_rev_seq');
    return new;
end;
$$;

drop trigger if exists sync_row_rev on public.sync_row;
create trigger sync_row_rev before insert or update on public.sync_row
for each row execute function public.sync_row_bump_rev();

-- Row level security: a signed-in user can only ever read or write their own rows.
alter table public.sync_row enable row level security;

drop policy if exists "own rows: select" on public.sync_row;
create policy "own rows: select" on public.sync_row for select to authenticated using (user_id = auth.uid());
drop policy if exists "own rows: insert" on public.sync_row;
create policy "own rows: insert" on public.sync_row for insert to authenticated with check (user_id = auth.uid());
drop policy if exists "own rows: update" on public.sync_row;
create policy "own rows: update" on public.sync_row for update to authenticated using (user_id = auth.uid()) with check (user_id = auth.uid());
drop policy if exists "own rows: delete" on public.sync_row;
create policy "own rows: delete" on public.sync_row for delete to authenticated using (user_id = auth.uid());

revoke all on public.sync_row from anon;
grant select, insert, update, delete on public.sync_row to authenticated;
grant usage, select on sequence public.sync_rev_seq to authenticated;

-- Upload a batch. The newer edit wins: a row is only replaced when the incoming updated_at is not older.
-- Runs with the caller's rights, so the policies above still apply.
create or replace function public.push_rows(rows jsonb) returns integer
language sql security invoker set search_path = public as $$
    with input as (
        select r->>'tbl' as tbl, r->>'pk' as pk, r->'data' as data,
               coalesce((r->>'updated_at')::bigint, 0) as updated_at,
               coalesce((r->>'deleted')::boolean, false) as deleted
        from jsonb_array_elements(rows) r
    ), saved as (
        insert into public.sync_row as s (user_id, tbl, pk, data, updated_at, deleted)
        select auth.uid(), tbl, pk, data, updated_at, deleted from input
        on conflict (user_id, tbl, pk) do update
            set data = excluded.data, updated_at = excluded.updated_at, deleted = excluded.deleted
            where excluded.updated_at >= s.updated_at
        returning 1
    )
    select count(*)::integer from saved;
$$;

revoke all on function public.push_rows(jsonb) from public, anon;
grant execute on function public.push_rows(jsonb) to authenticated;

-- Tiny call used by the keep-alive job so a free project is not paused for inactivity.
create or replace function public.ping() returns timestamptz
language sql stable as $$ select now(); $$;
grant execute on function public.ping() to anon, authenticated;
