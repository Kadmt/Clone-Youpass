package com.youpass.backend.repository;

import com.youpass.backend.entity.TestGroup;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;


@Repository
public interface TestGroupRepository extends JpaRepository<TestGroup, Long> {
    @org.springframework.data.jpa.repository.Query(value = """
            select g.* from test_groups g join current_published_exam_groups v on v.group_id=g.id
            where lower(g.skill_type)=:skill order by g.id
            """, nativeQuery=true)
    List<TestGroup> findPublishedBySkill(String skill);

    @org.springframework.data.jpa.repository.Query(value = """
            select g.* from test_groups g join current_published_exam_groups v on v.group_id=g.id
            where lower(g.skill_type)=:skill and g.id=:id
            """, nativeQuery=true)
    java.util.Optional<TestGroup> findPublishedById(long id, String skill);
}
