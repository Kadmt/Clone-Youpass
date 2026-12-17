package com.youpass.backend.controller;

import com.youpass.backend.service.upload.ExamUploadQueue;
import com.youpass.backend.service.upload.ExamUploadQueue.Skill;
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
    private ExamUploadQueue queue;
    private AdminReadingController controller;
    private MockMvc mvc;

    @Test void missingFileReturns400() throws Exception {
        mvc.perform(multipart("/api/admin/reading/upload-async")).andExpect(status().isBadRequest());
        verifyNoInteractions(uploads, queue);
    }

    @Test void uploadSizeExceptionReturns413() throws Exception {
        when(queue.accept(any(), isNull(), eq("test.docx"), nullable(String.class), any(byte[].class), isNull(), isNull(), isNull()))
                .thenThrow(new org.springframework.web.multipart.MaxUploadSizeExceededException(20L * 1024 * 1024));
        mvc.perform(multipart("/api/admin/reading/upload-async")
                .file(new MockMultipartFile("file", "test.docx", null, new byte[]{1})))
                .andExpect(status().is(413));
        verifyNoInteractions(uploads);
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
        queue = mock(ExamUploadQueue.class);
        controller = new AdminReadingController(uploads, queue);
        mvc = MockMvcBuilders.standaloneSetup(controller).setControllerAdvice(new GlobalExceptionHandler()).build();
    }
    @Test void emptyAndWrongExtensionReturn400WithoutCreatingTasks() throws Exception {
        mvc.perform(multipart("/api/admin/reading/upload-async")
                .file(new MockMultipartFile("file", "test.docx", null, new byte[0]))).andExpect(status().isBadRequest());
        mvc.perform(multipart("/api/admin/reading/upload-async")
                .file(new MockMultipartFile("file", "test.pdf", null, new byte[]{1}))).andExpect(status().isBadRequest());
        verifyNoInteractions(uploads, queue);
    }
    @Test void validUploadReturns202AndQueuesTask() throws Exception {
        when(queue.accept(eq(Skill.READING), isNull(), eq("TEST.DOCX"), nullable(String.class),
                any(byte[].class), isNull(), isNull(), isNull())).thenReturn(new ExamUploadQueue.Accepted("id", "PENDING"));
        mvc.perform(multipart("/api/admin/reading/upload-async")
                .file(new MockMultipartFile("file", "TEST.DOCX", null, new byte[]{1})))
                .andExpect(status().isAccepted());
    }
    @Test void fileReadFailureDoesNotCreateTask() throws Exception {
        var file = mock(org.springframework.web.multipart.MultipartFile.class);
        when(file.getOriginalFilename()).thenReturn("test.docx");
        when(file.getBytes()).thenThrow(new java.io.IOException("read failure"));
        org.junit.jupiter.api.Assertions.assertThrows(java.io.IOException.class,
                () -> controller.uploadAndParseAsync(null, file, null, null));
        verifyNoInteractions(uploads, queue);
    }
}

