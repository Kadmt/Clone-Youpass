package com.youpass.backend.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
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
public class SubmitWritingRequest {

    @NotBlank(message = "Nội dung bài viết không được để trống")
    @Size(min = 30, message = "Bài viết phải có ít nhất 30 ký tự")
    private String answer;

    /** Elapsed seconds since the local task draft started. */
    @jakarta.validation.constraints.PositiveOrZero
    private Integer duration;

    private java.util.UUID requestId;
}
