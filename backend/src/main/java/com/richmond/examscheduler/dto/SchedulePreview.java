package com.richmond.examscheduler.dto;

import java.util.List;

/**
 * What the student is about to download, before they download it.
 *
 * @param exams        the sittings, date-ordered, exactly as the PDF will list them
 * @param notFound     requested course codes with no row in the timetable
 * @param alternatives sittings a choice ruled out. Twelve courses on UG's
 *                     timetable are examined more than once, and a student sits
 *                     one of them -- these are the ones they said they do not,
 *                     kept so the page can offer the choice back
 */
public record SchedulePreview(List<ScheduledExam> exams,
                              List<String> notFound,
                              List<ScheduledExam> alternatives) {
}
