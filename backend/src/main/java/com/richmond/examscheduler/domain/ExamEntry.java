package com.richmond.examscheduler.domain;

import com.richmond.examscheduler.parser.TimetableTokens;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Objects;

/**
 * A single exam sitting parsed out of the master timetable.
 *
 * <p>Immutable. A parser makes these without an id; {@link Timetable} gives each
 * one its id when the semester's timetable is assembled, because only then is
 * it known which other sittings it has to be told apart from.
 */
public final class ExamEntry {

    /** Null until the entry is part of a {@link Timetable}. */
    private final Long id;

    private final String courseCode;

    /** Optional -- only populated when the source PDF carries course titles. */
    private final String courseName;

    private final LocalDate examDate;

    private final LocalTime startTime;

    private final LocalTime endTime;

    private final String venue;

    /** Optional -- how the paper is sat, when the timetable carries that column. */
    private final String mode;

    /**
     * The course code stripped to letters and digits, e.g. {@code DCIT204}.
     * <p>
     * Timetables write the same code as {@code DCIT204}, {@code DCIT 204} or
     * {@code DCIT-204}. The display form is kept verbatim in {@link #courseCode};
     * this is what selections are matched on, so the spelling never matters.
     */
    private final String codeKey;

    public ExamEntry(String courseCode, String courseName, LocalDate examDate,
                     LocalTime startTime, LocalTime endTime, String venue, String mode) {
        this(null, courseCode, courseName, examDate, startTime, endTime, venue, mode);
    }

    private ExamEntry(Long id, String courseCode, String courseName, LocalDate examDate,
                      LocalTime startTime, LocalTime endTime, String venue, String mode) {
        this.id = id;
        this.courseCode = Objects.requireNonNull(courseCode, "courseCode");
        this.courseName = courseName;
        this.examDate = Objects.requireNonNull(examDate, "examDate");
        this.startTime = startTime;
        this.endTime = endTime;
        this.venue = venue;
        this.mode = mode;
        this.codeKey = TimetableTokens.codeKey(courseCode);
    }

    /** The same sitting, carrying the id its timetable gave it. */
    ExamEntry withId(long id) {
        return new ExamEntry(id, courseCode, courseName, examDate, startTime, endTime, venue, mode);
    }

    public Long getId() {
        return id;
    }

    public String getCourseCode() {
        return courseCode;
    }

    public String getCourseName() {
        return courseName;
    }

    public LocalDate getExamDate() {
        return examDate;
    }

    public LocalTime getStartTime() {
        return startTime;
    }

    public LocalTime getEndTime() {
        return endTime;
    }

    public String getVenue() {
        return venue;
    }

    public String getMode() {
        return mode;
    }

    public String getCodeKey() {
        return codeKey;
    }

    /**
     * Which half of the day the exam sits in, the way UG's own student export
     * labels it. Noon is the divide; a null time has no session.
     */
    public String getSession() {
        if (startTime == null) {
            return null;
        }
        return startTime.getHour() < 12 ? "MORNING" : "AFTERNOON";
    }

    /**
     * Identity for de-duplication: the same course can legitimately appear twice
     * (two venues for one sitting), but the exact same row should not. The id is
     * left out, so a row and its id-carrying copy are the same sitting.
     */
    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof ExamEntry other)) {
            return false;
        }
        return Objects.equals(courseCode, other.courseCode)
                && Objects.equals(examDate, other.examDate)
                && Objects.equals(startTime, other.startTime)
                && Objects.equals(endTime, other.endTime)
                && Objects.equals(venue, other.venue)
                && Objects.equals(mode, other.mode);
    }

    @Override
    public int hashCode() {
        return Objects.hash(courseCode, examDate, startTime, endTime, venue, mode);
    }

    @Override
    public String toString() {
        return "%s | %s | %s-%s | %s | %s".formatted(
                courseCode, examDate, startTime, endTime, venue, mode);
    }
}
