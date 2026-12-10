package com.youpass.backend.service;

import com.youpass.backend.dto.response.SubmissionHistoryDto;
import com.youpass.backend.dto.response.writing.SubmissionWritingListDto;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.BeanPropertyRowMapper;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.function.ToLongFunction;

@Service
@RequiredArgsConstructor
public class SubmissionService {
    private final NamedParameterJdbcTemplate db;
    private static final int PAGE_SIZE = 20;

    public record Page<T>(List<T> items, Long nextCursor) {}

    public Page<SubmissionHistoryDto> history(long userId, String skill, Long cursor) {
        String details = """
                select s.id,s.skill_type,s.score,s.duration,s.created_at,
                    case when s.attempt_id is not null then a.title
                         when lower(s.skill_type)='writing' then coalesce(w.title,'Unknowns')
                         else coalesce(r.title,l.title,'Unknown') end as title
                from page s
                left join exam_attempts a on a.id=s.attempt_id and a.user_id=s.user_id
                left join reading_passages r on s.attempt_id is null and lower(s.skill_type)='reading' and r.id=s.reference_id
                left join listening_tracks l on s.attempt_id is null and lower(s.skill_type)='listening' and l.id=s.reference_id
                left join writing_prompts w on s.attempt_id is null and lower(s.skill_type)='writing' and w.id=s.reference_id
                """;
        return page(userId,skill,cursor,details,(rs,n) -> SubmissionHistoryDto.builder()
                .id(rs.getLong("id")).skillType(rs.getString("skill_type")).title(rs.getString("title"))
                .score(rs.getObject("score",Integer.class)).duration(rs.getObject("duration",Integer.class))
                .createdAt(rs.getObject("created_at",LocalDateTime.class)).build(),SubmissionHistoryDto::getId);
    }

    public Page<SubmissionWritingListDto> writingHistory(long userId, Long cursor) {
        String details = """
                select s.id,s.created_at,s.duration,s.status,w.title,w.task_number,w.type as task_type,f.overall_band as score
                from page s left join writing_prompts w on w.id=s.reference_id
                left join writing_feedback f on f.submission_id=s.id
                """;
        return page(userId,"writing",cursor,details,new BeanPropertyRowMapper<>(SubmissionWritingListDto.class),
                SubmissionWritingListDto::getId);
    }

    private <T> Page<T> page(long userId, String skill, Long cursor, String details,
                             RowMapper<T> mapper, ToLongFunction<T> id) {
        if (cursor != null && cursor <= 0) throw new IllegalArgumentException("Cursor phải là ID dương.");
        var params = new MapSqlParameterSource("user",userId).addValue("take",PAGE_SIZE+1);
        String filter = "user_id=:user";
        if (skill != null) {
            filter += " and skill_type=:skill";
            params.addValue("skill",skill);
        }
        // Sort legacy rows with a missing timestamp last. The indexes use the same expression.
        String key = "coalesce(created_at,'-infinity'::timestamp)";
        String seek = "";
        if (cursor != null) {
            params.addValue("cursor",cursor);
            seek = " and (" + key + ",id) < (select " + key + ",id from submissions where " + filter + " and id=:cursor)";
        }
        String sql = """
                with page as materialized (
                    select id,user_id,skill_type,reference_id,attempt_id,score,duration,created_at,status
                    from submissions where %s%s order by %s desc,id desc limit :take
                )
                """.formatted(filter,seek,key) + details + " order by s.created_at desc nulls last,s.id desc";
        List<T> rows = db.query(sql,params,mapper);
        if (rows.size() <= PAGE_SIZE) return new Page<>(rows,null);
        var items = rows.subList(0,PAGE_SIZE);
        return new Page<>(items,id.applyAsLong(items.getLast()));
    }
}
