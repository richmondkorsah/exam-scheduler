package com.richmond.examscheduler.parser;

import com.richmond.examscheduler.domain.ExamEntry;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PdfTimetableParserTest {

    private final PdfTimetableParser parser = new PdfTimetableParser();

    @Test
    @DisplayName("rows that carry their own date and time")
    void parsesSelfContainedRows() {
        String text = """
                DCIT 204    12/12/2026    9:00AM-11:00AM    JQB 12
                MATH 122    14/12/2026    7:30AM-9:30AM     NNB 3
                """;

        List<ExamEntry> entries = parser.parseText(text).entries();

        assertEquals(2, entries.size());
        ExamEntry first = entries.getFirst();
        assertEquals("DCIT 204", first.getCourseCode());
        assertEquals(LocalDate.of(2026, 12, 12), first.getExamDate());
        assertEquals(LocalTime.of(9, 0), first.getStartTime());
        assertEquals(LocalTime.of(11, 0), first.getEndTime());
        assertEquals("JQB 12", first.getVenue());
    }

    @Test
    @DisplayName("course rows inherit the date and session heading above them")
    void parsesRowsGroupedUnderHeadings() {
        String text = """
                MONDAY, 14TH DECEMBER, 2026
                7:30AM - 9:30AM
                DCIT 201    Introduction to Computer Science    JQB 12
                UGRC 110    Academic Writing                    NNB 3
                11:30AM - 1:30PM
                DCIT 205    Programming Fundamentals            JQB 12
                """;

        List<ExamEntry> entries = parser.parseText(text).entries();

        assertEquals(3, entries.size());
        assertTrue(entries.stream().allMatch(e -> e.getExamDate().equals(LocalDate.of(2026, 12, 14))));
        assertEquals(LocalTime.of(7, 30), entries.get(0).getStartTime());
        assertEquals(LocalTime.of(9, 30), entries.get(1).getEndTime());
        assertEquals(LocalTime.of(11, 30), entries.get(2).getStartTime());
        assertEquals(LocalTime.of(13, 30), entries.get(2).getEndTime());
        assertEquals("Introduction to Computer Science", entries.get(0).getCourseName());
        assertEquals("JQB 12", entries.get(0).getVenue());
    }

    @Test
    @DisplayName("a new date clears the previous day's session time")
    void doesNotLeakSessionTimeAcrossDays() {
        String text = """
                12/12/2026
                9:00AM - 11:00AM
                DCIT 204    JQB 12
                13/12/2026
                MATH 122    NNB 3
                """;

        List<ExamEntry> entries = parser.parseText(text).entries();

        assertEquals(2, entries.size());
        assertEquals(LocalTime.of(9, 0), entries.get(0).getStartTime());
        assertNull(entries.get(1).getStartTime(), "second day had no session heading of its own");
    }

    @Test
    @DisplayName("several courses sharing one slot each become an entry")
    void expandsMultipleCodesOnOneLine() {
        String text = """
                12/12/2026   9:00AM-11:00AM   DCIT 204, DCIT 208 and MATH 122   Great Hall
                """;

        List<ExamEntry> entries = parser.parseText(text).entries();

        assertEquals(List.of("DCIT 204", "DCIT 208", "MATH 122"),
                entries.stream().map(ExamEntry::getCourseCode).toList());
        assertTrue(entries.stream().allMatch(e -> "Great Hall".equals(e.getVenue())));
    }

    @Test
    @DisplayName("afternoon times written without AM/PM are read as afternoon")
    void infersAfternoonWhenMeridiemMissing() {
        String text = "DCIT 204   12/12/2026   1:30 - 3:30   JQB 12\n";

        ExamEntry entry = parser.parseText(text).entries().getFirst();

        assertEquals(LocalTime.of(13, 30), entry.getStartTime());
        assertEquals(LocalTime.of(15, 30), entry.getEndTime());
    }

    @Test
    @DisplayName("a mode-of-writing column is read off the row")
    void parsesModeOfWriting() {
        String text = """
                MONDAY, 14TH DECEMBER, 2026
                7:30AM - 9:30AM
                DCIT 201    Introduction to Computer Science    JQB 12    Written
                UGRC 110    Academic Writing                   NNB 3     Online
                DCIT 205    Programming Fundamentals           JQB 12    Take Home
                """;

        List<ExamEntry> entries = parser.parseText(text).entries();

        assertEquals(List.of("Written", "Online", "Take Home"),
                entries.stream().map(ExamEntry::getMode).toList());
        // The mode must not be eaten out of the title or the room.
        assertEquals("Introduction to Computer Science", entries.get(0).getCourseName());
        assertEquals("NNB 3", entries.get(1).getVenue());
    }

    @Test
    @DisplayName("a mode trailing a run-together row is still found")
    void parsesModeFromAnInlineRow() {
        String text = "DCIT 204   12/12/2026   9:00AM-11:00AM   JQB 12   Online\n";

        ExamEntry entry = parser.parseText(text).entries().getFirst();

        assertEquals("Online", entry.getMode());
        assertEquals("JQB 12", entry.getVenue());
    }

    @Test
    @DisplayName("a title that merely contains a mode word is not a mode")
    void doesNotMistakeATitleForAMode() {
        String text = """
                MONDAY, 14TH DECEMBER, 2026
                7:30AM - 9:30AM
                CHEM 231    Practical Chemistry    JQB 12
                """;

        ExamEntry entry = parser.parseText(text).entries().getFirst();

        assertNull(entry.getMode());
        assertEquals("Practical Chemistry", entry.getCourseName());
    }

    @Test
    @DisplayName("a timetable with no mode column leaves the mode empty")
    void leavesModeEmptyWhenTheColumnIsAbsent() {
        String text = "DCIT 204    12/12/2026    9:00AM-11:00AM    JQB 12\n";

        assertNull(parser.parseText(text).entries().getFirst().getMode());
    }

    @Test
    @DisplayName("page furniture never becomes an exam entry")
    void ignoresHeadersAndFooters() {
        String text = """
                UNIVERSITY OF GHANA
                SECOND SEMESTER EXAMINATION TIMETABLE 2026/2027
                COURSE CODE    DATE    TIME    VENUE    MODE OF WRITING
                DCIT 204    12/12/2026    9:00AM-11:00AM    JQB 12
                Page 1 of 24
                """;

        ParseResult result = parser.parseText(text);

        assertEquals(1, result.entries().size());
        assertEquals("DCIT 204", result.entries().getFirst().getCourseCode());
    }

    @Test
    @DisplayName("identical repeated rows collapse to one entry")
    void dedupesRepeatedRows() {
        String text = """
                DCIT 204    12/12/2026    9:00AM-11:00AM    JQB 12
                DCIT 204    12/12/2026    9:00AM-11:00AM    JQB 12
                """;

        assertEquals(1, parser.parseText(text).entries().size());
    }

    @Test
    @DisplayName("lines the parser cannot place are reported, not silently dropped")
    void reportsUnplacedLines() {
        String text = """
                DCIT 204    12/12/2026    9:00AM-11:00AM    JQB 12
                some stray sentence that means nothing
                """;

        ParseResult result = parser.parseText(text);

        assertEquals(1, result.entries().size());
        assertEquals(List.of("some stray sentence that means nothing"), result.skippedLines());
    }
}
