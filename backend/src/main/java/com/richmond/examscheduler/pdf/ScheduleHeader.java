package com.richmond.examscheduler.pdf;

import com.richmond.examscheduler.registration.Registration;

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
public record ScheduleHeader(String university, String college, String school,
                             String programme, String period, int level) {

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

    /** The programme and level as one line: {@code BSc … · Level 200}. */
    public String programmeAndLevel() {
        if (level <= 0) {
            return programme;
        }
        return programme.isBlank() ? "Level " + level : programme + "  ·  Level " + level;
    }
}
