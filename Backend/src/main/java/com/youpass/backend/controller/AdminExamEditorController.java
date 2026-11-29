package com.youpass.backend.controller;

import com.youpass.backend.service.exam.ExamSnapshots;
import com.youpass.backend.service.exam.DraftExamWriter;
import com.youpass.backend.service.listening.ListeningExamPersistence;
import com.youpass.backend.dto.listening.upload.ListeningUploadPreviewDto;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/admin")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class AdminExamEditorController {
    private final ExamSnapshots snapshots;
    private final ListeningExamPersistence listening;
    private final DraftExamWriter writer;

    @PutMapping("/{skill:reading|listening}/exams/{scope}/{resourceId}")
    public DraftExamWriter.Result update(@PathVariable String skill, @PathVariable ExamSnapshots.Scope scope,
                                         @PathVariable long resourceId, @RequestBody DraftExamWriter.Request request,
                                         java.security.Principal principal) {
        return writer.update(skill,scope,resourceId,request,principal.getName());
    }

    @GetMapping("/{skill:reading|listening}/exams/{scope}/{resourceId}")
    public ExamSnapshots.Editor get(@PathVariable String skill, @PathVariable ExamSnapshots.Scope scope,
                                    @PathVariable long resourceId) {
        return snapshots.get(skill,scope,resourceId);
    }

    @PostMapping("/listening/confirm-save")
    public Map<String,Object> confirmListening(@RequestBody ListeningUploadPreviewDto request) {
        return listening.save(request);
    }
}
