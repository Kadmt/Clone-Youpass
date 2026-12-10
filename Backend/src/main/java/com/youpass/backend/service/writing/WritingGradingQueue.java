package com.youpass.backend.service.writing;

import com.youpass.backend.entity.WritingFeedback;
import com.youpass.backend.repository.writing.WritingFeedBackRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class WritingGradingQueue {
    public record Claim(long submissionId,UUID token) {}
    private final JdbcTemplate db;
    private final WritingFeedBackRepository feedbacks;

    public Optional<Claim> claim() {
        return db.query("""
                with next as (
                    select submission_id from writing_grading_jobs where available_at <= clock_timestamp()
                    order by available_at,submission_id limit 1 for update skip locked
                )
                update writing_grading_jobs j set claim_token=?,available_at=clock_timestamp()+interval '10 minutes'
                from next where next.submission_id=j.submission_id returning j.submission_id,j.claim_token
                """,(rs,n) -> new Claim(rs.getLong(1),rs.getObject(2,UUID.class)),UUID.randomUUID()).stream().findFirst();
    }

    private boolean takeResult(Claim claim) {
        return db.update("delete from writing_grading_jobs where submission_id=? and claim_token=?",
                claim.submissionId(),claim.token()) == 1;
    }

    @Transactional
    public void complete(Claim claim,WritingFeedback feedback) {
        if (!takeResult(claim)) return;
        feedbacks.findBySubmissionId(claim.submissionId()).ifPresent(old -> feedback.setId(old.getId()));
        feedbacks.save(feedback);
        db.update("update submissions set status='COMPLETED',score=? where id=?",
                Math.round(feedback.getOverallBand()*10),claim.submissionId());
    }

    @Transactional
    public void fail(Claim claim) {
        if (takeResult(claim))
            db.update("update submissions set status='FAILED' where id=?",claim.submissionId());
    }
}
