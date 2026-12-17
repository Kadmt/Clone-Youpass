package com.youpass.backend.service.upload;

import java.util.concurrent.Executor;
import java.util.concurrent.Semaphore;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@Slf4j
public class ExamUploadDispatcher {
    private final Semaphore slots = new Semaphore(3);
    private final Executor executor;
    private final ExamUploadWorker worker;

    public ExamUploadDispatcher(@Qualifier("aiDocProcessingExecutor") Executor executor, ExamUploadWorker worker) {
        this.executor = executor;
        this.worker = worker;
    }

    @Scheduled(fixedDelayString = "${app.upload.poll-ms:1000}", initialDelayString = "${app.upload.initial-delay-ms:1000}")
    public void dispatch() {
        if (!slots.tryAcquire()) return;
        try {
            executor.execute(() -> {
                try {
                    worker.processNext();
                } catch (RuntimeException ex) {
                    log.error("Exam upload queue processing failed", ex);
                } finally {
                    slots.release();
                }
            });
        } catch (RuntimeException ex) {
            slots.release();
            throw ex;
        }
    }
}
