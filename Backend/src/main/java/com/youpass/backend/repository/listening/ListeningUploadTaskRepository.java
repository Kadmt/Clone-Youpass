package com.youpass.backend.repository.listening;

import com.youpass.backend.entity.ListeningUploadTask;
import com.youpass.backend.enums.TaskStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ListeningUploadTaskRepository extends JpaRepository<ListeningUploadTask, String> {

    long countByCreatedByAndStatusIn(String currentAdmin, List<TaskStatus> pending);
}
