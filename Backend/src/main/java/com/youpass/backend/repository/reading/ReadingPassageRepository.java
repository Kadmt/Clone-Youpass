package com.youpass.backend.repository.reading;

import com.youpass.backend.entity.ReadingPassage;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;


@Repository
public interface ReadingPassageRepository extends JpaRepository<ReadingPassage, Long> {

    @org.springframework.data.jpa.repository.Query(value="select * from reading_passages where editor_status='PUBLISHED' order by id", nativeQuery=true)
    List<ReadingPassage> findPublished();

    @org.springframework.data.jpa.repository.Query(value="select * from reading_passages where editor_status='PUBLISHED' and id=:id", nativeQuery=true)
    java.util.Optional<ReadingPassage> findPublishedById(long id);

    // tìm test group theo Id
    public List<ReadingPassage> findByTestGroupId(Long testGroupId);
    @org.springframework.data.jpa.repository.Query(value="select * from reading_passages where test_group_id=:testGroupId and editor_status='PUBLISHED' order by order_index,id", nativeQuery=true)
    List<ReadingPassage> findByTestGroupIdOrderByOrderIndexAsc(Long testGroupId);



}
