package com.richmond.examscheduler.service;

import com.richmond.examscheduler.domain.ExamEntry;
import com.richmond.examscheduler.domain.Timetable;
import com.richmond.examscheduler.service.TimetableCsv.Candidate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Which of the shipped timetables is served, decided by the calendar rather than a file name. */
class TimetableCsvTest {

    private static final Candidate SECOND_SEMESTER =
            candidate("exams-2025-2026-sem2.csv", "2026-08-29", "2026-09-20");
    private static final Candidate FIRST_SEMESTER =
            candidate("exams-2026-2027-sem1.csv", "2027-01-23", "2027-02-14");

    @Test
    @DisplayName("the semester whose exams are still to come is served, from the day the last one ends")
    void servesTheTimetableStillToCome() {
        List<Candidate> both = List.of(FIRST_SEMESTER, SECOND_SEMESTER);

        assertEquals(SECOND_SEMESTER, TimetableCsv.choose(both, LocalDate.of(2026, 8, 1)));
        assertEquals(SECOND_SEMESTER, TimetableCsv.choose(both, LocalDate.of(2026, 9, 20)));
        assertEquals(FIRST_SEMESTER, TimetableCsv.choose(both, LocalDate.of(2026, 9, 21)));
        assertEquals(FIRST_SEMESTER, TimetableCsv.choose(both, LocalDate.of(2027, 2, 1)));
    }

    @Test
    @DisplayName("once every exam period is over, the latest is served")
    void servesTheLatestWhenAllAreOver() {
        assertEquals(FIRST_SEMESTER,
                TimetableCsv.choose(List.of(SECOND_SEMESTER, FIRST_SEMESTER), LocalDate.of(2027, 6, 1)));
    }

    @Test
    @DisplayName("two timetables for overlapping dates stop the start, naming both")
    void refusesToGuessBetweenOverlappingTimetables() {
        Candidate reissue = candidate("exams-2026-2027-sem1-final.csv", "2027-01-25", "2027-02-16");

        IllegalStateException refused = assertThrows(IllegalStateException.class,
                () -> TimetableCsv.choose(List.of(FIRST_SEMESTER, reissue), LocalDate.of(2026, 12, 25)));
        assertTrue(refused.getMessage().contains("exams-2026-2027-sem1.csv"), refused.getMessage());
        assertTrue(refused.getMessage().contains("exams-2026-2027-sem1-final.csv"), refused.getMessage());
    }

    private static Candidate candidate(String name, String first, String last) {
        return new Candidate(name, Timetable.of(List.of(
                sitting("DCIT101", first), sitting("DCIT102", last))));
    }

    private static ExamEntry sitting(String code, String date) {
        return new ExamEntry(code, "A COURSE", LocalDate.parse(date), LocalTime.of(7, 30), null, null, null);
    }
}
