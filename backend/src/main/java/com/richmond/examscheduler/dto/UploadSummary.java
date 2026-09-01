package com.richmond.examscheduler.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * What the upload made of the master timetable. The unplaced-line sample is the
 * quickest signal that a new timetable layout needs the parser tuned.
 */
public record UploadSummary(
        String fileName,
        int pages,
        int entriesParsed,
        int distinctCourses,
        LocalDate firstExamDate,
        LocalDate lastExamDate,
        int unplacedLines,
        List<String> unplacedSample) {
}
