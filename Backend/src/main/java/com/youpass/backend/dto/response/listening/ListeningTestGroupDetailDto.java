package com.youpass.backend.dto.response.listening;

import lombok.Builder;
import lombok.Getter;
import java.util.List;


@Getter
@Builder
public class ListeningTestGroupDetailDto {
    private Long testGroupId;
    private String title;
    private Integer mockTimeLimitSeconds;
    private List<ListeningTrackDto> tracks;
}
