package com.youpass.backend.service.upload;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

@Component
public class ExamSourceFiles {
    private final Path directory;

    public ExamSourceFiles(@Value("${app.upload.source-dir:${app.upload.reading.original-dir}}") Path directory) {
        this.directory = directory;
    }

    public byte[] read(String id) {
        try { return Files.readAllBytes(directory.resolve(id + ".docx")); }
        catch (IOException ex) { throw new UncheckedIOException(ex); }
    }

    public void delete(String id) {
        try { Files.deleteIfExists(directory.resolve(id + ".docx")); }
        catch (IOException ex) { throw new UncheckedIOException(ex); }
    }

    public void save(String taskId, byte[] fileBytes) {
        try { write(taskId, fileBytes); }
        catch (IOException ex) { throw new UncheckedIOException(ex); }
    }

    private void write(String taskId, byte[] fileBytes) throws IOException {
        Files.createDirectories(directory);
        Path destination = directory.resolve(taskId + ".docx");
        // Recovery can revisit the same immutable upload after the atomic move succeeded.
        if (Files.isRegularFile(destination)) return;
        Path temporary = Files.createTempFile(directory, taskId + "-", ".tmp");
        try {
            Files.write(temporary, fileBytes);
            Files.move(temporary, destination, StandardCopyOption.ATOMIC_MOVE);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }
}
