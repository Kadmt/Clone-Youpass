package com.youpass.backend.entity;


import com.youpass.backend.enums.WritingTaskNumber;
import com.youpass.backend.enums.WritingTaskType;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;


@Entity
@Table(name = "writing_prompts")
@Getter
@Setter
public class WritingPrompt {

    @Id
    @GeneratedValue( strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne
    @JoinColumn( name = "test_group_id")
    private TestGroup testGroup;

    @Column( name = "order_index")
    private Long orderIndex;

    @Enumerated(EnumType.STRING)
    @Column( name = "task_number")
    private WritingTaskNumber taskNumber;

    @Column( name = "title")
    private String title;

    @Column( name = "content", columnDefinition = "TEXT")
    private String content;  // đề bài

    @Enumerated(EnumType.STRING)
    @Column( name = "type", nullable = false)
    private WritingTaskType type;

    @Column( name = "image_url")
    private String imageUrl;
}
