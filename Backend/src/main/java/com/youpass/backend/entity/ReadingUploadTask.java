package com.youpass.backend.entity;

import com.youpass.backend.enums.TaskStatus;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.LocalDateTime;

@Entity
@Table(name = "reading_upload_tasks")
@Getter
@Setter
public class ReadingUploadTask {

    @Id
    @Column(length = 64)
    private String id; // UUID string

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private TaskStatus status;

    @Column(name = "progress")
    private Integer progress; // 0 - 100

    @Column(name = "current_step")
    private String currentStep;

    @Column(name = "preview_data_json", columnDefinition = "TEXT")
    private String previewDataJson;

    @Column(name = "error_message", columnDefinition = "TEXT")
    private String errorMessage;

    @Column(name = "target_test_group_id")
    private Long targetTestGroupId;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @Column(name = "created_by")
    private String createdBy;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @PrePersist
    public void prePersist() {
        if (createdAt == null) {
            createdAt = LocalDateTime.now();
        }
        updatedAt = LocalDateTime.now();
        if (progress == null) {
            progress = 0;
        }
    }

    @PreUpdate
    public void preUpdate() {
        updatedAt = LocalDateTime.now();
    }
}
