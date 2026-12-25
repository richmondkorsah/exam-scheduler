package com.richmond.examscheduler;

import com.richmond.examscheduler.domain.ExamEntry;
import com.richmond.examscheduler.domain.Timetable;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/** The application starts, with the timetable it ships. */
@SpringBootTest
class BackendApplicationTests {

    @Autowired
    private Timetable timetable;

    @Test
    void loadsTheShippedTimetable() {
        assertFalse(timetable.isEmpty(), "the shipped CSV loaded no sittings");

        Set<Long> ids = new HashSet<>();
        for (ExamEntry sitting : timetable.sittings()) {
            ids.add(sitting.getId());
        }
        assertEquals(timetable.size(), ids.size(), "two sittings share an id");
    }
}
