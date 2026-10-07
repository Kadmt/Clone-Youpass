package com.youpass.backend.repository.listening;

import com.youpass.backend.entity.ListeningTrack;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ListeningTrackRepository extends JpaRepository<ListeningTrack, Long> {
    public List<ListeningTrack> findByTestGroupIdOrderByOrderIndexAsc(Long testGroupId);

}
