package com.youpass.backend.dto.request;

import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class SigninRequestDto {
    private String userName;
    private String password;
}
