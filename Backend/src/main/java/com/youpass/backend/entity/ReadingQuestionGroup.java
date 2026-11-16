package com.youpass.backend.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.youpass.backend.enums.ReadingQuestionType;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "reading_question_groups")
@Getter
@Setter
public class ReadingQuestionGroup {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "passage_id", nullable = false)
    @JsonIgnore
    private ReadingPassage passage;

    @Column(name = "order_index")
    private Integer orderIndex;

    @Column(name = "group_type")
    @Enumerated(EnumType.STRING)
    private ReadingQuestionType groupType;

    @Column(name = "instruction", columnDefinition = "TEXT")
    private String instruction;

    @Column(name = "shared_content", columnDefinition = "TEXT")
    private String sharedContent;

    @Column(name = "image_url", columnDefinition = "TEXT")
    private String imageUrl;

    @OneToMany(mappedBy = "questionGroup", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("orderIndex ASC, id ASC")
    private List<ReadingQuestion> questions = new ArrayList<>();
}
