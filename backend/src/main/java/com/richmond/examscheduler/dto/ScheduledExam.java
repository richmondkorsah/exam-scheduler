package com.richmond.examscheduler.dto;

import com.richmond.examscheduler.domain.ExamEntry;

import java.time.LocalDate;
import java.time.LocalTime;

/**
 * One sitting on a student's own schedule, as the preview shows it.
 *
 * <p>The same rows the PDF is built from, so what the page shows and what the
 * download contains cannot drift apart.
 *
 * @param id         identifies this sitting, so a student sitting one of two can
 *                   say which
 * @param courseCode e.g. {@code DCIT 204}
 * @param courseName title, when the source PDF carried one
 * @param examDate   the day of the sitting
 * @param startTime  null when the timetable gave no time
 * @param endTime    null when the timetable gave no time
 * @param session    MORNING or AFTERNOON, derived from the start time
 * @param mode       how the paper is sat, when the source PDF carried that column
 * @param adjusted   true when the student moved this sitting themselves, so the
 *                   page and the PDF can both say the date is not the published one
 */
public record ScheduledExam(
        Long id,
        String courseCode,
        String courseName,
        LocalDate examDate,
        LocalTime startTime,
        LocalTime endTime,
        String session,
        String mode,
        boolean adjusted) {

    /**
     * The same sitting moved to when the student says they sit it. A null field
     * in the override leaves that part as published.
     */
    public ScheduledExam movedBy(SittingOverride override) {
        if (override == null || override.isEmpty()) {
            return this;
        }
        LocalDate date = override.examDate() == null ? examDate : override.examDate();
        LocalTime start = override.startTime() == null ? startTime : override.startTime();
        LocalTime end = override.endTime() == null ? endTime : override.endTime();
        return new ScheduledExam(id, courseCode, courseName, date, start, end,
                sessionOf(start), mode, true);
    }

    /** Which half of the day a time falls in, the way UG's own export labels it. */
    private static String sessionOf(LocalTime start) {
        return start == null ? null : start.getHour() < 12 ? "MORNING" : "AFTERNOON";
    }

    public static ScheduledExam of(ExamEntry entry) {
        return new ScheduledExam(
                entry.getId(),
                entry.getCourseCode(),
                entry.getCourseName(),
                entry.getExamDate(),
                entry.getStartTime(),
                entry.getEndTime(),
                entry.getSession(),
                entry.getMode(),
                false);
    }
}
