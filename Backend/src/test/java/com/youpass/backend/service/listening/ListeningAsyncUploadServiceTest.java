package com.youpass.backend.service.listening;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.youpass.backend.dto.listening.upload.ListeningUploadPreviewDto;
import com.youpass.backend.service.extraction.DocumentExtractionManager;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class ListeningAsyncUploadServiceTest {
    @Test void nullParserOutputWithMetadataReturnsStructuralIssues() throws Exception {
        var progress = mock(ListeningUploadTaskProgressService.class);
        var extractor = mock(DocumentExtractionManager.class);
        var parser = mock(ListeningAiParserService.class);
        var service = new ListeningAsyncUploadService(progress, extractor, parser, new ObjectMapper(), new ListeningValidationService());
        when(extractor.extractText(any(java.io.InputStream.class), anyString(), nullable(String.class))).thenReturn("Document");
        service.processUploadTaskAsync("id", "test.docx", null, new byte[]{1}, "Title", 1L, 2400);
        var json = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(progress).completeTask(eq("id"), json.capture());
        assertTrue(json.getValue().contains("COLLECTION_EMPTY"));
        verify(progress, never()).failTask(anyString(), anyString());
    }
    @Test void nullTitlePreservesParserTitleAndCompletesWithStructuralIssues() throws Exception {
        var progress = mock(ListeningUploadTaskProgressService.class);
        var extractor = mock(DocumentExtractionManager.class);
        var parser = mock(ListeningAiParserService.class);
        var service = new ListeningAsyncUploadService(progress, extractor, parser, new ObjectMapper(), new ListeningValidationService());
        when(extractor.extractText(any(java.io.InputStream.class), anyString(), nullable(String.class))).thenReturn("Document");
        when(parser.parseDocument("Document")).thenReturn(ListeningUploadPreviewDto.builder().testTitle("Original").build());
        service.processUploadTaskAsync("id", "test.docx", null, new byte[]{1}, null, null, null);
        var json = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(progress).completeTask(eq("id"), json.capture());
        assertTrue(json.getValue().contains("Original"));
        assertTrue(json.getValue().contains("COLLECTION_EMPTY"));
        verify(progress, never()).failTask(anyString(), anyString());
    }
    @Test void emptyDocumentFailsBeforeCallingAi() throws Exception {
        var progress = mock(ListeningUploadTaskProgressService.class);
        var extractor = mock(DocumentExtractionManager.class);
        var parser = mock(ListeningAiParserService.class);
        var service = new ListeningAsyncUploadService(progress, extractor, parser, new ObjectMapper(), new ListeningValidationService());
        when(extractor.extractText(any(java.io.InputStream.class), anyString(), nullable(String.class))).thenReturn(" ");
        service.processUploadTaskAsync("id", "test.docx", null, new byte[]{1}, "", null, null);
        verify(progress).failTask(eq("id"), anyString());
        verifyNoInteractions(parser);
        verify(progress, never()).completeTask(anyString(), anyString());
    }
    @Test void initialProgressFailureIsHandled() {
        var progress = mock(ListeningUploadTaskProgressService.class);
        doThrow(new IllegalStateException("progress failure")).when(progress).updateProgress(eq("id"), eq(5), anyString());
        var extractor = mock(DocumentExtractionManager.class);
        var parser = mock(ListeningAiParserService.class);
        var service = new ListeningAsyncUploadService(progress, extractor, parser, new ObjectMapper(), new ListeningValidationService());
        service.processUploadTaskAsync("id", "test.docx", null, new byte[]{1}, null, null, null);
        verify(progress).failTask("id", "progress failure");
        verifyNoInteractions(extractor, parser);
    }
}
