package com.richmond.examscheduler.registration;

import com.richmond.examscheduler.parser.PdfTextExtractor;
import com.richmond.examscheduler.parser.TimetableTokens;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads a Proof of Registration exported from UG's student portal.
 *
 * <p>The document is one page and the part that matters is a labelled list:
 *
 * <pre>
 *   Period of Study LEVEL 200
 *
 *   SUBJECT(S):
 *   DCIT204 DATA STRUCTURES &amp; ALGORITHM I
 *   STAT222 INTRODUCTION TO REGRESSION AND TIME SERIES AN
 * </pre>
 *
 * <p>Patterns live here rather than in a token class of their own, unlike the
 * timetable's. That is dozens of pages whose layout varies between departments
 * and between years, and separating its patterns is what makes them tunable.
 * This is one screen of output from one system, and a token file for five
 * expressions would be ceremony.
 *
 * <p>Three things about the format are worth knowing:
 *
 * <ul>
 * <li><b>Titles are truncated at the column width</b> -- {@code ... TIME SERIES
 *     AN}. They are captured for display beside the student's own document, but
 *     the timetable's titles are the ones to show.
 * <li><b>The header is browser furniture.</b> The export is a printed web page,
 *     so it opens with a URL and ends with "1 of 1" and a timestamp. Neither is
 *     part of the record.
 * <li><b>The list ends at the first line that is not a course</b>, because the
 *     document does not close the section.
 * </ul>
 */
@Component
public class RegistrationParser {

    /** Opens the list of registered courses. */
    private static final Pattern SUBJECTS_HEADING = Pattern.compile(
            "^SUBJECT\\(S\\)\\s*:?\\s*$", Pattern.CASE_INSENSITIVE);

    /** {@code DCIT204 DATA STRUCTURES & ALGORITHM I}; the title may be absent. */
    private static final Pattern COURSE = Pattern.compile(
            "^([A-Z]{3,5})\\s?(\\d{3}[A-Z]?)(?:\\s+(.*\\S))?\\s*$");

    private static final Pattern STUDENT_NUMBER = Pattern.compile(
            "^Student\\s+Number\\s*:\\s*(\\S+)", Pattern.CASE_INSENSITIVE);

    private static final Pattern STUDENT_NAME = Pattern.compile(
            "^Name\\s*:\\s*(\\S.*?)\\s*$", Pattern.CASE_INSENSITIVE);

    private static final Pattern LEVEL = Pattern.compile(
            "Period\\s+of\\s+Study\\s+LEVEL\\s*([1-4])00", Pattern.CASE_INSENSITIVE);

    /** {@code Year 2026 Block SECOND SEMESTER} -- both facts on one line. */
    private static final Pattern YEAR_AND_BLOCK = Pattern.compile(
            "^Year\\s+(\\d{4})\\s+Block\\s+(FIRST|SECOND)\\s+SEMESTER", Pattern.CASE_INSENSITIVE);

    /** {@code Faculty  SCH. OF PHYSICAL & MATH. SC.} -- the school, despite the label. */
    private static final Pattern FACULTY = Pattern.compile(
            "^Faculty\\s+(\\S.*?)\\s*$", Pattern.CASE_INSENSITIVE);

    /** {@code Qualification  BACHELOR OF SCIENCE (MATHEMATICAL SCI} -- often cut short. */
    private static final Pattern QUALIFICATION = Pattern.compile(
            "^Qualification\\s+(\\S.*?)\\s*$", Pattern.CASE_INSENSITIVE);

    /** The printed-page footer, e.g. {@code 1 of 1}. */
    private static final Pattern PAGE_FOOTER = Pattern.compile("^\\d+\\s+of\\s+\\d+\\b");

    /**
     * A Proof of Registration is one page, two for a long course list. Reading
     * stops after this many, so a 500-page PDF uploaded by mistake (or on
     * purpose) is refused as quickly as a short one.
     */
    static final int MAX_PAGES = 5;

    public Registration parse(byte[] pdf) throws IOException {
        return parseText(PdfTextExtractor.extract(pdf, MAX_PAGES));
    }

    /** Parses already-extracted text, so the format can be tested without a PDF. */
    public Registration parseText(String text) {
        String studentNumber = "";
        String studentName = "";
        String school = "";
        String qualification = "";
        int level = 0;
        int semester = 0;
        int year = 0;
        List<Registration.RegisteredCourse> courses = new ArrayList<>();
        boolean inSubjects = false;

        for (String raw : text.split("\\R")) {
            String line = TimetableTokens.normalise(raw);
            if (line.isBlank()) {
                continue;
            }
            if (SUBJECTS_HEADING.matcher(line).matches()) {
                inSubjects = true;
                continue;
            }
            if (inSubjects) {
                Matcher course = COURSE.matcher(line);
                if (course.matches()) {
                    courses.add(new Registration.RegisteredCourse(
                            course.group(1) + course.group(2),
                            course.group(3) == null ? "" : course.group(3)));
                    continue;
                }
                // The section is not closed by the document; the first line that
                // is not a course closes it. A page footer is not the end of the
                // record -- a long registration runs on -- so it is skipped
                // rather than treated as the boundary.
                if (!PAGE_FOOTER.matcher(line).find()) {
                    inSubjects = false;
                }
                continue;
            }
            studentNumber = firstGroup(STUDENT_NUMBER, line, studentNumber);
            studentName = firstGroup(STUDENT_NAME, line, studentName);
            school = firstGroup(FACULTY, line, school);
            qualification = firstGroup(QUALIFICATION, line, qualification);

            Matcher levelMatch = LEVEL.matcher(line);
            if (levelMatch.find()) {
                level = Integer.parseInt(levelMatch.group(1)) * 100;
            }
            Matcher yearBlock = YEAR_AND_BLOCK.matcher(line);
            if (yearBlock.find()) {
                year = Integer.parseInt(yearBlock.group(1));
                semester = yearBlock.group(2).equalsIgnoreCase("FIRST") ? 1 : 2;
            }
        }
        return new Registration(studentNumber, studentName, school, qualification,
                level, semester, year, List.copyOf(courses));
    }

    private static String firstGroup(Pattern pattern, String line, String current) {
        if (!current.isEmpty()) {
            return current;
        }
        Matcher matcher = pattern.matcher(line);
        return matcher.find() ? matcher.group(1) : current;
    }
}
