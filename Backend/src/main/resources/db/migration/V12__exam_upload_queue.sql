create table exam_upload_inputs (
    task_id varchar(64) primary key,
    skill text not null check (skill in ('READING', 'LISTENING')),
    owner_name text not null,
    request_key uuid,
    filename text not null,
    content_type text,
    source_bytes bytea not null,
    title text,
    target_group_id bigint,
    mock_seconds integer,
    received_at timestamptz not null default now(),
    finished boolean not null default false,
    unique (owner_name, skill, request_key)
);
create index exam_upload_pending_idx on exam_upload_inputs(received_at, task_id) where not finished;

update reading_upload_tasks set status='FAILED', current_step='Cần tải lại file nguồn', error_message='Lượt upload cũ thiếu dữ liệu để khôi phục.', updated_at=now()
where status in ('PENDING','PROCESSING');
update listening_upload_tasks set status='FAILED', current_step='Cần tải lại file nguồn', error_message='Lượt upload cũ thiếu dữ liệu để khôi phục.', updated_at=now()
where status in ('PENDING','PROCESSING');
