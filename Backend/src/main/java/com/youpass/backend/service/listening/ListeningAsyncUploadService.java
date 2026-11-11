package com.youpass.backend.service.listening;

import org.springframework.stereotype.Service;

@Service
public class ListeningAsyncUploadService {

    public void processUploadTaskAsync(String taskId,
                                       String filename,
                                       String contentType,
                                       byte[] fileBytes,
                                       String testTitle,
                                       Long targetTestGroupId) {
    }
}
