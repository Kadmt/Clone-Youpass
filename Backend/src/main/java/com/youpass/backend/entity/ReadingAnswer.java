package com.youpass.backend.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "reading_answers")
@Getter
@Setter
public class ReadingAnswer {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "question_id", nullable = false)
    @JsonIgnore
    private ReadingQuestion question;

    @Column(name = "answer_key")
    private String answerKey;

    @Column(name = "normalized_answer")
    private String normalizedAnswer;

    @Column(name = "is_primary")
    private Boolean isPrimary = true;

    @Column(name = "explanation", columnDefinition = "TEXT")
    private String explanation;

    @Column(name = "quote_in_passage", columnDefinition = "TEXT")
    private String quoteInPassage;

    @Column(name = "paragraph_reference")
    private String paragraphReference;

    @Column(name = "transcript_reference", columnDefinition = "TEXT")
    private String transcriptReference;
}
