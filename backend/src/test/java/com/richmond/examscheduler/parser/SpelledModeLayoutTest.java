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
 * The 2026/27 first semester edition of the UG timetable: modes spelled out,
 * cells on the bottom of their row. Every sample is the text the extractor gives
 * for the real document, whitespace and misspellings included.
 */
class SpelledModeLayoutTest {

    private final PdfTimetableParser parser = new PdfTimetableParser();

    private static final String PAGE_HEADER = """
            PROVISIONAL EXAMINATIONS TIMETABLE, FIRST SEMESTER, 2026/2027
            (LEVELS 100, 200, 300 AND 400)
            MAIN/\s
            """;

    private static final String PAGE_FOOTER =
            "FY FINAL EXAMS TIMETABLE, 1ST SEM, 2026/2027 - LVL. 100-400 Page 1 of 37\n";

    @Test
    @DisplayName("the first day's three sittings share one heading, and each time is centred on its own")
    void splitsSittingsThatShareAHeading() {
        String text = PAGE_HEADER + """
                SATURDAY, JANUARY 23, 2027 CHS ACC MODE OF EXAMS
                UGRC150 CRITICAL THINKING AND PRCTICAL REASONING 4492 808 Onsite/Online using Sakai
                7:30 AM
                UGRC210 ACADEMIC WRITING II - BATCH 1  O n s i t e / P h y s i c a l  w i t h  A n s w e r  B o o k l e t \s
                UGRC150 CRITICAL THINKING AND PRCTICAL REASONING Onsite/Online using Sakai
                11:30 AM
                UGRC210 ACADEMIC WRITING II - BATCH 2  O n s i t e / P h y s i c a l  w i t h  A n s w e r  B o o k l e t \s
                UGRC150 CRITICAL THINKING AND PRCTICAL REASONING Onsite/Online using Sakai
                3:30 PM
                UGRC210 ACADEMIC WRITING II  - BATCH 3  O n s i t e / P h y s i c a l  w i t h  A n s w e r  B o o k l e t \s
                """ + PAGE_FOOTER;

        ParseResult result = parser.parseText(text);

        assertEquals(List.of(), result.skippedLines());
        List<String> read = result.entries().stream()
                .map(e -> e.getCourseCode() + " " + e.getStartTime() + " " + e.getCourseName())
                .toList();
        assertEquals(List.of(
                "UGRC150 07:30 CRITICAL THINKING AND PRCTICAL REASONING",
                "UGRC210 07:30 ACADEMIC WRITING II - BATCH 1",
                "UGRC150 11:30 CRITICAL THINKING AND PRCTICAL REASONING",
                "UGRC210 11:30 ACADEMIC WRITING II - BATCH 2",
                "UGRC150 15:30 CRITICAL THINKING AND PRCTICAL REASONING",
                "UGRC210 15:30 ACADEMIC WRITING II - BATCH 3"), read);
        // The pair of enrolment figures is not title, and letter-spacing is not
        // a different mode.
        assertEquals("Onsite/Online using Sakai", result.entries().get(0).getMode());
        assertEquals("Onsite/Physical with Answer Booklet", result.entries().get(1).getMode());
    }

    @Test
    @DisplayName("a heading typed with last year is read in the year its weekday belongs to")
    void correctsAYearTheWeekdayContradicts() {
        String text = PAGE_HEADER + """
                SUNDAY, JANUARY 24, 2026 CHS ACC MODE OF EXAMS
                CBAS210 ACADEMIC WRITING II Onsite/Online using Sakai
                3:30 PM
                """;

        ParseResult result = parser.parseText(text);

        assertEquals(LocalDate.of(2027, 1, 24), result.entries().getFirst().getExamDate());
        assertEquals(1, result.corrections().size());
        assertTrue(result.corrections().getFirst().startsWith("2026-01-24 read as 2027-01-24"),
                result.corrections().getFirst());
    }

    @Test
    @DisplayName("a sitting printed at 11:30 PM is read as 11:30 AM, and says so")
    void readsANightTimeAsTheMorning() {
        String text = """
                MONDAY, JANUARY 25, 2027
                ABCS201 GENERAL ECOLOGY Onsite/Physical with Answer Booklet
                11:30 PM
                ABCS203 PLANT FORM AND FUNCTION Onsite/Physical with Answer Booklet
                """;

        ParseResult result = parser.parseText(text);

        assertTrue(result.entries().stream()
                .allMatch(e -> LocalTime.of(11, 30).equals(e.getStartTime())));
        assertEquals(List.of("2027-01-25 at 23:30 read as 11:30: no paper starts at night"),
                result.corrections());
    }

    @Test
    @DisplayName("a wrapped title belongs to the row below it, because the cells sit on the bottom")
    void foldsAWrappedTitleIntoTheRowBelow() {
        String text = PAGE_HEADER + """
                MONDAY, JANUARY 25, 2026 CHS ACC MODE OF EXAMS
                CHIN101 INTRODUCTION TO CHINESE STUDIES CONTACT DEPARTMENT
                NURS111 TRAUMA AND EMERGENCY NURSING Onsite/physical with answer booklets\s
                TECHNOLOGY FOR DEVT IN AFRICA - MAIN CAMPUS\s
                UGRC220 ONLY Onsite/Physical with Answer Booklet
                INTRO. TO AFRICAN STUDIES - APPROPRIATE\s
                7:30 AM
                UGRC220 TECHNOLOGY FOR DEVT IN AFRICA - CITY CAMPUS ONLY Onsite/Online using Sakai
                INTRO. TO AFRICAN STUDIES - AFRICAN ART, ITS\s
                UGRC221 PHILOSOPHY AND CRITICISM Onsite/Online using Sakai
                """;

        ParseResult result = parser.parseText(text);

        assertEquals(List.of(), result.skippedLines());
        List<String> read = result.entries().stream()
                .map(e -> e.getCourseCode() + " | " + e.getCourseName() + " | " + e.getMode())
                .toList();
        assertEquals(List.of(
                "CHIN101 | INTRODUCTION TO CHINESE STUDIES | Contact department",
                "NURS111 | TRAUMA AND EMERGENCY NURSING | Onsite/Physical with Answer Booklet",
                "UGRC220 | TECHNOLOGY FOR DEVT IN AFRICA - MAIN CAMPUS ONLY | Onsite/Physical with Answer Booklet",
                "UGRC220 | INTRO. TO AFRICAN STUDIES - APPROPRIATE TECHNOLOGY FOR DEVT IN AFRICA - CITY CAMPUS ONLY"
                        + " | Onsite/Online using Sakai",
                "UGRC221 | INTRO. TO AFRICAN STUDIES - AFRICAN ART, ITS PHILOSOPHY AND CRITICISM"
                        + " | Onsite/Online using Sakai"), read);
    }

    @Test
    @DisplayName("a mode that wrapped is read off its last word, and its first half is not title")
    void readsAWrappedMode() {
        String text = """
                SUNDAY, JANUARY 31, 2027
                PHIL307 RATIONALISM Onsite/Physical with Answer Booklet
                3:30 PM FCOS311 PARENTING Onsite/Online using Sakai
                Onsite/Physical using Answer\s
                ENGL313 PRACTICE IN CRITICISM Booklet
                Onsite/Physical using Answer\s
                ARCH321 ARCHAEOLOGY AND THE NATURAL ENVIRONMENT Booklet
                """;

        ParseResult result = parser.parseText(text);

        assertEquals(List.of(), result.skippedLines());
        ExamEntry engl = entry(result, "ENGL313");
        assertEquals("PRACTICE IN CRITICISM", engl.getCourseName());
        assertEquals("Onsite/Physical with Answer Booklet", engl.getMode());
        assertEquals("ARCHAEOLOGY AND THE NATURAL ENVIRONMENT", entry(result, "ARCH321").getCourseName());
        assertEquals("PARENTING", entry(result, "FCOS311").getCourseName());
        assertTrue(result.entries().stream().allMatch(e -> LocalTime.of(15, 30).equals(e.getStartTime())));
    }

    @Test
    @DisplayName("a code cell can leave out repeated letters, and a code in brackets points elsewhere")
    void readsCombinedCodeCells() {
        String text = """
                MONDAY, FEBRUARY 8, 2027 CHS ACC MODE OF EXAMS
                HIST435/417 ASPECTS OF WORLD HISTORY:1914-1945 Onsite/Physical with Anwer Booklet
                ACTU203/303\s
                (STAT455) INTRODUCTION TO FINANCIAL MATHEMATICS I Onsite/Physical with Answer Booklet
                7:30 AM
                STAT455 ACTUARIAL STATISTICS I Onsite/Physical with Answer Booklet
                PHCL101/ CLAS101/111CIVILISATIONS OF THE ANCIENT WORLD Onsite/Physical with Answer Booklet
                """;

        ParseResult result = parser.parseText(text);

        List<String> read = result.entries().stream()
                .map(e -> e.getCourseCode() + " " + e.getCourseName())
                .toList();
        assertEquals(List.of(
                "HIST435 ASPECTS OF WORLD HISTORY:1914-1945",
                "HIST417 ASPECTS OF WORLD HISTORY:1914-1945",
                "ACTU203 INTRODUCTION TO FINANCIAL MATHEMATICS I",
                "ACTU303 INTRODUCTION TO FINANCIAL MATHEMATICS I",
                "STAT455 ACTUARIAL STATISTICS I",
                "PHCL101 CIVILISATIONS OF THE ANCIENT WORLD",
                "CLAS101 CIVILISATIONS OF THE ANCIENT WORLD",
                "CLAS111 CIVILISATIONS OF THE ANCIENT WORLD"), read);
    }

    @Test
    @DisplayName("a number ending a title stays in it; only a pair of numbers is enrolment figures")
    void keepsANumberThatEndsATitle() {
        String text = """
                THURSDAY, JANUARY 28, 2027
                7:30 AM
                TEFR105 BASIC PHONETICS AND PRONOUCIATION IN FRENCH 1 Onsite/Physical with Answer Booklet
                HIST313 HISTORY OF AFRICA UP TO 1500 Onsite/Phyiscal with Answer Booklet
                """;

        ParseResult result = parser.parseText(text);

        assertEquals("BASIC PHONETICS AND PRONOUCIATION IN FRENCH 1", entry(result, "TEFR105").getCourseName());
        assertEquals("HISTORY OF AFRICA UP TO 1500", entry(result, "HIST313").getCourseName());
    }

    @Test
    @DisplayName("an empty title cell keeps the row, and an offsite paper keeps its own mode")
    void keepsWhatTheRowSays() {
        String text = """
                MONDAY, FEBRUARY 1, 2026 CHS ACC MODE OF EXAMS
                EDSS101 Onsite/Online using Sakai
                FREN325 NON-SPECIALISED TRANSLATION Offsite/Online using Sakai
                3:30 PM
                """;

        ParseResult result = parser.parseText(text);

        assertEquals(List.of(), result.skippedLines());
        assertNull(entry(result, "EDSS101").getCourseName());
        assertEquals("NON-SPECIALISED TRANSLATION", entry(result, "FREN325").getCourseName());
        assertEquals("Offsite/Online using Sakai", entry(result, "FREN325").getMode());
    }

    @Test
    @DisplayName("each edition claims only its own rows")
    void tellsTheEditionsApart() {
        String spelled = """
                MONDAY, JANUARY 25, 2027 CHS ACC MODE OF EXAMS
                LANG003 READING AND COMPREHENSION I Onsite/Physical with Answer Booklet
                """;
        String figures = """
                SATURDAY, AUGUST 29, 2026
                DCIT204 DATA STRUCTURES & ALGORITHM I 0 0 251 0 ONLINE/ONSITE USING SAKAI
                """;

        assertEquals("UG session blocks, spelled-out modes", parser.describeLayout(spelled));
        assertEquals("UG session blocks, four campus figures", parser.describeLayout(figures));
        // Four figures before the mode is not "a title, then a pair of figures".
        assertEquals("DATA STRUCTURES & ALGORITHM I", parser.parseText(figures).entries().getFirst().getCourseName());
    }

    private static ExamEntry entry(ParseResult result, String code) {
        return result.entries().stream()
                .filter(e -> e.getCourseCode().equals(code))
                .findFirst()
                .orElseThrow(() -> new AssertionError(code + " not read: " + result.skippedLines()));
    }
}
