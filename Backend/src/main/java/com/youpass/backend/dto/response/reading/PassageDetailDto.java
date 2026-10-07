package com.youpass.backend.dto.response.reading;


import com.youpass.backend.dto.response.QuestionDto;
import lombok.Builder;
import lombok.Getter;
import java.util.List;

@Getter
@Builder
public class PassageDetailDto {
    private Long id;
    private String title;
    private String content;
    private List<QuestionDto> questions;
}
