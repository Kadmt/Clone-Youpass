package com.youpass.backend.dto.response.writing;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class InlineErrorDto {
    private String original;
    private String replacement;
    private String type;
    private String explanation;
}
