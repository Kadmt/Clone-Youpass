package com.youpass.backend.repository.listening;

import com.youpass.backend.entity.ListeningTrack;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ListeningTrackRepository extends JpaRepository<ListeningTrack, Long> {

    @org.springframework.data.jpa.repository.Query(value="select * from listening_tracks where editor_status='PUBLISHED' order by id", nativeQuery=true)
    List<ListeningTrack> findPublished();

    @org.springframework.data.jpa.repository.Query(value="select * from listening_tracks where editor_status='PUBLISHED' and id=:id", nativeQuery=true)
    java.util.Optional<ListeningTrack> findPublishedById(long id);
    @org.springframework.data.jpa.repository.Query(value="select * from listening_tracks where test_group_id=:testGroupId and editor_status='PUBLISHED' order by order_index,id", nativeQuery=true)
    List<ListeningTrack> findByTestGroupIdOrderByOrderIndexAsc(Long testGroupId);

}
