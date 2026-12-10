package com.youpass.backend.dto.response.reading;

import lombok.Builder;
import lombok.Getter;

import java.util.List;

@Builder
@Getter
public class ReadingTestGroupDetailDto {
    private Long testGroupId;
    private String title;
    private Integer mockTimeLimitSeconds;
    private List<PassageDetailDto> passages;
}
