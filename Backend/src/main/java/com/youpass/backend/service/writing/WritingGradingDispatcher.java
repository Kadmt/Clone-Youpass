package com.youpass.backend.service.writing;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.concurrent.Executor;
import java.util.concurrent.Semaphore;

@Component
public class WritingGradingDispatcher {
    private final WritingGradingQueue queue;
    private final WritingAsyncGradingService grader;
    private final Executor executor;
    private final Semaphore slots = new Semaphore(5);

    public WritingGradingDispatcher(WritingGradingQueue queue, WritingAsyncGradingService grader,
                                   @Qualifier("aiGradingExecutor") Executor executor) {
        this.queue = queue;
        this.grader = grader;
        this.executor = executor;
    }

    @Scheduled(fixedDelayString="${app.writing.grading-poll-ms:500}")
    public void dispatch() {
        while (slots.tryAcquire()) {
            try {
                var claim = queue.claim();
                if (claim.isEmpty()) {
                    slots.release();
                    return;
                }
                executor.execute(() -> {
                    try {
                        grader.grade(claim.get());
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
}
