package com.youpass.backend.service.listening;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.youpass.backend.dto.listening.upload.ListeningUploadPreviewDto;
import com.youpass.backend.exception.business.UploadValidationException;
import com.youpass.backend.service.exam.ExamSnapshots;
import com.youpass.backend.service.upload.ExamSources;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;

import static com.youpass.backend.service.validation.UploadValidationSupport.hasErrors;

@Service
@RequiredArgsConstructor
public class ListeningExamPersistence {
    private final JdbcTemplate db;
    private final ListeningValidationService validation;
    private final ObjectMapper json;
    private final ExamSnapshots snapshots;
    private final ExamSources sources;

    @Transactional
    public Map<String,Object> save(ListeningUploadPreviewDto request) {
        var preview = validation.validateAndEnrich(request);
        if (hasErrors(preview.getIssues())) throw new UploadValidationException(preview.getIssues());
        Long groupId = preview.getTargetTestGroupId();
        if (groupId != null) snapshots.lockDraftGroup(groupId,"listening");
        else if (Boolean.FALSE.equals(preview.getIsSinglePart())) {
            if (preview.getTestTitle() == null || preview.getTestTitle().isBlank())
                throw new IllegalArgumentException("Cần tiêu đề cho đề nhóm Listening.");
            groupId = db.queryForObject("insert into test_groups(title,skill_type) values (?,'listening') returning id",
                    Long.class,preview.getTestTitle().trim());
        }
        var trackIds = new ArrayList<Long>();
        for (var track : preview.getTracks()) {
            long id = db.queryForObject("""
                    insert into listening_tracks(test_group_id,order_index,title,audio_url,transcript)
                    values (?,?,?,?,?) returning id
                    """,Long.class,groupId,track.getOrderIndex(),track.getTitle(),track.getAudioUrl(),track.getTranscript());
            trackIds.add(id);
            ObjectNode item = json.valueToTree(track);
            item.put("id",id);
            for (var group : item.withArray("questionGroups")) {
                ((ObjectNode) group).put("id",nextNodeId());
                for (var q : group.withArray("questions")) {
                    var answer = (ObjectNode) q.get("answer");
                    long questionId = db.queryForObject("""
                            insert into listening_questions(track_id,question_text,question_type,correct_answer,options_json)
                            values (?,?,?,?,?) returning id
                            """,Long.class,id,q.path("questionText").asText(),q.path("questionType").asText(),
                            answer.path("answerKey").asText().trim(),q.path("optionsJson").asText(null));
                    ((ObjectNode) q).put("id",questionId);
                    answer.put("id",nextNodeId());
                }
            }
            snapshots.captureListening(id,groupId,item);
        }
        Integer seconds = preview.getMockTimeLimitSeconds();
        if (seconds != null && (seconds < 1 || groupId == null))
            throw new IllegalArgumentException("Thời lượng phải dương và thuộc đề nhóm Listening.");
        if (groupId != null) {
            snapshots.captureGroup(groupId,false);
            if (seconds != null) snapshots.setLatestMockLimit(groupId,seconds);
        }
        sources.link("listening", request.getSourceTaskId(), groupId, trackIds);
        Map<String,Object> result = new LinkedHashMap<>();
        result.put("success",true);
        result.put("testGroupId",groupId);
        result.put("trackIds",trackIds);
        result.put("tracksSaved",trackIds.size());
        result.put("questionsSaved",preview.getTotalQuestions());
        return result;
    }

    private long nextNodeId() {
        return db.queryForObject("select nextval('listening_editor_node_id')", Long.class);
    }
}
