package com.richmond.examscheduler.registration;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The Proof of Registration format, on the shape UG's portal actually exports.
 */
class RegistrationParserTest {

    private final RegistrationParser parser = new RegistrationParser();

    /** A real export, with the student's identity replaced. */
    private static final String EXPORT = """
            Firefox                    https://ienabler.ug.edu.gh/pls/prodi41/w0004lll.w0004por?p...

                                       UNIVERSITY OF GHANA
                                                                          31 August 2026 18:17:57

            Student Number :20000000
            Name :MS A. EXAMPLE

            Proof Of Registration:

            PLEASE CHECK THE INFORMATION FOR CORRECTNESS

            Year            2026   Block   SECOND SEMESTER
            Faculty         SCH. OF PHYSICAL & MATH. SC.
            Qualification   BACHELOR OF SCIENCE (MATHEMATICAL SCI
            Offering Type   MAIN CAMPUS: FULL-TIME
            Period of Study LEVEL 200

            SUBJECT(S):
            DCIT204 DATA STRUCTURES & ALGORITHM I
            DCIT208 SOFTWARE ENGINEERING
            STAT222 INTRODUCTION TO REGRESSION AND TIME SERIES AN
            UGRC229 INTRO. TO AFRICAN STUD: CULTURE & DEVELOPMENT

            1 of 1                                                       8/31/26, 6:18 PM
            """;

    @Test
    @DisplayName("reads the registered courses and the student's standing")
    void readsARegistration() {
        Registration registration = parser.parseText(EXPORT);

        assertEquals("20000000", registration.studentNumber());
        assertEquals("MS A. EXAMPLE", registration.studentName());
        assertEquals(200, registration.level());
        assertEquals(2, registration.semester());
        assertEquals(2026, registration.academicYear());
        assertEquals(List.of("DCIT204", "DCIT208", "STAT222", "UGRC229"), registration.courseCodes());
    }

    @Test
    @DisplayName("the browser furniture around the export is not part of the record")
    void ignoresThePrintedPageChrome() {
        Registration registration = parser.parseText(EXPORT);

        assertTrue(registration.courses().stream()
                        .noneMatch(course -> course.title().contains("Firefox")),
                "the URL header is not a course");
        assertEquals(4, registration.courses().size(), "'1 of 1' is not a course either");
    }

    @Test
    @DisplayName("a truncated title is kept as printed -- the timetable supplies the real one")
    void keepsTruncatedTitlesAsPrinted() {
        Registration registration = parser.parseText(EXPORT);

        assertEquals("INTRODUCTION TO REGRESSION AND TIME SERIES AN",
                registration.courses().get(2).title());
    }

    @Test
    @DisplayName("the course list ends at the first line that is not a course")
    void stopsAtTheEndOfTheList() {
        Registration registration = parser.parseText("""
                SUBJECT(S):
                DCIT204 DATA STRUCTURES & ALGORITHM I
                Total credits registered: 18
                DCIT999 SHOULD NOT BE READ
                """);

        assertEquals(List.of("DCIT204"), registration.courseCodes());
    }
}
