package com.youpass.backend.controller;

import com.youpass.backend.service.exam.ExamSnapshots;
import com.youpass.backend.service.exam.AdminCatalog;
import com.youpass.backend.service.exam.DraftExamWriter;
import com.youpass.backend.service.listening.ListeningExamPersistence;
import com.youpass.backend.service.writing.WritingService;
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
    private final AdminCatalog catalog;
    private final ExamSnapshots snapshots;
    private final ListeningExamPersistence listening;
    private final DraftExamWriter writer;
    private final WritingService writing;

    @GetMapping("/exams")
    public AdminCatalog.Page list(
            @RequestParam(defaultValue="") String q, @RequestParam(defaultValue="") String skill,
            @RequestParam(defaultValue="") String scope, @RequestParam(defaultValue="") String status,
            @RequestParam(defaultValue="0") int page, @RequestParam(defaultValue="20") int size) {
        return catalog.list(q,skill,scope,status,page,size);
    }

    @DeleteMapping("/writing/prompts/{resourceId}")
    public WritingService.Retirement retireWriting(@PathVariable long resourceId,
                                                    @RequestBody WritingService.RetirementRequest request,
                                                    java.security.Principal principal) {
        return writing.retire(resourceId,request,principal.getName());
    }

    @DeleteMapping("/{skill:reading|listening}/exams/{scope}/{resourceId}")
    public DraftExamWriter.Retirement retire(@PathVariable String skill, @PathVariable ExamSnapshots.Scope scope,
                                             @PathVariable long resourceId,
                                             @RequestBody DraftExamWriter.RetirementRequest request,
                                             java.security.Principal principal) {
        return writer.retire(skill,scope,resourceId,request,principal.getName());
    }

    @PostMapping("/{skill:reading|listening}/exams/{scope}/{resourceId}/publish")
    public ExamSnapshots.Editor publish(@PathVariable String skill, @PathVariable ExamSnapshots.Scope scope,
                                        @PathVariable long resourceId, @RequestParam long expectedRevision) {
        return writer.publish(skill,scope,resourceId,expectedRevision);
    }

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
