package com.youpass.backend.service.reading;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

@Component
public class ReadingOriginalFileStorage {
    private final Path directory;

    public ReadingOriginalFileStorage(@Value("${app.upload.reading.original-dir}") Path directory) {
        this.directory = directory;
    }

    public void save(String taskId, byte[] fileBytes) throws IOException {
        Files.createDirectories(directory);
        Path destination = directory.resolve(taskId + ".docx");
        Path temporary = Files.createTempFile(directory, taskId + "-", ".tmp");
        try {
            Files.write(temporary, fileBytes);
            Files.move(temporary, destination, StandardCopyOption.ATOMIC_MOVE);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }
}
