package com.youpass.backend.repository.reading;

import com.youpass.backend.entity.ReadingUploadTask;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface ReadingUploadTaskRepository extends JpaRepository<ReadingUploadTask, String> {
}
