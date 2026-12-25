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
 * @param corrections   what was read differently from how it was printed, and why:
 *                      a year the weekday contradicts, a sitting at 11:30 PM. Each
 *                      one is a judgement worth a human glance before shipping.
 */
public record ParseResult(List<ExamEntry> entries, List<String> skippedLines, int totalLines,
                          List<String> corrections) {

    public ParseResult(List<ExamEntry> entries, List<String> skippedLines, int totalLines) {
        this(entries, skippedLines, totalLines, List.of());
    }
}
