package com.richmond.examscheduler.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import com.richmond.examscheduler.parser.TimetableTokens;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Objects;

/**
 * A single exam sitting parsed out of the master timetable.
 */
@Entity
@Table(name = "exam_entry")
public class ExamEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String courseCode;

    /** Optional -- only populated when the source PDF carries course titles. */
    private String courseName;

    @Column(nullable = false)
    private LocalDate examDate;

    private LocalTime startTime;

    private LocalTime endTime;

    private String venue;

    /** Optional -- how the paper is sat, when the timetable carries that column. */
    private String mode;

    /**
     * The course code stripped to letters and digits, e.g. {@code DCIT204}.
     * <p>
     * Timetables write the same code as {@code DCIT204}, {@code DCIT 204} or
     * {@code DCIT-204}. The display form is kept verbatim in {@link #courseCode};
     * this is what selections are matched on, so the spelling never matters.
     */
    @Column(nullable = false)
    private String codeKey;

    protected ExamEntry() {
        // for JPA
    }

    public ExamEntry(String courseCode, String courseName, LocalDate examDate,
                     LocalTime startTime, LocalTime endTime, String venue, String mode) {
        this.courseCode = courseCode;
        this.courseName = courseName;
        this.examDate = examDate;
        this.startTime = startTime;
        this.endTime = endTime;
        this.venue = venue;
        this.mode = mode;
        this.codeKey = TimetableTokens.codeKey(courseCode);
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
     * (two venues for one sitting), but the exact same row should not.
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
