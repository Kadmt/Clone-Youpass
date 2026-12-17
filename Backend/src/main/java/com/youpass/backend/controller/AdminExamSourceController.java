package com.youpass.backend.controller;

import com.youpass.backend.service.exam.ExamSnapshots.Scope;
import com.youpass.backend.service.upload.ExamSources;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.util.List;

@RestController
@RequestMapping("/api/admin/{skill:reading|listening}")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class AdminExamSourceController {
    private final ExamSources sources;

    @GetMapping("/exams/{scope}/{resourceId}/sources")
    public List<ExamSources.Source> list(@PathVariable String skill, @PathVariable Scope scope,
                                         @PathVariable long resourceId, @RequestParam long revision) {
        return sources.list(skill,scope,resourceId,revision);
    }

    @GetMapping("/tasks/{taskId}/source")
    public ResponseEntity<byte[]> download(@PathVariable String skill, @PathVariable String taskId) {
        var file = sources.download(skill,taskId);
        String name = file.filename().replaceAll("[\\p{Cntrl}/\\\\]", "_");
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(name, StandardCharsets.UTF_8).build().toString())
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.wordprocessingml.document"))
                .body(file.bytes());
    }

    @DeleteMapping("/tasks/{taskId}/source")
    public ResponseEntity<Void> remove(@PathVariable String skill, @PathVariable String taskId) {
        sources.remove(skill,taskId);
        return ResponseEntity.noContent().build();
    }
}
