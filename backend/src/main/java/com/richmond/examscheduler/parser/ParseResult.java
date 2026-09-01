package com.richmond.examscheduler.parser;

import com.richmond.examscheduler.domain.ExamEntry;

import java.util.List;

/**
 * What the parser made of a master timetable, including the lines it could not
 * place -- those are the tuning signal when a new timetable layout shows up.
 *
 * @param entries       exam sittings recovered from the PDF
 * @param skippedLines  non-blank lines that produced no entry
 * @param totalLines    non-blank lines seen in the extracted text
 */
public record ParseResult(List<ExamEntry> entries, List<String> skippedLines, int totalLines) {
}
