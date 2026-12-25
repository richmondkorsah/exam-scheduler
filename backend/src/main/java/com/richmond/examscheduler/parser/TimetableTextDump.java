package com.richmond.examscheduler.parser;

import com.richmond.examscheduler.domain.ExamEntry;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Standalone diagnostic for a master timetable PDF -- no Spring, no server.
 *
 * <pre>
 *   mvn -q compile exec:java -Dexec.mainClass=com.richmond.examscheduler.parser.TimetableTextDump \
 *       -Dexec.args="/path/to/master-timetable.pdf"
 * </pre>
 *
 * <p>Prints the raw extracted text with column gaps made visible, then what the
 * parser made of it. When a new timetable parses badly, run this first: the
 * "COULD NOT PLACE" section says exactly which lines to teach
 * {@link TimetableTokens} about.
 */
public final class TimetableTextDump {

    public static void main(String[] args) throws IOException {
        if (args.length < 1) {
            System.err.println("usage: TimetableTextDump <path-to-pdf> [--quiet]");
            System.exit(2);
        }
        Path pdfPath = Path.of(args[0]);
        boolean showRawText = !List.of(args).contains("--quiet");

        byte[] pdf = Files.readAllBytes(pdfPath);
        String text = PdfTextExtractor.extractRows(pdf);

        System.out.printf("File      : %s (%,d bytes)%n", pdfPath.getFileName(), pdf.length);
        System.out.printf("Pages     : %d%n", PdfTextExtractor.pageCount(pdf));

        if (showRawText) {
            System.out.println();
            System.out.println("=== RAW EXTRACTED TEXT (column gaps shown as ··) ===");
            String[] lines = text.split("\\R");
            for (int i = 0; i < lines.length; i++) {
                if (lines[i].isBlank()) {
                    continue;
                }
                System.out.printf("%4d | %s%n", i + 1, lines[i].replaceAll(" {2,}", "··"));
            }
        }

        ParseResult result = new PdfTimetableParser().parseText(text);

        System.out.println();
        System.out.println("=== PARSED ENTRIES ===");
        for (ExamEntry entry : result.entries()) {
            System.out.printf("  %-12s %s  %s-%s  %s%n",
                    entry.getCourseCode(),
                    entry.getExamDate(),
                    entry.getStartTime() == null ? "  ?  " : entry.getStartTime(),
                    entry.getEndTime() == null ? "  ?  " : entry.getEndTime(),
                    entry.getVenue() == null ? "(no venue)" : entry.getVenue());
        }

        if (!result.skippedLines().isEmpty()) {
            System.out.println();
            System.out.println("=== COULD NOT PLACE ===");
            result.skippedLines().forEach(line -> System.out.println("  " + line));
        }

        if (!result.corrections().isEmpty()) {
            System.out.println();
            System.out.println("=== READ DIFFERENTLY FROM THE PRINT ===");
            result.corrections().forEach(note -> System.out.println("  " + note));
        }

        long distinctCourses = result.entries().stream()
                .map(ExamEntry::getCourseCode).distinct().count();
        long missingTimes = result.entries().stream().filter(e -> e.getStartTime() == null).count();
        long missingVenues = result.entries().stream().filter(e -> e.getVenue() == null).count();

        System.out.println();
        System.out.println("=== SUMMARY ===");
        System.out.printf("  layout          : %s%n", new PdfTimetableParser().describeLayout(text));
        System.out.printf("  lines read      : %d%n", result.totalLines());
        System.out.printf("  entries parsed  : %d%n", result.entries().size());
        System.out.printf("  distinct courses: %d%n", distinctCourses);
        System.out.printf("  missing times   : %d%n", missingTimes);
        System.out.printf("  missing venues  : %d%n", missingVenues);
        System.out.printf("  unplaced lines  : %d%n", result.skippedLines().size());
    }

    private TimetableTextDump() {
    }
}
