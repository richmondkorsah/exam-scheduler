package com.richmond.examscheduler.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;
import java.time.LocalTime;

/**
 * A student's own correction to when they sit a paper.
 *
 * <p>Departments move papers, and the move reaches a noticeboard or a WhatsApp
 * group long before it reaches a reissued timetable PDF. Rather than leave a
 * student with a schedule they know to be wrong, they can say what they were
 * told -- and the row is marked as theirs, on the page and in the PDF, so an
 * edited date is never mistaken for the published one.
 *
 * <p>A null field leaves that part of the sitting as published: changing the
 * date does not silently clear the time.
 *
 * @param sittingId which sitting this corrects, by {@code ScheduledExam.id}
 */
public record SittingOverride(
        @NotNull(message = "An adjustment has to say which sitting it changes")
        Long sittingId,
        @JsonFormat(pattern = "yyyy-MM-dd") LocalDate examDate,
        @JsonFormat(pattern = "HH:mm[:ss]") LocalTime startTime,
        @JsonFormat(pattern = "HH:mm[:ss]") LocalTime endTime) {

    /** Whether this actually changes anything. */
    public boolean isEmpty() {
        return examDate == null && startTime == null && endTime == null;
    }
}
