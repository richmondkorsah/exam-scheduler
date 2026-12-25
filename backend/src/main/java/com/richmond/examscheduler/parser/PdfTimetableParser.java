package com.richmond.examscheduler.parser;

import java.io.IOException;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/**
 * Turns a master exam timetable PDF into {@link com.richmond.examscheduler.domain.ExamEntry} rows.
 *
 * <p>Universities lay these out differently — UG's final examinations timetable
 * groups courses into session blocks under a repeated date heading, while other
 * faculties publish a row per exam. Each shape is a {@link TimetableLayout}; this
 * class only decides which one is looking at the document, by asking each how
 * much of it it can account for.
 *
 * <p>To support a new shape, add a layout rather than adding branches here.
 *
 * <p>Not a Spring bean: the running app never parses a timetable. Only the
 * offline tools ({@link TimetableCsvExport}, {@link TimetableTextDump}) and the
 * tests do.
 */
public class PdfTimetableParser {

    private final List<TimetableLayout> layouts = List.of(
            SessionBlockLayout.campusFigures(),
            SessionBlockLayout.spelledModes(),
            new GroupedRowLayout());

    public ParseResult parse(byte[] pdf) throws IOException {
        return parseText(PdfTextExtractor.extractRows(pdf));
    }

    /**
     * Parses already-extracted text. Kept separate from {@link #parse(byte[])} so
     * the line handling can be exercised without a PDF.
     */
    public ParseResult parseText(String text) {
        List<String> lines = Arrays.asList(text.split("\\R"));
        return chooseLayout(lines).parse(lines);
    }

    /** Which layout recognises this document, and how it read it. */
    public String describeLayout(String text) {
        return chooseLayout(Arrays.asList(text.split("\\R"))).name();
    }

    private TimetableLayout chooseLayout(List<String> lines) {
        return layouts.stream()
                .filter(layout -> layout.confidence(lines) > 0)
                .max(Comparator.comparingInt(layout -> layout.confidence(lines)))
                .orElse(layouts.getLast());
    }
}
