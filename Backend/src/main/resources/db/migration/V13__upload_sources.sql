alter table exam_upload_inputs alter column source_bytes drop not null;
alter table exam_upload_inputs add column source_hash bytea;
update exam_upload_inputs set source_hash=sha256(source_bytes);
alter table exam_upload_inputs alter column source_hash set not null;
alter table exam_upload_inputs add column removed_at timestamptz;
alter table exam_upload_inputs add column purged boolean not null default false;
create index exam_upload_legacy_bytes on exam_upload_inputs(received_at) where source_bytes is not null;
create table exam_upload_items (
    skill text not null,
    resource_id bigint not null,
    task_id varchar(64) not null references exam_upload_inputs(task_id),
    published_at timestamptz,
    primary key(skill,resource_id)
);
create index exam_upload_items_task on exam_upload_items(task_id);
alter table exam_upload_inputs add column source_group_id bigint;
alter table exam_upload_inputs add column group_published_at timestamptz;
create view exam_upload_source_deadlines as
select i.task_id, case when count(*)=count(l.published_at)
    and (i.source_group_id is null or i.group_published_at is not null)
    then greatest(max(l.published_at), i.group_published_at) + interval '168 hours' end as expires_at
from exam_upload_inputs i join exam_upload_items l on l.task_id=i.task_id
group by i.task_id;
