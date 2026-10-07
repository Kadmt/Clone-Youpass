package com.youpass.backend.dto.response.writing;


import com.youpass.backend.enums.WritingTaskNumber;
import com.youpass.backend.enums.WritingTaskType;
import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class WritingListDto {
    private Long id;
    private String title;
    private String imageUrl;
    private WritingTaskType type;
    private WritingTaskNumber taskNumber;
}
