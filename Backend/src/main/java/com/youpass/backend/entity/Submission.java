package com.youpass.backend.entity;

import com.youpass.backend.enums.SubmissionStatus;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

@Entity
@Table(name = "submissions")
@Getter
@Setter
public class Submission {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column( name = "status")
    private SubmissionStatus status = SubmissionStatus.COMPLETED;

    @ManyToOne
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(name = "skill_type")
    private String skillType;

    @Column(name = "reference_id")
    private Long referenceId;

    @Column(name = "attempt_id")
    private Long attemptId;

    @Column(name = "answer_data", columnDefinition = "TEXT")
    private String answerData;

    @Column(name = "score")
    private Integer score;


    @Column(name = "duration")
    private Integer duration;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @OneToOne(mappedBy = "submission")   // lấy feedback qua submission - không cần tách riêng thành feedbackRepo
    private WritingFeedback feedback;
}
