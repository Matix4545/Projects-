// Created on first use. The tables live in their own schema, so on Supabase
// they are not reachable through the public REST API.
export const SCHEMA = `
begin;
select pg_advisory_xact_lock(727001);
create schema if not exists sidenote;

create table if not exists sidenote.users (
  id uuid primary key default gen_random_uuid(),
  email text not null unique,
  password_hash text not null,
  created_at timestamptz not null default now()
);

create table if not exists sidenote.sessions (
  token_hash text primary key,
  user_id uuid not null references sidenote.users(id) on delete cascade,
  expires_at timestamptz not null
);
create index if not exists sessions_user on sidenote.sessions(user_id);

create table if not exists sidenote.login_failures (
  email text not null,
  at timestamptz not null default now()
);
create index if not exists login_failures_email on sidenote.login_failures(email, at);

create table if not exists sidenote.ai_usage (
  user_id uuid not null references sidenote.users(id) on delete cascade,
  day date not null default current_date,
  count int not null default 0,
  primary key (user_id, day)
);

create table if not exists sidenote.notes (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references sidenote.users(id) on delete cascade,
  title text not null,
  source text not null check (source in ('recording', 'audio', 'video', 'text')),
  mime text,
  status text not null check (status in ('uploading', 'processing', 'ready', 'failed')),
  stage text,
  error text,
  processing_at timestamptz,
  language text,
  duration real,
  transcript jsonb,
  summary text,
  body text,
  action_items jsonb,
  style text not null default 'outline',
  share_token text unique,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);
create index if not exists notes_user on sidenote.notes(user_id, created_at desc);

create table if not exists sidenote.media_chunks (
  note_id uuid not null references sidenote.notes(id) on delete cascade,
  seq int not null,
  size int not null,
  data bytea not null,
  primary key (note_id, seq)
);

create table if not exists sidenote.artifacts (
  note_id uuid not null references sidenote.notes(id) on delete cascade,
  kind text not null check (kind in ('flashcards', 'quiz', 'translation')),
  variant text not null default '',
  data jsonb not null,
  created_at timestamptz not null default now(),
  primary key (note_id, kind, variant)
);
commit;
`;
