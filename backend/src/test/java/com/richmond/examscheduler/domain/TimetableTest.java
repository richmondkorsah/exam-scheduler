package com.richmond.examscheduler.domain;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TimetableTest {

    private static final LocalDate MON = LocalDate.of(2026, 12, 14);
    private static final LocalDate TUE = LocalDate.of(2026, 12, 15);
    private static final LocalTime MORNING = LocalTime.of(7, 30);
    private static final LocalTime AFTERNOON = LocalTime.of(11, 30);

    private static ExamEntry sitting(String code, LocalDate date, LocalTime time) {
        return new ExamEntry(code, "Title of " + code, date, time, null, null, "ONSITE");
    }

    private static long idOf(Timetable timetable, String code, LocalDate date) {
        return timetable.sittings().stream()
                .filter(s -> s.getCourseCode().equals(code) && s.getExamDate().equals(date))
                .findFirst().orElseThrow().getId();
    }

    @Test
    void sortsIntoScheduleOrder() {
        Timetable timetable = Timetable.of(List.of(
                sitting("MATH122", TUE, MORNING),
                sitting("DCIT205", MON, AFTERNOON),
                sitting("UGRC110", MON, MORNING),
                sitting("DCIT201", MON, MORNING)));

        assertEquals(List.of("DCIT201", "UGRC110", "DCIT205", "MATH122"),
                timetable.sittings().stream().map(ExamEntry::getCourseCode).toList());
    }

    @Test
    void anIdBelongsToTheSittingNotToItsRow() {
        List<ExamEntry> rows = new ArrayList<>(List.of(
                sitting("DCIT204", TUE, MORNING),
                sitting("UGRC150", MON, MORNING),
                sitting("UGRC150", TUE, AFTERNOON)));
        Timetable before = Timetable.of(rows);

        // A reissue adds a paper ahead of everything else and reorders the file.
        rows.addFirst(sitting("ABCS314", MON, MORNING));
        rows.add(rows.removeFirst());
        Timetable after = Timetable.of(rows);

        for (String code : List.of("DCIT204", "UGRC150")) {
            assertEquals(idOf(before, code, TUE), idOf(after, code, TUE), code + " changed id");
        }
        assertEquals(idOf(before, "UGRC150", MON), idOf(after, "UGRC150", MON));
    }

    @Test
    void aMovedPaperIsADifferentSitting() {
        Timetable published = Timetable.of(List.of(sitting("DCIT204", TUE, MORNING)));
        Timetable reissued = Timetable.of(List.of(sitting("DCIT204", TUE, AFTERNOON)));

        // A choice stored against the old slot must match nothing, never the new one.
        assertNotEquals(published.sittings().getFirst().getId(), reissued.sittings().getFirst().getId());
    }

    @Test
    void keepsTwoRowsOfOneSlotApart() {
        // Same course, date and time, split across two rows of the source.
        Timetable timetable = Timetable.of(List.of(
                new ExamEntry("STAT226", "Statistics", TUE, MORNING, null, "Main", "ONSITE"),
                new ExamEntry("STAT226", "Statistics", TUE, MORNING, null, "City", "ONSITE")));

        assertEquals(2, timetable.size());
        assertNotEquals(timetable.sittings().get(0).getId(), timetable.sittings().get(1).getId());
    }

    @Test
    void dropsExactRepeats() {
        Timetable timetable = Timetable.of(List.of(
                sitting("DCIT204", TUE, MORNING),
                sitting("DCIT204", TUE, MORNING)));

        assertEquals(1, timetable.size());
    }

    @Test
    void itsVersionFollowsItsContent() {
        List<ExamEntry> rows = List.of(sitting("DCIT204", TUE, MORNING), sitting("UGRC150", MON, MORNING));
        String version = Timetable.of(rows).version();

        assertEquals(version, Timetable.of(rows.reversed()).version(), "row order changed the version");
        assertNotEquals(version, Timetable.of(List.of(sitting("DCIT204", TUE, MORNING))).version());
        assertNotEquals(version, Timetable.of(List.of(sitting("DCIT204", TUE, MORNING),
                new ExamEntry("UGRC150", "Renamed", MON, MORNING, null, null, "ONSITE"))).version(),
                "a retitled course must change the version, or the picker keeps the old title");
    }

    @Test
    void idsFitInAJavaScriptNumber() {
        Timetable timetable = Timetable.of(List.of(
                sitting("DCIT204", TUE, MORNING), sitting("UGRC150", MON, MORNING)));

        for (ExamEntry entry : timetable.sittings()) {
            assertTrue(entry.getId() > 0 && entry.getId() <= (1L << 53) - 1, "id out of range: " + entry.getId());
        }
    }

    @Test
    void findsACourseBySpellingIndependentKey() {
        Timetable timetable = Timetable.of(List.of(
                sitting("DCIT 204", TUE, MORNING),
                sitting("UGRC150", MON, MORNING),
                sitting("UGRC150", TUE, AFTERNOON)));

        assertEquals(1, timetable.sittingsFor(List.of("DCIT204")).size());
        assertEquals(List.of(MON, TUE, TUE), timetable.sittingsFor(List.of("UGRC150", "DCIT204")).stream()
                .map(ExamEntry::getExamDate).toList());
        assertEquals(2, timetable.courseCount());
        assertTrue(timetable.sittingsFor(List.of("NOPE999")).isEmpty());
    }
}
