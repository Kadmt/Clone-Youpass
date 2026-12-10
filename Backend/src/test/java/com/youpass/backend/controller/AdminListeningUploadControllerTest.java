package com.youpass.backend.controller;

import com.youpass.backend.entity.ListeningUploadTask;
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
    private ListeningAsyncUploadService async;
    private ListeningUploadTaskProgressService progress;
    private AdminListeningController controller;
    private MockMvc mvc;

    @Test void missingFileReturns400() throws Exception {
        mvc.perform(multipart("/api/admin/listening/upload-async")).andExpect(status().isBadRequest());
        verifyNoInteractions(uploads, async);
    }

    @Test void uploadSizeExceptionReturns413() throws Exception {
        when(uploads.initUploadTask("test.docx", null))
                .thenThrow(new org.springframework.web.multipart.MaxUploadSizeExceededException(20L * 1024 * 1024));
        mvc.perform(multipart("/api/admin/listening/upload-async")
                .file(new MockMultipartFile("file", "test.docx", null, new byte[]{1})))
                .andExpect(status().is(413));
        verifyNoInteractions(async);
    }
    @BeforeEach void setup() {
        uploads = mock(ListeningUploadService.class);
        async = mock(ListeningAsyncUploadService.class);
        progress = mock(ListeningUploadTaskProgressService.class);
        controller = new AdminListeningController(uploads, async, progress);
        mvc = MockMvcBuilders.standaloneSetup(controller).setControllerAdvice(new GlobalExceptionHandler()).build();
    }
    @Test void emptyAndWrongExtensionReturn400WithoutCreatingTasks() throws Exception {
        mvc.perform(multipart("/api/admin/listening/upload-async")
                .file(new MockMultipartFile("file", "test.docx", null, new byte[0]))).andExpect(status().isBadRequest());
        mvc.perform(multipart("/api/admin/listening/upload-async")
                .file(new MockMultipartFile("file", "test.pdf", null, new byte[]{1}))).andExpect(status().isBadRequest());
        verifyNoInteractions(uploads, async);
    }
    @Test void validUploadReturns202AndQueuesTask() throws Exception {
        var task = new ListeningUploadTask(); task.setId("id");
        when(uploads.initUploadTask("TEST.DOCX", null)).thenReturn(task);
        mvc.perform(multipart("/api/admin/listening/upload-async")
                .file(new MockMultipartFile("file", "TEST.DOCX", null, new byte[]{1})))
                .andExpect(status().isAccepted());
        verify(async).processUploadTaskAsync(eq("id"), eq("TEST.DOCX"), nullable(String.class),
                any(byte[].class), isNull(), isNull(), isNull());
    }
    @Test void executorRejectionFailsTaskAndReturns503() throws Exception {
        var task = new ListeningUploadTask(); task.setId("id");
        when(uploads.initUploadTask("test.docx", null)).thenReturn(task);
        doThrow(new org.springframework.core.task.TaskRejectedException("busy")).when(async)
                .processUploadTaskAsync(anyString(), anyString(), nullable(String.class), any(byte[].class), isNull(), isNull(), isNull());
        mvc.perform(multipart("/api/admin/listening/upload-async")
                .file(new MockMultipartFile("file", "test.docx", null, new byte[]{1})))
                .andExpect(status().isServiceUnavailable());
        verify(progress).failTask(eq("id"), anyString());
    }
    @Test void fileReadFailureDoesNotCreateTask() throws Exception {
        var file = mock(org.springframework.web.multipart.MultipartFile.class);
        when(file.getOriginalFilename()).thenReturn("test.docx");
        when(file.getBytes()).thenThrow(new java.io.IOException("read failure"));
        org.junit.jupiter.api.Assertions.assertThrows(java.io.IOException.class,
                () -> controller.uploadAndParseAsync(file, null, null,null));
        verifyNoInteractions(uploads, async, progress);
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

