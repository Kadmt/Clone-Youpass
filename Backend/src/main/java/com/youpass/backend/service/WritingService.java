package com.youpass.backend.service;

import com.youpass.backend.dto.response.WritingDetailDto;
import com.youpass.backend.dto.response.WritingListDto;
import com.youpass.backend.entity.WritingPrompt;
import com.youpass.backend.enums.WritingTaskNumber;
import com.youpass.backend.exception.business.ResourceNotFoundException;
import com.youpass.backend.repository.writing.WritingPromptRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class WritingService {

    private final WritingPromptRepository writingPromptRepository;

    // lấy toàn bộ các bài writing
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

    // làm 1 bài writing
    public WritingDetailDto getOneWritingPrompt(Long id) {
        WritingPrompt writingPrompt = writingPromptRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Can not find prompt wiht Id: "+ id));

        return WritingDetailDto.builder()
                .id(writingPrompt.getId())
                .title(writingPrompt.getTitle())
                .content(writingPrompt.getContent())
                .imageUrl(writingPrompt.getImageUrl())
                .build();
    }
}
