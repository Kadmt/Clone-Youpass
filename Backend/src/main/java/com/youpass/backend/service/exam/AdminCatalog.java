package com.youpass.backend.service.exam;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class AdminCatalog {
    private final NamedParameterJdbcTemplate db;

    public record Resource(String skill, String scope, long resourceId, String title, String status, long revision) {}
    public record Row(Resource resource, boolean matched, List<Resource> children) {}
    public record Page(List<Row> items, int page, int size, long totalElements) {}

    private static final String ROOTS = """
            with matches as (
                select r.*, case when resource_id::text=:id then 0 else 1 end as priority
                from admin_catalog_resources r
                where (:skill='' or skill=:skill) and (:scope='' or scope=:scope)
                  and (:status='' or status=:status)
                  and (resource_id::text=:id or (:idOnly=false and
                       (:q='' or strpos(lower(title),lower(:q))>0)))
            ), roots as (
                select skill, case when parent_id is null then scope else 'GROUP' end as scope,
                       coalesce(parent_id,resource_id) as resource_id,min(priority) as priority
                from matches group by 1,2,3
            )
            """;

    @Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ)
    public Page list(String q,String skill,String scope,String status,int page,int size) {
        if (page<0 || size<1 || size>100 || !List.of("","reading","listening").contains(skill)
                || !List.of("","SINGLE","GROUP").contains(scope)
                || !List.of("","DRAFT","PUBLISHED","RETIRED","WITHDRAWN").contains(status))
            throw new IllegalArgumentException("Bộ lọc hoặc phân trang không hợp lệ.");
        String query = q.strip();
        boolean idOnly = query.startsWith("#");
        String id = idOnly ? query.substring(1) : query;
        if (idOnly && !id.matches("[0-9]+")) throw new IllegalArgumentException("Dùng # theo sau bởi ID số.");
        var params = Map.of("q",query,"id",id,"idOnly",idOnly,"skill",skill,"status",status,
                "scope",scope,"size",size,"offset",(long)page*size);
        long total = db.queryForObject(ROOTS+"select count(*) from roots",params,Long.class);
        Map<Resource,Row> rows = new LinkedHashMap<>();
        db.query(ROOTS+"""
                , selected as (
                    select r.*,k.priority from roots k join admin_catalog_resources r using(skill,scope,resource_id)
                    order by k.priority,lower(r.title) nulls last,r.skill,r.scope,r.resource_id limit :size offset :offset
                )
                select r.skill,r.scope,r.resource_id,r.title,r.status,r.revision,
                       exists(select from matches m where (m.skill,m.scope,m.resource_id)=(r.skill,r.scope,r.resource_id)) matched,
                       c.resource_id child_id,c.title child_title,c.status child_status,c.revision child_revision
                from selected r left join matches c on r.scope='GROUP' and c.parent_id=r.resource_id and c.skill=r.skill
                order by r.priority,lower(r.title) nulls last,r.skill,r.scope,r.resource_id,c.position,c.resource_id
                """,params,rs -> {
            Resource root = new Resource(rs.getString("skill"),rs.getString("scope"),rs.getLong("resource_id"),
                    rs.getString("title"),rs.getString("status"),rs.getLong("revision"));
            boolean matched = rs.getBoolean("matched");
            Row row = rows.computeIfAbsent(root,key -> new Row(key,matched,new ArrayList<>()));
            if (rs.getObject("child_id")!=null) row.children().add(new Resource(root.skill(),"SINGLE",
                    rs.getLong("child_id"),rs.getString("child_title"),rs.getString("child_status"),rs.getLong("child_revision")));
        });
        return new Page(List.copyOf(rows.values()),page,size,total);
    }
}
