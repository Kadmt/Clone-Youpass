package com.youpass.backend.service.reading;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.youpass.backend.dto.reading.upload.*;
import com.youpass.backend.entity.*;
import com.youpass.backend.enums.ReadingQuestionType;
import com.youpass.backend.enums.TaskStatus;
import com.youpass.backend.repository.TestGroupRepository;
import com.youpass.backend.repository.reading.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ReadingUploadServiceTest {

    @Mock
    private ReadingUploadTaskRepository taskRepository;

    @Mock
    private TestGroupRepository testGroupRepository;

    @Mock
    private ReadingPassageRepository passageRepository;

    @Mock
    private ReadingQuestionGroupRepository questionGroupRepository;

    @Mock
    private ReadingQuestionRepository questionRepository;

    @Mock
    private ReadingAnswerRepository answerRepository;

    private ReadingUploadService uploadService;

    @org.junit.jupiter.api.AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void rejectsInvalidPayloadBeforeAnyDatabaseWrite() {
        var request = SaveReadingTestRequest.builder().passages(List.of(
                PassagePreviewDto.builder().content(" ").build())).build();
        var ex = assertThrows(com.youpass.backend.exception.business.UploadValidationException.class,
                () -> uploadService.confirmAndSaveReadingTest(request));
        assertFalse(ex.getIssues().isEmpty());
        verifyNoInteractions(testGroupRepository, passageRepository, questionGroupRepository,
                questionRepository, answerRepository);
    }

    @Test
    void rejectsWrongTargetSkillBeforeCreatingTask() {
        var target = new TestGroup();
        target.setSkillType("listening");
        when(testGroupRepository.findById(1L)).thenReturn(Optional.of(target));
        assertThrows(IllegalArgumentException.class, () -> uploadService.initUploadTask("test.docx", 1L));
        verifyNoInteractions(taskRepository);
    }

    @BeforeEach
    void setUp() {
        Authentication auth = mock(Authentication.class);
        lenient().when(auth.getName()).thenReturn("admin");
        SecurityContext securityContext = mock(SecurityContext.class);
        lenient().when(securityContext.getAuthentication()).thenReturn(auth);
        SecurityContextHolder.setContext(securityContext);

        uploadService = new ReadingUploadService(
                taskRepository,
                testGroupRepository,
                passageRepository,
                questionGroupRepository,
                questionRepository,
                answerRepository,
                new ObjectMapper(),
                new ReadingValidationService()
        );
    }

    @Test
    @DisplayName("Khởi tạo task upload mới thành công ở trạng thái PENDING")
    void testInitUploadTask() {
        when(taskRepository.save(any(ReadingUploadTask.class))).thenAnswer(invocation -> invocation.getArgument(0));

        ReadingUploadTask task = uploadService.initUploadTask("cambridge18.docx", null);

        assertNotNull(task.getId());
        assertEquals(TaskStatus.PENDING, task.getStatus());
        assertEquals(0, task.getProgress());
        verify(taskRepository).save(any(ReadingUploadTask.class));
    }

    @Test
    @DisplayName("Lấy trạng thái task và deserialize preview JSON thành công")
    void testGetTaskStatus() throws Exception {
        ReadingUploadTask task = new ReadingUploadTask();
        task.setId("test-uuid-123");
        task.setStatus(TaskStatus.COMPLETED);
        task.setProgress(100);
        task.setCurrentStep("Hoàn tất!");
        task.setPreviewDataJson("{\"testTitle\":\"Test 1\",\"isSinglePart\":true,\"totalQuestions\":1,\"validCount\":1,\"warningCount\":0,\"passages\":[]}");

        when(taskRepository.findById("test-uuid-123")).thenReturn(Optional.of(task));

        ReadingUploadTaskStatusDto dto = uploadService.getTaskStatus("test-uuid-123");

        assertEquals("test-uuid-123", dto.getTaskId());
        assertEquals(TaskStatus.COMPLETED, dto.getStatus());
        assertEquals(100, dto.getProgress());
        assertNotNull(dto.getPreviewData());
        assertEquals("Test 1", dto.getPreviewData().getTestTitle());
    }

    @Test
    @DisplayName("Lưu đề thi mới vào đủ 5 bảng: test_groups, reading_passages, reading_question_groups, reading_questions, reading_answers")
    void testConfirmAndSaveReadingTest_Success() {
        when(testGroupRepository.save(any(TestGroup.class))).thenAnswer(invocation -> {
            TestGroup tg = invocation.getArgument(0);
            tg.setId(10L);
            return tg;
        });

        when(passageRepository.save(any(ReadingPassage.class))).thenAnswer(invocation -> {
            ReadingPassage p = invocation.getArgument(0);
            p.setId(20L);
            return p;
        });

        when(questionGroupRepository.save(any(ReadingQuestionGroup.class))).thenAnswer(invocation -> {
            ReadingQuestionGroup qg = invocation.getArgument(0);
            qg.setId(30L);
            return qg;
        });

        when(questionRepository.save(any(ReadingQuestion.class))).thenAnswer(invocation -> {
            ReadingQuestion q = invocation.getArgument(0);
            q.setId(40L);
            return q;
        });

        when(answerRepository.save(any(ReadingAnswer.class))).thenAnswer(invocation -> {
            ReadingAnswer a = invocation.getArgument(0);
            a.setId(50L);
            return a;
        });

        QuestionPreviewDto questionDto = QuestionPreviewDto.builder()
                .questionNumber(1)
                .questionText("Urban farming reduces water usage.")
                .questionType(ReadingQuestionType.IDENTIFYING_INFORMATION)
                .optionsJson("[\"TRUE\", \"FALSE\", \"NOT GIVEN\"]")
                .answer(AnswerPreviewDto.builder()
                        .answerKey("TRUE")
                        .explanation("Paragraph 2 explicitly confirms.")
                        .quoteInPassage("Reduces water usage by 70%.")
                        .build())
                .build();

        QuestionGroupPreviewDto groupDto = QuestionGroupPreviewDto.builder()
                .orderIndex(1)
                .groupType(ReadingQuestionType.IDENTIFYING_INFORMATION)
                .instruction("Write TRUE, FALSE or NOT GIVEN")
                .questions(new ArrayList<>(List.of(questionDto)))
                .build();

        PassagePreviewDto passageDto = PassagePreviewDto.builder()
                .orderIndex(1)
                .title("Passage 1: Urban Farming")
                .content("Passage content...")
                .questionGroups(new ArrayList<>(List.of(groupDto)))
                .build();

        SaveReadingTestRequest request = SaveReadingTestRequest.builder()
                .testTitle("Cambridge IELTS 18 - Test 1")
                .passages(new ArrayList<>(List.of(passageDto)))
                .build();

        Map<String, Object> result = uploadService.confirmAndSaveReadingTest(request);

        assertNotNull(result);
        assertEquals(true, result.get("success"));
        assertEquals(10L, result.get("testGroupId"));
        assertEquals(1, result.get("passagesSaved"));
        assertEquals(1, result.get("questionsSaved"));

        verify(testGroupRepository, times(1)).save(any(TestGroup.class));
        verify(passageRepository, times(1)).save(any(ReadingPassage.class));
        verify(questionGroupRepository, times(1)).save(any(ReadingQuestionGroup.class));
        verify(questionRepository, times(1)).save(any(ReadingQuestion.class));
        verify(answerRepository, times(1)).save(any(ReadingAnswer.class));
    }
}
