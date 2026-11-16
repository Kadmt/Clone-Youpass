package com.youpass.backend.entity;


import com.youpass.backend.enums.ReadingQuestionType;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "reading_questions")
@Getter
@Setter
public class ReadingQuestion implements GradableQuestion{

    @Id
    @GeneratedValue( strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne
    @JoinColumn( name = "passage_id", nullable = false)
    private ReadingPassage passage;

    @Column( name = "question_text", columnDefinition = "TEXT")
    private String questionText;

    @Column( name = "question_type")
    @Enumerated(EnumType.STRING)
    private ReadingQuestionType questionType;

    @Column( name = "correct_answer")
    private String correctAnswer;

    @Column( name = "options_json", columnDefinition = "TEXT")
    private String optionsJson;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "question_group_id")
    private ReadingQuestionGroup questionGroup;

    @Column(name = "order_index")
    private Integer orderIndex;

    @OneToMany(mappedBy = "question", cascade = CascadeType.ALL, orphanRemoval = true)
    private java.util.List<ReadingAnswer> answers = new java.util.ArrayList<>();
}
