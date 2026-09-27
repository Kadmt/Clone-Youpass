package com.youpass.backend.dto.request;


import lombok.Builder;
import lombok.Getter;
import lombok.Setter;

@Getter
@Builder
@Setter
public class SignupRequestDto {
    private String userName;
    private String email;
    private String password;
}
