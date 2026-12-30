create table retention_policies (
    monitor_id uuid primary key references monitors(id) on delete cascade,
    retention_days integer not null default 30,
    created_at timestamp not null,
    updated_at timestamp not null
);
