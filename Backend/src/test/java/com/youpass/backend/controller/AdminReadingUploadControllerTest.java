package com.youpass.backend.controller;

import com.youpass.backend.entity.ReadingUploadTask;
import com.youpass.backend.service.reading.*;
import com.youpass.backend.exception.GlobalExceptionHandler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class AdminReadingUploadControllerTest {
    private ReadingUploadService uploads;
    private ReadingAsyncUploadService async;
    private ReadingUploadTaskProgressService progress;
    private AdminReadingController controller;
    private MockMvc mvc;

    @Test void missingFileReturns400() throws Exception {
        mvc.perform(multipart("/api/admin/reading/upload-async")).andExpect(status().isBadRequest());
        verifyNoInteractions(uploads, async);
    }

    @Test void uploadSizeExceptionReturns413() throws Exception {
        when(uploads.initUploadTask("test.docx", null))
                .thenThrow(new org.springframework.web.multipart.MaxUploadSizeExceededException(20L * 1024 * 1024));
        mvc.perform(multipart("/api/admin/reading/upload-async")
                .file(new MockMultipartFile("file", "test.docx", null, new byte[]{1})))
                .andExpect(status().is(413));
        verifyNoInteractions(async);
    }

    @Test void invalidSaveReturnsFieldIssuesAndMalformedJsonReturns400() throws Exception {
        when(uploads.confirmAndSaveReadingTest(any())).thenThrow(
                new com.youpass.backend.exception.business.UploadValidationException(java.util.List.of(
                        new com.youpass.backend.dto.listening.upload.ValidationIssueDto("COLLECTION_EMPTY",
                                com.youpass.backend.enums.SeverityLevel.ERROR, "passages", "Danh sách rỗng"))));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .post("/api/admin/reading/confirm-save").contentType("application/json").content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                        .jsonPath("$.issues[0].fieldPath").value("passages"));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .post("/api/admin/reading/confirm-save").contentType("application/json").content("{"))
                .andExpect(status().isBadRequest());
    }
    @BeforeEach void setup() {
        uploads = mock(ReadingUploadService.class);
        async = mock(ReadingAsyncUploadService.class);
        progress = mock(ReadingUploadTaskProgressService.class);
        controller = new AdminReadingController(uploads, async, progress);
        mvc = MockMvcBuilders.standaloneSetup(controller).setControllerAdvice(new GlobalExceptionHandler()).build();
    }
    @Test void emptyAndWrongExtensionReturn400WithoutCreatingTasks() throws Exception {
        mvc.perform(multipart("/api/admin/reading/upload-async")
                .file(new MockMultipartFile("file", "test.docx", null, new byte[0]))).andExpect(status().isBadRequest());
        mvc.perform(multipart("/api/admin/reading/upload-async")
                .file(new MockMultipartFile("file", "test.pdf", null, new byte[]{1}))).andExpect(status().isBadRequest());
        verifyNoInteractions(uploads, async);
    }
    @Test void validUploadReturns202AndQueuesTask() throws Exception {
        var task = new ReadingUploadTask(); task.setId("id");
        when(uploads.initUploadTask("TEST.DOCX", null)).thenReturn(task);
        mvc.perform(multipart("/api/admin/reading/upload-async")
                .file(new MockMultipartFile("file", "TEST.DOCX", null, new byte[]{1})))
                .andExpect(status().isAccepted());
        verify(async).processUploadTaskAsync(eq("id"), eq("TEST.DOCX"), nullable(String.class),
                any(byte[].class), isNull(), isNull());
    }
    @Test void executorRejectionFailsTaskAndReturns503() throws Exception {
        var task = new ReadingUploadTask(); task.setId("id");
        when(uploads.initUploadTask("test.docx", null)).thenReturn(task);
        doThrow(new org.springframework.core.task.TaskRejectedException("busy")).when(async)
                .processUploadTaskAsync(anyString(), anyString(), nullable(String.class), any(byte[].class), isNull(), isNull());
        mvc.perform(multipart("/api/admin/reading/upload-async")
                .file(new MockMultipartFile("file", "test.docx", null, new byte[]{1})))
                .andExpect(status().isServiceUnavailable());
        verify(progress).failTask(eq("id"), anyString());
    }
    @Test void fileReadFailureDoesNotCreateTask() throws Exception {
        var file = mock(org.springframework.web.multipart.MultipartFile.class);
        when(file.getOriginalFilename()).thenReturn("test.docx");
        when(file.getBytes()).thenThrow(new java.io.IOException("read failure"));
        org.junit.jupiter.api.Assertions.assertThrows(java.io.IOException.class,
                () -> controller.uploadAndParseAsync(file, null, null));
        verifyNoInteractions(uploads, async, progress);
    }
}

