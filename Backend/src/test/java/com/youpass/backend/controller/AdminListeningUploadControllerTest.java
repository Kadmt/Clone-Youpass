package com.youpass.backend.controller;

import com.youpass.backend.service.upload.ExamUploadQueue;
import com.youpass.backend.service.upload.ExamUploadQueue.Skill;
import com.youpass.backend.dto.listening.upload.ListeningUploadPreviewDto;
import com.youpass.backend.dto.listening.upload.ListeningUploadTaskStatusDto;
import com.youpass.backend.enums.TaskStatus;
import com.youpass.backend.exception.business.ResourceNotFoundException;
import com.youpass.backend.service.listening.*;
import com.youpass.backend.exception.GlobalExceptionHandler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class AdminListeningUploadControllerTest {
    private ListeningUploadService uploads;
    private ExamUploadQueue queue;
    private AdminListeningController controller;
    private MockMvc mvc;

    @Test void missingFileReturns400() throws Exception {
        mvc.perform(multipart("/api/admin/listening/upload-async")).andExpect(status().isBadRequest());
        verifyNoInteractions(uploads, queue);
    }

    @Test void uploadSizeExceptionReturns413() throws Exception {
        when(queue.accept(any(), isNull(), eq("test.docx"), nullable(String.class), any(byte[].class), isNull(), isNull(), isNull()))
                .thenThrow(new org.springframework.web.multipart.MaxUploadSizeExceededException(20L * 1024 * 1024));
        mvc.perform(multipart("/api/admin/listening/upload-async")
                .file(new MockMultipartFile("file", "test.docx", null, new byte[]{1})))
                .andExpect(status().is(413));
        verifyNoInteractions(uploads);
    }
    @BeforeEach void setup() {
        uploads = mock(ListeningUploadService.class);
        queue = mock(ExamUploadQueue.class);
        controller = new AdminListeningController(uploads, queue);
        mvc = MockMvcBuilders.standaloneSetup(controller).setControllerAdvice(new GlobalExceptionHandler()).build();
    }
    @Test void emptyAndWrongExtensionReturn400WithoutCreatingTasks() throws Exception {
        mvc.perform(multipart("/api/admin/listening/upload-async")
                .file(new MockMultipartFile("file", "test.docx", null, new byte[0]))).andExpect(status().isBadRequest());
        mvc.perform(multipart("/api/admin/listening/upload-async")
                .file(new MockMultipartFile("file", "test.pdf", null, new byte[]{1}))).andExpect(status().isBadRequest());
        verifyNoInteractions(uploads, queue);
    }
    @Test void validUploadReturns202AndQueuesTask() throws Exception {
        when(queue.accept(eq(Skill.LISTENING), isNull(), eq("TEST.DOCX"), nullable(String.class),
                any(byte[].class), isNull(), isNull(), isNull())).thenReturn(new ExamUploadQueue.Accepted("id", "PENDING"));
        mvc.perform(multipart("/api/admin/listening/upload-async")
                .file(new MockMultipartFile("file", "TEST.DOCX", null, new byte[]{1})))
                .andExpect(status().isAccepted());
    }
    @Test void fileReadFailureDoesNotCreateTask() throws Exception {
        var file = mock(org.springframework.web.multipart.MultipartFile.class);
        when(file.getOriginalFilename()).thenReturn("test.docx");
        when(file.getBytes()).thenThrow(new java.io.IOException("read failure"));
        org.junit.jupiter.api.Assertions.assertThrows(java.io.IOException.class,
                () -> controller.uploadAndParseAsync(null, file, null, null,null));
        verifyNoInteractions(uploads, queue);
    }

    @Test void pollingReturnsProcessingProgress() throws Exception {
        when(uploads.getTaskStatus("id")).thenReturn(ListeningUploadTaskStatusDto.builder()
                .taskId("id").status(TaskStatus.PROCESSING).progress(40).currentStep("Parsing").build());

        mvc.perform(get("/api/admin/listening/tasks/id/status"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.taskId").value("id"))
                .andExpect(jsonPath("$.status").value("PROCESSING"))
                .andExpect(jsonPath("$.progress").value(40))
                .andExpect(jsonPath("$.currentStep").value("Parsing"));
    }

    @Test void pollingReturnsPreviewAfterCompletion() throws Exception {
        when(uploads.getTaskStatus("id")).thenReturn(ListeningUploadTaskStatusDto.builder()
                .taskId("id").status(TaskStatus.COMPLETED).progress(100)
                .previewData(ListeningUploadPreviewDto.builder().testTitle("Listening preview").build()).build());

        mvc.perform(get("/api/admin/listening/tasks/id/status"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.previewData.testTitle").value("Listening preview"));
    }

    @Test void pollingUnknownTaskReturns404() throws Exception {
        when(uploads.getTaskStatus("missing")).thenThrow(new ResourceNotFoundException("Task not found"));

        mvc.perform(get("/api/admin/listening/tasks/missing/status"))
                .andExpect(status().isNotFound());
    }
}

