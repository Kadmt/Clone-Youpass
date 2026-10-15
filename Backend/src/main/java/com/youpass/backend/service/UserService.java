package com.youpass.backend.service;

import com.youpass.backend.dto.request.UpdateUserInforRequest;
import com.youpass.backend.dto.response.UserProfileDto;
import com.youpass.backend.dto.response.UserResponseDto;
import com.youpass.backend.entity.User;
import com.youpass.backend.exception.business.ResourceNotFoundException;
import com.youpass.backend.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class UserService {

    private final UserRepository userRepository;

    public List<UserResponseDto> getAllUser() {
        return userRepository.findAll().stream()
                .map(user -> UserResponseDto.builder()
                        .id(user.getId())
                        .email(user.getEmail())
                        .username(user.getUsername())
                        .role(user.getRole())
                        .createdAt(user.getCreatedAt())
                        .build())
                .toList();
    }

    public UserProfileDto getDetailUserInformation(Long userId) {
        User user = userRepository.findById(userId).orElseThrow(() -> new ResourceNotFoundException("Can not find user with Id: " + userId));

        return UserProfileDto.builder()
                .userName(user.getUsername())
                .proFileImageUrl(user.getProfileImage())
                .email(user.getEmail())
                .build();
    }

    @Transactional
    public UserProfileDto UpdateUserInformation(UpdateUserInforRequest request, Long userId) {
        User user = userRepository.findById(userId).orElseThrow(() -> new ResourceNotFoundException("Can not find this user with Id:" + userId));
        if (request != null) {
            // Chỉ cập nhật nếu client có truyền tên mới và không rỗng
            if (request.getUserName() != null && !request.getUserName().trim().isEmpty()) {
                user.setUsername(request.getUserName().trim());
            }
            // Chỉ cập nhật ảnh nếu client có truyền
            if (request.getImageUrl() != null) {
                user.setProfileImage(request.getImageUrl());
            }
        }
        // có thể thêm thay đổi password nếu cần
        User savedUser = userRepository.save(user);

        return UserProfileDto.builder()
                .userName(savedUser.getUsername())
                .email(savedUser.getEmail())
                .proFileImageUrl(savedUser.getProfileImage())
                .build();
    }
}
