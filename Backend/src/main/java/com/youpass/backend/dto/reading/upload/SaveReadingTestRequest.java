package com.youpass.backend.dto.reading.upload;

import lombok.*;

import java.util.ArrayList;
import java.util.List;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SaveReadingTestRequest {
    private String sourceTaskId;
    private String testTitle;
    private Long targetTestGroupId;
    @Builder.Default
    private String skillType = "reading";
    @Builder.Default
    private List<PassagePreviewDto> passages = new ArrayList<>();
}
