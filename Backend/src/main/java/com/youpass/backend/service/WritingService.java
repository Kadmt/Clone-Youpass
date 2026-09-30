package com.youpass.backend.service;

import com.youpass.backend.dto.response.WritingListDto;
import com.youpass.backend.entity.WritingPrompt;
import com.youpass.backend.enums.WritingTaskNumber;
import com.youpass.backend.repository.writing.WritingPromptRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class WritingService {

    @Autowired
    private WritingPromptRepository writingPromptRepository;

    public List<WritingListDto> getAllWritingPrompt() {
        List<WritingPrompt> writingPrompts = writingPromptRepository.findAll();

        return writingPrompts.stream().map(prompt -> WritingListDto.builder()
                .id(prompt.getId())
                .title(prompt.getTitle())
                .type(prompt.getType())
                .taskNumber(prompt.getTaskNumber())
                .imageUrl(prompt.getTaskNumber() == WritingTaskNumber.TASK1 ? prompt.getImageUrl() : null)
                .build()).toList();

    }
}
