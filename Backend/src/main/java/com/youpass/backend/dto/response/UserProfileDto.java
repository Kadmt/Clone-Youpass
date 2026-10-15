package com.youpass.backend.dto.response;

import lombok.Builder;
import lombok.Getter;

@Builder
@Getter
public class UserProfileDto {
    private String userName;
    private String email;
    private String proFileImageUrl;
}
