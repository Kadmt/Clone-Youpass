package com.youpass.backend.dto.request;

import com.fasterxml.jackson.annotation.JsonAlias;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@NoArgsConstructor
@AllArgsConstructor
@Setter
@Getter
@Builder
public class UpdateUserInforRequest {

    @JsonAlias({"username", "userName"})
    private String userName;

    @JsonAlias({"imageUrl", "profileImageUrl", "profileImage"})
    private String imageUrl;
}
