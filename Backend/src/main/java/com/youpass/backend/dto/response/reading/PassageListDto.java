package com.youpass.backend.dto.response.reading;


import lombok.Builder;
import lombok.Getter;

@Getter
@Builder // auto generate constructor
public class PassageListDto {
    private Long id;
    private String title;
}
