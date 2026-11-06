package com.youpass.backend.repository.reading;

import com.youpass.backend.entity.ReadingUploadTask;
import com.youpass.backend.enums.TaskStatus;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ReadingUploadTaskRepository extends JpaRepository<ReadingUploadTask, String> {

    long countByCreatedByAndStatusIn(String currentAdmin, List<TaskStatus> pending);
}