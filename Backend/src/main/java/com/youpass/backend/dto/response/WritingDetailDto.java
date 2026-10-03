package com.youpass.backend.dto.response;

import com.youpass.backend.enums.WritingTaskNumber;
import com.youpass.backend.enums.WritingTaskType;
import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class WritingDetailDto {
    private Long id;
    private String title;
    private String imageUrl;
    private String content;  // đề bài
}
