package com.richmond.examscheduler.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** What the page calls the timetable, read from what the file is called. */
class TimetableEditionTest {

    @Test
    @DisplayName("a shipped file's name gives the semester and whether it is provisional")
    void readsTheShippedName() {
        assertEquals(new TimetableEdition("2026/27 first semester", true),
                TimetableEdition.fromFileName("exams-2026-2027-sem1-provisional.csv"));
        assertEquals(new TimetableEdition("2025/26 second semester", false),
                TimetableEdition.fromFileName("exams-2025-2026-sem2.csv"));
    }

    @Test
    @DisplayName("any other name is shown as it is rather than guessed at")
    void showsOtherNamesAsTheyAre() {
        assertEquals(new TimetableEdition("resit timetable", false),
                TimetableEdition.fromFileName("resit_timetable.csv"));
    }
}
