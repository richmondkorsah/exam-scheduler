package com.richmond.examscheduler.parser;

import com.richmond.examscheduler.domain.ExamEntry;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;

/**
 * Turns a master timetable PDF into the CSV the application ships with.
 *
 * <pre>
 *   mvn -q compile exec:java \
 *       -Dexec.mainClass=com.richmond.examscheduler.parser.TimetableCsvExport \
 *       -Dexec.args="/path/timetable.pdf src/main/resources/timetable/exams.csv"
 * </pre>
 *
 * <p>Run once per semester, by hand, when DAMS publishes a timetable. The
 * timetable is the same for everyone and changes a few times a year, so parsing
 * it on every startup -- or asking each student to upload the same 37-page PDF --
 * is work done repeatedly to reach an answer that was already known. The CSV is
 * checked in, so a bad parse shows up as a diff before it reaches anyone.
 *
 * <p>Read the summary it prints. {@code unplaced} above zero means rows were
 * dropped, and this is the moment to notice, not after a student misses a paper.
 */
public final class TimetableCsvExport {

    private static final String HEADER = "courseCode,courseName,examDate,startTime,endTime,session,mode,venue";

    private TimetableCsvExport() {
    }

    public static void main(String[] args) throws IOException {
        if (args.length < 2) {
            System.err.println("usage: TimetableCsvExport <timetable.pdf> <out.csv>");
            System.exit(2);
        }
        Path pdfPath = Path.of(args[0]);
        Path csvPath = Path.of(args[1]);

        byte[] pdf = Files.readAllBytes(pdfPath);
        ParseResult result = new PdfTimetableParser().parse(pdf);

        List<ExamEntry> entries = result.entries().stream()
                .sorted(Comparator.comparing(ExamEntry::getExamDate)
                        .thenComparing(entry -> entry.getStartTime() == null
                                ? java.time.LocalTime.MIN : entry.getStartTime())
                        .thenComparing(ExamEntry::getCourseCode))
                .toList();

        StringBuilder csv = new StringBuilder(HEADER).append('\n');
        for (ExamEntry entry : entries) {
            csv.append(quote(entry.getCourseCode())).append(',')
                    .append(quote(entry.getCourseName())).append(',')
                    .append(quote(entry.getExamDate())).append(',')
                    .append(quote(entry.getStartTime())).append(',')
                    .append(quote(entry.getEndTime())).append(',')
                    .append(quote(entry.getSession())).append(',')
                    .append(quote(entry.getMode())).append(',')
                    .append(quote(entry.getVenue())).append('\n');
        }
        if (csvPath.getParent() != null) {
            Files.createDirectories(csvPath.getParent());
        }
        Files.writeString(csvPath, csv.toString());

        long distinct = entries.stream().map(ExamEntry::getCodeKey).distinct().count();
        System.out.printf("%s -> %s%n", pdfPath.getFileName(), csvPath);
        System.out.printf("  pages    : %d%n", PdfTextExtractor.pageCount(pdf));
        System.out.printf("  sittings : %d%n", entries.size());
        System.out.printf("  courses  : %d%n", distinct);
        System.out.printf("  dates    : %s to %s%n",
                entries.getFirst().getExamDate(), entries.getLast().getExamDate());
        System.out.printf("  unplaced : %d%s%n", result.skippedLines().size(),
                result.skippedLines().isEmpty() ? "" : "   <-- inspect these before shipping the CSV");
        result.skippedLines().stream().limit(10)
                .forEach(line -> System.out.printf("      %s%n", line));
        System.out.printf("  corrected: %d%s%n", result.corrections().size(),
                result.corrections().isEmpty() ? "" : "   <-- read differently from the print; check each");
        result.corrections().forEach(note -> System.out.printf("      %s%n", note));
    }

    /** RFC 4180 quoting: course titles carry commas and the odd quotation mark. */
    private static String quote(Object value) {
        if (value == null) {
            return "";
        }
        String text = value.toString();
        if (text.indexOf(',') < 0 && text.indexOf('"') < 0 && text.indexOf('\n') < 0) {
            return text;
        }
        return '"' + text.replace("\"", "\"\"") + '"';
    }
}
