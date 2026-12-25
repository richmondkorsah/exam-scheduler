package com.richmond.examscheduler.dto;

import com.richmond.examscheduler.pdf.ScheduleHeader;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * A selection of courses, and -- where the timetable offers a course more than
 * once -- which of its sittings the student is down for.
 *
 * @param courseCodes the courses, however the student spelled them
 * @param sittingIds  chosen sittings, by {@code ScheduledExam.id}. A course with
 *                    none of its sittings named here keeps all of them, which is
 *                    what makes the choice visible rather than guessed at
 * @param overrides   the student's own corrections to when a paper is sat
 * @param header      the institution and student lines for the PDF, as returned
 *                    by {@code /registration/upload}; null when the student
 *                    ticked courses by hand and there is nobody to name. Carried
 *                    here rather than re-derived from a second upload so that
 *                    choosing a sitting or correcting a date does not cost the
 *                    heading
 *
 * <p>The size limits are far above anything a real schedule needs (UG
 * registrations run to about a dozen courses). They exist so that one request
 * cannot ask for thousands of rows, or a letterhead the length of a book.
 */
public record GenerateRequest(
        @NotEmpty(message = "Select at least one course")
        @Size(max = MAX_COURSES, message = "That's too many courses for one schedule")
        List<@Size(max = 32, message = "That isn't a course code") String> courseCodes,
        @Size(max = MAX_COURSES, message = "That's too many chosen sittings")
        List<Long> sittingIds,
        @Size(max = MAX_COURSES, message = "That's too many changed sittings")
        List<@Valid SittingOverride> overrides,
        @Valid ScheduleHeader header) {

    /** Comfortably more than any student registers for. */
    public static final int MAX_COURSES = 60;

    public GenerateRequest {
        sittingIds = sittingIds == null ? List.of() : List.copyOf(sittingIds);
        overrides = overrides == null ? List.of() : List.copyOf(overrides);
    }
}
