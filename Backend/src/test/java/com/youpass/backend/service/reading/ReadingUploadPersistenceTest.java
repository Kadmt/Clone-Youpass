package com.youpass.backend.service.reading;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.youpass.backend.dto.reading.upload.*;
import com.youpass.backend.entity.*;
import com.youpass.backend.enums.ReadingQuestionType;
import com.youpass.backend.repository.TestGroupRepository;
import com.youpass.backend.repository.reading.*;
import org.hibernate.SessionFactory;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.*;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.data.jpa.repository.support.JpaRepositoryFactory;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.SharedEntityManagerCreator;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionTemplate;
import java.util.List;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.any;

/** Isolated database; never loads application.properties or connects to the configured application DB. */
class ReadingUploadPersistenceTest {
    private SessionFactory factory;
    private jakarta.persistence.EntityManager em;
    private TransactionTemplate tx;
    private ReadingUploadService service;
    private ReadingAnswerRepository answers;

    @BeforeEach void setup() {
        factory = new Configuration()
                .addAnnotatedClass(TestGroup.class).addAnnotatedClass(ReadingPassage.class)
                .addAnnotatedClass(ReadingQuestionGroup.class).addAnnotatedClass(ReadingQuestion.class)
                .addAnnotatedClass(ReadingAnswer.class)
                .setProperty("hibernate.connection.driver_class", "org.h2.Driver")
                .setProperty("hibernate.connection.url", "jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=PostgreSQL")
                .setProperty("hibernate.hbm2ddl.auto", "create-drop")
                .buildSessionFactory();
        em = SharedEntityManagerCreator.createSharedEntityManager(factory);
        var repositories = new JpaRepositoryFactory(em);
        answers = mock(ReadingAnswerRepository.class,
                org.mockito.AdditionalAnswers.delegatesTo(repositories.getRepository(ReadingAnswerRepository.class)));
        var target = new ReadingUploadService(mock(ReadingUploadTaskRepository.class),
                repositories.getRepository(TestGroupRepository.class),
                repositories.getRepository(ReadingPassageRepository.class),
                repositories.getRepository(ReadingQuestionGroupRepository.class),
                repositories.getRepository(ReadingQuestionRepository.class), answers,
                new ObjectMapper(), new ReadingValidationService(), mock(com.youpass.backend.service.exam.ExamSnapshots.class), mock(com.youpass.backend.service.upload.ExamSources.class));
        var manager = new JpaTransactionManager(factory);
        tx = new TransactionTemplate(manager);
        var proxy = new ProxyFactory(target);
        proxy.setProxyTargetClass(true);
        proxy.addAdvice(new TransactionInterceptor(manager, new AnnotationTransactionAttributeSource()));
        service = (ReadingUploadService) proxy.getProxy();
    }

    @AfterEach void cleanup() { if (factory != null) factory.close(); }

    private SaveReadingTestRequest request() {
        return SaveReadingTestRequest.builder().testTitle("Diagram test").passages(List.of(
                PassagePreviewDto.builder().content("A passage").questionGroups(List.of(
                        QuestionGroupPreviewDto.builder().groupType(ReadingQuestionType.DIAGRAM_LABEL_COMPLETION)
                                .imageUrl("https://example.com/diagram.png").questions(List.of(
                                        QuestionPreviewDto.builder().questionNumber(1).questionText("Label 1")
                                                .questionType(ReadingQuestionType.DIAGRAM_LABEL_COMPLETION)
                                                .answer(AnswerPreviewDto.builder().answerKey(" Tree ")
                                                        .normalizedAnswer("CLIENT VALUE").build()).build()))
                                .build())).build())).build();
    }

    @Test void savesImageAndServerNormalizedAnswerAndReadsThemBack() {
        service.confirmAndSaveReadingTest(request());
        tx.executeWithoutResult(status -> {
            var group = em.createQuery("from ReadingQuestionGroup", ReadingQuestionGroup.class).getSingleResult();
            assertEquals("https://example.com/diagram.png", group.getImageUrl());
            assertEquals(ReadingQuestionType.DIAGRAM_LABEL_COMPLETION, group.getGroupType());
            var answer = em.createQuery("from ReadingAnswer", ReadingAnswer.class).getSingleResult();
            assertEquals("tree", answer.getNormalizedAnswer());
        });
    }

    @Test void failureWhileSavingAnswersRollsBackAllTables() {
        doThrow(new IllegalStateException("Simulated write failure")).when(answers).save(any(ReadingAnswer.class));
        assertThrows(IllegalStateException.class, () -> service.confirmAndSaveReadingTest(request()));
        tx.executeWithoutResult(status -> {
            for (String entity : List.of("TestGroup", "ReadingPassage", "ReadingQuestionGroup", "ReadingQuestion", "ReadingAnswer"))
                assertEquals(0L, em.createQuery("select count(e) from " + entity + " e", Long.class).getSingleResult());
        });
    }

    @Test void imageMigrationIsNullableAndRepeatable() throws Exception {
        try (var connection = java.sql.DriverManager.getConnection("jdbc:h2:mem:migration;MODE=PostgreSQL")) {
            var sql = new String(getClass().getResourceAsStream("/db/manual/20261116_reading_group_image.sql")
                    .readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
            try (var statement = connection.createStatement()) {
                statement.execute("create table reading_question_groups (id bigint primary key)");
                statement.execute(sql);
                statement.execute(sql);
                statement.execute("insert into reading_question_groups (id) values (1)");
                try (var result = statement.executeQuery("select image_url from reading_question_groups")) {
                    assertTrue(result.next());
                    assertNull(result.getString(1));
                }
            }
        }
    }
}
