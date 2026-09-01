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

/**
 * The University of Ghana layout, exercised on the shapes that actually occur in
 * its final examinations timetable. Every sample here is copied from the real
 * document, whitespace and all.
 */
class SessionBlockLayoutTest {

    private final PdfTimetableParser parser = new PdfTimetableParser();

    /** The five-line page header that repeats on every page. */
    private static final String HEADER = """
            UNIVERSITY OF GHANA
            COLL OF
            ACCRA CITY MAIN CAMPUS:
            TIME COURSE CODE COURSE TITLE HEALTH MANUAL MODE OF EXAMS
            CAMPUS FULL-TIME
            SCIENCES
            """;

    @Test
    @DisplayName("a row is read off the enrolment figures, and there is no venue")
    void readsARowByItsEnrolmentFigures() {
        String text = HEADER + """
                SATURDAY, AUGUST 29, 2026
                7:30AM
                DCIT204 DATA STRUCTURES & ALGORITHM I 0 0 251 0 ONLINE/ONSITE USING SAKAI
                """;

        ExamEntry entry = parser.parseText(text).entries().getFirst();

        assertEquals("DCIT204", entry.getCourseCode());
        assertEquals("DATA STRUCTURES & ALGORITHM I", entry.getCourseName());
        assertEquals(LocalDate.of(2026, 8, 29), entry.getExamDate());
        assertEquals(LocalTime.of(7, 30), entry.getStartTime());
        assertEquals("ONLINE/ONSITE USING SAKAI", entry.getMode());
        // The four numeric columns are enrolment counts per campus, not rooms.
        assertNull(entry.getVenue(), "the timetable has no venue column");
    }

    @Test
    @DisplayName("the session time is a merged cell, so it can land on any row of the block")
    void findsTheTimeWhereverItLanded() {
        String text = HEADER + """
                SATURDAY, AUGUST 29, 2026
                ABCS314 PRINCIPLES OF CONSERVATION SCIENCE 0 0 245 0 ONSITE/PHYSICAL WITH ANSWER BOOKLET
                7:30AM MNUR402 FORENSIC MENTAL HEALTH NURSING 0 13 0 0 ONSITE/PHYSICAL WITH ANSWER BOOKLET
                MUSC262 THE ART OF MUSIC NOTATION 0 0 8 0 ONSITE/PHYSICAL WITH ANSWER BOOKLET
                """;

        List<ExamEntry> entries = parser.parseText(text).entries();

        assertEquals(3, entries.size());
        assertTrue(entries.stream().allMatch(e -> LocalTime.of(7, 30).equals(e.getStartTime())),
                "every row in the block sits at the block's one time");
        // The time must not be left glued to the course it happened to align with.
        assertEquals("FORENSIC MENTAL HEALTH NURSING", entries.get(1).getCourseName());
    }

    @Test
    @DisplayName("the same date repeating starts a new session, and clears the previous time")
    void treatsARepeatedDateAsANewSession() {
        String text = HEADER + """
                SATURDAY, AUGUST 29, 2026
                7:30AM
                ABCS314 PRINCIPLES OF CONSERVATION SCIENCE 0 0 245 0 ONSITE/PHYSICAL WITH ANSWER BOOKLET
                SATURDAY, AUGUST 29, 2026
                11:30AM
                OMIS306 DATABASE MGT SYSTEMS AND APPLICATIONS 35 0 28 0 ONLINE/ONSITE USING SAKAI
                SATURDAY, AUGUST 29, 2026
                3:30PM
                THEA354 RESEARCH METHODS 0 0 42 0 ONSITE/PHYSICAL WITH ANSWER BOOKLET
                """;

        List<ExamEntry> entries = parser.parseText(text).entries();

        assertEquals(List.of(LocalTime.of(7, 30), LocalTime.of(11, 30), LocalTime.of(15, 30)),
                entries.stream().map(ExamEntry::getStartTime).toList());
        assertTrue(entries.stream().allMatch(e -> e.getExamDate().equals(LocalDate.of(2026, 8, 29))));
    }

    @Test
    @DisplayName("a combined paper wrapping over five lines becomes one row per code")
    void foldsAWrappedCombinedPaperBackTogether() {
        String text = HEADER + """
                SATURDAY, AUGUST 29, 2026
                7:30AM
                EASC218 INTRODUCTION TO PALEONTOLOGY 0 0 146 0 ONSITE/PHYSICAL WITH ANSWER BOOKLET
                CURRICULUM STUDIES IN CONSUMER SCIENCE/CURRICULUM STUDIES IN
                EDCO204/TECS204/
                COMPUTER SCIENCE/CURRICULUM STUD. IN INFORM. & COMM. TECH.- 0 0 156 0 ONLINE/ONSITE USING SAKAI
                TEIT204/EDSC204
                ICT/CURRICULUM STUDIES IN SCIENCE
                ENGL222 INTRODUCTORY SURVEY OF THE ENGLISH LANGUAGE 2 45 0 178 0 ONLINE/ONSITE USING SAKAI
                """;

        ParseResult result = parser.parseText(text);
        List<ExamEntry> entries = result.entries();

        assertEquals(List.of("EASC218", "EDCO204", "TECS204", "TEIT204", "EDSC204", "ENGL222"),
                entries.stream().map(ExamEntry::getCourseCode).toList());
        assertEquals(0, result.skippedLines().size());

        String combined = entries.get(1).getCourseName();
        assertTrue(combined.startsWith("CURRICULUM STUDIES IN CONSUMER SCIENCE"), combined);
        // The source broke the line on a hyphen, so it rejoins without a space.
        assertTrue(combined.contains("COMM. TECH.-ICT/CURRICULUM STUDIES IN SCIENCE"), combined);

        // The neighbours must not have been robbed of, or given, any fragment.
        assertEquals("INTRODUCTION TO PALEONTOLOGY", entries.getFirst().getCourseName());
        assertEquals("INTRODUCTORY SURVEY OF THE ENGLISH LANGUAGE 2", entries.getLast().getCourseName());
    }

    @Test
    @DisplayName("a row whose figures sit alone on their line still finds its codes and title")
    void readsARowWhoseAnchorLineIsOnlyFigures() {
        String text = HEADER + """
                MONDAY, SEPTEMBER 14, 2026
                7:30AM
                STAT226 OFFICIAL STATISTICS 0 0 265 0 ONSITE/PHYSICAL WITH ANSWER BOOKLET
                TEEG102/TEUP102/ PSYCHOLOGICAL BASIS OFLEARNING/SOCIAL, CULTURL & PSYCHO. BASIS OF
                0 0 88 0 ONLINE/ONSITE USING SAKAI
                TEJS102 LEARNING/SOCIAL, CULTURAL & PSYCH. BASIS OF LEARNING
                THEA212 PLAY ANALYSIS AND INTERPRETATION I 3 0 309 0 ONSITE/PHYSICAL WITH ANSWER BOOKLET
                """;

        List<ExamEntry> entries = parser.parseText(text).entries();

        // STAT226 is complete on its own line and must keep its own short title.
        assertEquals("OFFICIAL STATISTICS", entries.getFirst().getCourseName());
        assertEquals(List.of("STAT226", "TEEG102", "TEUP102", "TEJS102", "THEA212"),
                entries.stream().map(ExamEntry::getCourseCode).toList());
        assertEquals("ONLINE/ONSITE USING SAKAI", entries.get(1).getMode());
    }

    @Test
    @DisplayName("a title ending in a number keeps it")
    void doesNotSwallowATrailingNumberIntoTheFigures() {
        String text = HEADER + """
                SATURDAY, AUGUST 29, 2026
                7:30AM
                OMIS304 MACHINE LEARNING 1 35 0 28 0 ONLINE/ONSITE USING SAKAI
                """;

        assertEquals("MACHINE LEARNING 1", parser.parseText(text).entries().getFirst().getCourseName());
    }

    @Test
    @DisplayName("the session is named the way UG's own student export names it")
    void labelsTheSession() {
        String text = HEADER + """
                SATURDAY, AUGUST 29, 2026
                7:30AM
                ABCS314 PRINCIPLES OF CONSERVATION SCIENCE 0 0 245 0 ONSITE/PHYSICAL WITH ANSWER BOOKLET
                SATURDAY, AUGUST 29, 2026
                3:30PM
                THEA354 RESEARCH METHODS 0 0 42 0 ONSITE/PHYSICAL WITH ANSWER BOOKLET
                """;

        List<ExamEntry> entries = parser.parseText(text).entries();

        assertEquals("MORNING", entries.get(0).getSession());
        assertEquals("AFTERNOON", entries.get(1).getSession());
    }

    @Test
    @DisplayName("page furniture never becomes an exam, on any of the nineteen pages")
    void ignoresTheRepeatedPageHeader() {
        String text = HEADER + """
                SATURDAY, AUGUST 29, 2026
                7:30AM
                ABCS314 PRINCIPLES OF CONSERVATION SCIENCE 0 0 245 0 ONSITE/PHYSICAL WITH ANSWER BOOKLET
                """ + HEADER + """
                SUNDAY, AUGUST 30, 2026
                7:30AM
                CLAS312 REPUBLICAN ROME 12 0 19 0 ONSITE/PHYSICAL WITH ANSWER BOOKLET
                """;

        ParseResult result = parser.parseText(text);

        assertEquals(2, result.entries().size());
        assertEquals(List.of(), result.skippedLines());
    }

    @Test
    @DisplayName("a code written with a space still matches one written without")
    void matchesLooselyTypedCodes() {
        assertEquals("DCIT204", TimetableTokens.codeKey("dcit 204"));
        assertEquals("DCIT204", TimetableTokens.codeKey("DCIT-204"));
        assertEquals("DCIT204", TimetableTokens.codeKey("DCIT204"));
    }
}
