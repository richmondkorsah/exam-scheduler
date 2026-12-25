package com.richmond.examscheduler.pdf;

import com.richmond.examscheduler.registration.Registration;
import jakarta.validation.constraints.Size;

/**
 * The institution and student lines printed above a personal schedule.
 *
 * <p>Separate from {@link Registration} so the PDF writer takes formatted text
 * and nothing else -- it should not be deciding how a school's name is spelled
 * or which college it belongs to.
 *
 * <p>Deliberately carries no name and no student number. The schedule is a
 * timetable, not an identity document: printing it and leaving it on a desk
 * should not disclose who it belongs to, and nothing downstream needs to know.
 *
 * @param college blank when the school is not one whose college we can vouch
 *                for; the line is then left out rather than guessed
 */
public record ScheduleHeader(@Size(max = MAX_LINE, message = LINE_TOO_LONG) String university,
                             @Size(max = MAX_LINE, message = LINE_TOO_LONG) String college,
                             @Size(max = MAX_LINE, message = LINE_TOO_LONG) String school,
                             @Size(max = MAX_LINE, message = LINE_TOO_LONG) String programme,
                             @Size(max = MAX_LINE, message = LINE_TOO_LONG) String period,
                             int level) {

    /** One line of the masthead; the longest real programme name is under 90. */
    static final int MAX_LINE = 160;
    static final String LINE_TOO_LONG = "That's too long to print at the top of the schedule";

    /**
     * Fills in the university and turns any absent line into an empty one.
     * <p>
     * A header can now arrive from the page carrying only a programme the
     * student typed, so the constant has to be applied here rather than assumed
     * to have come from a registration. Nulls are flattened for the same reason:
     * the renderer decides whether a line is worth printing by whether it is
     * blank, and should not also have to guard every field.
     */
    public ScheduleHeader {
        university = university == null || university.isBlank() ? Letterhead.UNIVERSITY : university;
        college = college == null ? "" : college;
        school = school == null ? "" : school;
        programme = programme == null ? "" : programme;
        period = period == null ? "" : period;
    }

    /** Builds the header from a Proof of Registration. */
    public static ScheduleHeader of(Registration registration) {
        return new ScheduleHeader(
                Letterhead.UNIVERSITY,
                Letterhead.college(registration.school()),
                Letterhead.school(registration.school()),
                Letterhead.programme(registration.qualification()),
                Letterhead.period(registration.semester(), registration.academicYear()),
                registration.level());
    }

    /** The programme and level as one line: {@code BSc Computer Science, Level 200}. */
    public String programmeAndLevel() {
        if (level <= 0) {
            return programme;
        }
        return programme.isBlank() ? "Level " + level : programme + ", Level " + level;
    }
}
