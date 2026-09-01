package com.richmond.examscheduler.dto;

import com.richmond.examscheduler.pdf.ScheduleHeader;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;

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
 */
public record GenerateRequest(
        @NotEmpty(message = "Select at least one course")
        List<String> courseCodes,
        List<Long> sittingIds,
        @Valid List<SittingOverride> overrides,
        ScheduleHeader header) {

    public GenerateRequest {
        sittingIds = sittingIds == null ? List.of() : List.copyOf(sittingIds);
        overrides = overrides == null ? List.of() : List.copyOf(overrides);
    }
}
