package com.richmond.examscheduler.parser;

import java.util.List;

/**
 * One way a master timetable can be laid out.
 * <p>
 * Universities publish these as spreadsheets exported to PDF, and the shape
 * differs by faculty and by year. Rather than one parser bristling with special
 * cases, each shape gets a strategy that says whether it recognises the document
 * and then reads it. {@link PdfTimetableParser} picks between them.
 */
interface TimetableLayout {

    /** A human-readable name, used in diagnostics. */
    String name();

    /**
     * How strongly this layout recognises the document, as a count of lines it
     * can account for. The highest score wins; zero means "not this shape".
     */
    int confidence(List<String> lines);

    ParseResult parse(List<String> lines);
}
