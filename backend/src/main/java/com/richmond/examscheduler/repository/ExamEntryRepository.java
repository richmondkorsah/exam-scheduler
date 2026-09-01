package com.richmond.examscheduler.repository;

import com.richmond.examscheduler.domain.ExamEntry;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.Collection;
import java.util.List;

public interface ExamEntryRepository extends JpaRepository<ExamEntry, Long> {

    List<ExamEntry> findAllByOrderByExamDateAscStartTimeAscCourseCodeAsc();

    @Query("""
            select e from ExamEntry e
            where e.codeKey in :codes
            order by e.examDate asc, e.startTime asc, e.courseCode asc
            """)
    List<ExamEntry> findByCourseCodes(Collection<String> codes);
}
