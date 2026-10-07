package com.youpass.backend.dto.response.writing;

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
