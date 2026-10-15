package com.youpass.backend.controller;

import com.youpass.backend.dto.request.UpdateUserInforRequest;
import com.youpass.backend.dto.response.UserProfileDto;
import com.youpass.backend.dto.response.UserResponseDto;
import com.youpass.backend.security.CustomUserDetails;
import com.youpass.backend.service.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/users")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;

    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<List<UserResponseDto>> getAllUsers() {
        return ResponseEntity.ok(userService.getAllUser());
    }

    @GetMapping("/{userId}")
    @PreAuthorize("hasRole('ADMIN') or #userId == authentication.principal.id")
    public ResponseEntity<UserProfileDto> getOneDetailUserInformation(
            @PathVariable Long userId,
            @AuthenticationPrincipal CustomUserDetails currentUser) {
        return ResponseEntity.ok(userService.getDetailUserInformation(userId));
    }

    @PutMapping("/update-profile/{userId}")
    @PreAuthorize("hasRole('ADMIN') or #userId == authentication.principal.id")
    public ResponseEntity<UserProfileDto> updateUser(
            @PathVariable Long userId,
            @RequestBody UpdateUserInforRequest request,
            @AuthenticationPrincipal CustomUserDetails userDetail
    ) {
        return ResponseEntity.ok(userService.UpdateUserInformation(request, userId));
    }

}
