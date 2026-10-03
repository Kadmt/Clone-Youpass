package com.youpass.backend.controller;


import com.youpass.backend.dto.response.WritingDetailDto;
import com.youpass.backend.dto.response.WritingListDto;
import com.youpass.backend.service.WritingService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/writing")
public class WritingController {

    @Autowired
    private WritingService writingService;

    @GetMapping("/public/prompts")
    public ResponseEntity<List<WritingListDto>> getAllWritingPrompts() {
        return ResponseEntity.ok(writingService.getAllWritingPrompt());
    }

    @GetMapping("/auth/prompts/{id}")
    public ResponseEntity<WritingDetailDto> getOneWritingPrompt(@PathVariable Long id) {
        return ResponseEntity.ok(writingService.getOneWritingPrompt(id));
    }
}
