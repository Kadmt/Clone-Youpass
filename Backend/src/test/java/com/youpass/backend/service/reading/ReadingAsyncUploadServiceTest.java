package com.youpass.backend.service.reading;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.youpass.backend.dto.reading.upload.ReadingUploadPreviewDto;
import com.youpass.backend.service.extraction.DocumentExtractionManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class ReadingAsyncUploadServiceTest {
    @TempDir Path tempDirectory;
    private ReadingOriginalFileStorage storage() {
        return new ReadingOriginalFileStorage(tempDirectory.resolve("original"));
    }

    @Test void nullParserOutputWithMetadataReturnsStructuralIssues() throws Exception {
        var progress = mock(ReadingUploadTaskProgressService.class);
        var extractor = mock(DocumentExtractionManager.class);
        var parser = mock(ReadingAiParserService.class);
        var service = new ReadingAsyncUploadService(progress, extractor, parser, new ReadingValidationService(), new ObjectMapper(), storage());
        when(extractor.extractText(any(java.io.InputStream.class), anyString(), nullable(String.class))).thenReturn("Document");
        service.processUploadTaskAsync("id", "test.docx", null, new byte[]{1}, "Title", 1L);
        var json = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(progress).completeTask(eq("id"), json.capture());
        assertTrue(json.getValue().contains("COLLECTION_EMPTY"));
        verify(progress, never()).failTask(anyString(), anyString());
    }
    @Test void nullTitlePreservesParserTitleAndCompletesWithStructuralIssues() throws Exception {
        var progress = mock(ReadingUploadTaskProgressService.class);
        var extractor = mock(DocumentExtractionManager.class);
        var parser = mock(ReadingAiParserService.class);
        var service = new ReadingAsyncUploadService(progress, extractor, parser, new ReadingValidationService(), new ObjectMapper(), storage());
        when(extractor.extractText(any(java.io.InputStream.class), anyString(), nullable(String.class))).thenReturn("Document");
        when(parser.parseDocument("Document")).thenReturn(ReadingUploadPreviewDto.builder().testTitle("Original").build());
        service.processUploadTaskAsync("id", "test.docx", null, new byte[]{1}, null, null);
        var json = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(progress).completeTask(eq("id"), json.capture());
        assertTrue(json.getValue().contains("Original"));
        assertTrue(json.getValue().contains("COLLECTION_EMPTY"));
        verify(progress, never()).failTask(anyString(), anyString());
    }
    @Test void emptyDocumentFailsBeforeCallingAi() throws Exception {
        var progress = mock(ReadingUploadTaskProgressService.class);
        var extractor = mock(DocumentExtractionManager.class);
        var parser = mock(ReadingAiParserService.class);
        var service = new ReadingAsyncUploadService(progress, extractor, parser, new ReadingValidationService(), new ObjectMapper(), storage());
        when(extractor.extractText(any(java.io.InputStream.class), anyString(), nullable(String.class))).thenReturn(" ");
        service.processUploadTaskAsync("id", "test.docx", null, new byte[]{1}, "", null);
        assertArrayEquals(new byte[]{1}, Files.readAllBytes(tempDirectory.resolve("original/id.docx")));
        verify(progress).failTask(eq("id"), anyString());
        verifyNoInteractions(parser);
        verify(progress, never()).completeTask(anyString(), anyString());
    }
    @Test void initialProgressFailureIsHandled() {
        var progress = mock(ReadingUploadTaskProgressService.class);
        doThrow(new IllegalStateException("progress failure")).when(progress).updateProgress(eq("id"), eq(5), anyString());
        var extractor = mock(DocumentExtractionManager.class);
        var parser = mock(ReadingAiParserService.class);
        var service = new ReadingAsyncUploadService(progress, extractor, parser, new ReadingValidationService(), new ObjectMapper(), storage());
        service.processUploadTaskAsync("id", "test.docx", null, new byte[]{1}, null, null);
        verify(progress).failTask("id", "progress failure");
        verifyNoInteractions(extractor, parser);
    }

    @Test void storageFailureStopsProcessing() throws Exception {
        Files.createFile(tempDirectory.resolve("original"));
        var progress = mock(ReadingUploadTaskProgressService.class);
        var extractor = mock(DocumentExtractionManager.class);
        var parser = mock(ReadingAiParserService.class);
        var service = new ReadingAsyncUploadService(progress, extractor, parser, new ReadingValidationService(), new ObjectMapper(), storage());

        service.processUploadTaskAsync("id", "test.docx", null, new byte[]{1}, null, null);

        verify(progress).failTask(eq("id"), anyString());
        verifyNoInteractions(extractor, parser);
        verify(progress, never()).completeTask(anyString(), anyString());
    }
}

