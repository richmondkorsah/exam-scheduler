package com.richmond.examscheduler.pdf;

import com.richmond.examscheduler.dto.ScheduledExam;
import org.openpdf.text.Document;
import org.openpdf.text.DocumentException;
import org.openpdf.text.Element;
import org.openpdf.text.Font;
import org.openpdf.text.FontFactory;
import org.openpdf.text.PageSize;
import org.openpdf.text.Paragraph;
import org.openpdf.text.Phrase;
import org.openpdf.text.Rectangle;
import org.openpdf.text.pdf.PdfPCell;
import org.openpdf.text.pdf.PdfPTable;
import org.openpdf.text.pdf.PdfWriter;
import org.springframework.stereotype.Component;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Renders a student's own exam sittings as a PDF, ordered by date.
 *
 * <p>Black text on white and nothing else: it gets printed, often on a
 * department's printer, and pinned up. Who it belongs to, when each paper is,
 * and the warnings a student must not miss. Course titles are printed as the
 * master timetable prints them, so a row can be checked word for word against
 * the official notice board.
 *
 * <p>Landscape A4: a full course title has to sit beside the date, the slot and
 * a mode of examination spelled out in words, and portrait made all of it wrap.
 */
@Component
public class PersonalSchedulePdfWriter {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter SHORT_DATE = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("EEE", Locale.ENGLISH);
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH);

    /**
     * A4 on its side. Built from the page's own dimensions rather than
     * {@code PageSize.A4.rotate()}, which keeps the media box portrait and hangs
     * a /Rotate 90 on it -- that displays landscape but is still a portrait page
     * to anything that reads the box, printers included.
     */
    private static final Rectangle LANDSCAPE_A4 =
            new Rectangle(PageSize.A4.getHeight(), PageSize.A4.getWidth());

    private static final float PAGE_INSET = 42f;

    private static final Color TEXT = Color.BLACK;
    private static final Color SECONDARY = new Color(0x55, 0x55, 0x55);
    /** Between papers on the same day. */
    private static final Color LIGHT_RULE = new Color(0xD4, 0xD4, 0xD4);
    /** Between days, so a day's papers read as a group. */
    private static final Color DAY_RULE = new Color(0x80, 0x80, 0x80);

    private static final Font UNIVERSITY_FONT = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 13, TEXT);
    private static final Font INSTITUTION_FONT = FontFactory.getFont(FontFactory.HELVETICA, 10, SECONDARY);
    private static final Font PROGRAMME_FONT = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 11, TEXT);
    private static final Font TITLE_FONT = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 20, TEXT);
    private static final Font SUMMARY_FONT = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 11, TEXT);
    private static final Font META_FONT = FontFactory.getFont(FontFactory.HELVETICA, 10, SECONDARY);
    private static final Font TH_FONT = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 9, TEXT);
    private static final Font DATE_FONT = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 10, TEXT);
    private static final Font TD_FONT = FontFactory.getFont(FontFactory.HELVETICA, 10, TEXT);
    private static final Font TD_BOLD_FONT = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 10, TEXT);
    private static final Font TD_ADJUSTED_FONT = FontFactory.getFont(FontFactory.HELVETICA_OBLIQUE, 10, TEXT);
    private static final Font MODE_FONT = FontFactory.getFont(FontFactory.HELVETICA, 9, TEXT);
    private static final Font NOTE_FONT = FontFactory.getFont(FontFactory.HELVETICA_OBLIQUE, 9, SECONDARY);
    private static final Font WARNING_FONT = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 10, TEXT);
    private static final Font SPACER_FONT = FontFactory.getFont(FontFactory.HELVETICA, 2, TEXT);

    /** Marks a row the student moved, so it cannot pass for the published time. */
    private static final String ADJUSTED_MARK = " *";

    /**
     * @param entries  the student's sittings, already filtered and date-ordered
     * @param notFound requested course codes with no row in the timetable
     * @param header   the institution and student lines, or null for a bare
     *                 schedule -- the course-ticking path has no registration
     *                 behind it and therefore nobody to name
     */
    public byte[] write(List<ScheduledExam> entries, List<String> notFound, ScheduleHeader header) {
        Document document = new Document(LANDSCAPE_A4, PAGE_INSET, PAGE_INSET, 36, 36);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            PdfWriter.getInstance(document, out);
            document.addTitle("Personal Exam Schedule");
            document.open();

            if (header != null) {
                addLetterhead(document, header);
            }

            document.add(new Paragraph("Examination Schedule", TITLE_FONT));
            Paragraph summary = new Paragraph(summary(entries), SUMMARY_FONT);
            summary.setSpacingBefore(2);
            document.add(summary);
            if (header != null && header.period() != null && !header.period().isBlank()) {
                document.add(new Paragraph(header.period(), META_FONT));
            }

            PdfPTable table = scheduleTable(entries);
            table.setSpacingBefore(14);
            document.add(table);

            List<String> twiceExamined = examinedMoreThanOnce(entries);
            if (!twiceExamined.isEmpty()) {
                document.add(spacer(12));
                document.add(warning(
                        "Two sittings are listed for " + String.join(", ", twiceExamined)
                                + ". The timetable doesn't say which one is yours. Check with "
                                + "your department before the earlier date."));
            }

            if (entries.stream().anyMatch(ScheduledExam::adjusted)) {
                document.add(spacer(10));
                document.add(new Paragraph(
                        "* You changed this date or time yourself; it isn't what the master "
                                + "timetable published. Confirm it before you rely on it.",
                        NOTE_FONT));
            }

            if (!notFound.isEmpty()) {
                document.add(spacer(10));
                document.add(new Paragraph(
                        "Not on the timetable: " + String.join(", ", notFound), NOTE_FONT));
            }

            document.add(rule(LIGHT_RULE, 18, 6));
            document.add(new Paragraph(
                    "Generated " + LocalDate.now().format(DATE)
                            + " from the master examination timetable. Always confirm against the official notice board.",
                    NOTE_FONT));

            document.close();
        } catch (DocumentException e) {
            throw new IllegalStateException("Could not generate the schedule PDF", e);
        }
        return out.toByteArray();
    }

    /** Whose schedule this is: the university, the college and school, the programme. */
    private void addLetterhead(Document document, ScheduleHeader header) throws DocumentException {
        if (header.university() != null && !header.university().isBlank()) {
            document.add(new Paragraph(header.university(), UNIVERSITY_FONT));
        }
        String beneath = Stream.of(header.college(), header.school())
                .filter(line -> line != null && !line.isBlank())
                .collect(Collectors.joining(", "));
        if (!beneath.isBlank()) {
            document.add(new Paragraph(beneath, INSTITUTION_FONT));
        }
        String programme = header.programmeAndLevel();
        if (programme != null && !programme.isBlank()) {
            Paragraph line = new Paragraph(programme, PROGRAMME_FONT);
            line.setSpacingBefore(4);
            document.add(line);
        }
        document.add(rule(DAY_RULE, 4, 14));
    }

    /**
     * "6 papers, 25 Jan to 6 Feb 2027", or what to say when there are none. A
     * course listed with two sittings is one paper: the student sits one of them.
     */
    private String summary(List<ScheduledExam> entries) {
        if (entries.isEmpty()) {
            return "No exams found";
        }
        LocalDate first = entries.getFirst().examDate();
        LocalDate last = entries.getLast().examDate();
        String span = first.equals(last)
                ? "on " + first.format(DATE)
                : first.format(SHORT_DATE) + " to " + last.format(DATE);
        long papers = entries.stream().map(ScheduledExam::courseCode).distinct().count();
        return "%d paper%s, %s".formatted(papers, papers == 1 ? "" : "s", span);
    }

    /**
     * Course codes with more than one sitting in this schedule.
     * <p>
     * A dozen of UG's courses are examined twice and the master timetable does
     * not say which sitting belongs to whom, so both are carried until the
     * student picks one. Printed without comment that reads as two exams, and a
     * student plans for the wrong one.
     */
    private static List<String> examinedMoreThanOnce(List<ScheduledExam> entries) {
        Map<String, Long> sittings = entries.stream().collect(
                Collectors.groupingBy(ScheduledExam::courseCode, LinkedHashMap::new, Collectors.counting()));
        return sittings.entrySet().stream()
                .filter(course -> course.getValue() > 1)
                .map(Map.Entry::getKey)
                .toList();
    }

    private PdfPTable scheduleTable(List<ScheduledExam> entries) throws DocumentException {
        // Sized to the longest thing each column can hold. The title and the
        // mode carry free text and wrap; the rest must not, because a date or a
        // slot breaking over two lines reads badly.
        // Date first: this is a schedule, and the question it answers is "when".
        PdfPTable table = new PdfPTable(new float[]{2.5f, 1.6f, 1.5f, 6.4f, 4.6f});
        table.setWidthPercentage(100);
        // A schedule that runs onto a second page repeats its headings there.
        table.setHeaderRows(1);

        for (String heading : List.of("Date", "Time", "Course", "Course title", "Mode")) {
            table.addCell(headerCell(heading));
        }

        if (entries.isEmpty()) {
            PdfPCell empty = new PdfPCell(new Phrase("Nothing scheduled.", NOTE_FONT));
            empty.setColspan(5);
            empty.setPadding(10);
            empty.setBorder(Rectangle.NO_BORDER);
            table.addCell(empty);
            return table;
        }

        LocalDate previous = null;
        for (ScheduledExam entry : entries) {
            // A moved row is set in italic and flagged, in both the columns a
            // student can move, so the change survives being read off paper.
            Font when = entry.adjusted() ? TD_ADJUSTED_FONT : TD_FONT;
            String mark = entry.adjusted() ? ADJUSTED_MARK : "";
            boolean newDay = previous != null && !entry.examDate().equals(previous);
            previous = entry.examDate();

            table.addCell(bodyCell(formatDate(entry.examDate()) + mark,
                    entry.adjusted() ? when : DATE_FONT, newDay));
            table.addCell(bodyCell(formatSlot(entry.startTime(), entry.endTime()) + mark, when, newDay));
            table.addCell(bodyCell(entry.courseCode(), TD_BOLD_FONT, newDay));
            table.addCell(bodyCell(orDash(entry.courseName()), TD_FONT, newDay));
            table.addCell(bodyCell(orDash(entry.mode()), MODE_FONT, newDay));
        }
        return table;
    }

    private PdfPCell headerCell(String text) {
        PdfPCell cell = new PdfPCell(new Phrase(text, TH_FONT));
        cell.setBorder(Rectangle.BOTTOM);
        cell.setBorderColorBottom(TEXT);
        cell.setBorderWidthBottom(1f);
        cell.setPaddingTop(2);
        cell.setPaddingBottom(6);
        cell.setPaddingLeft(6);
        cell.setPaddingRight(6);
        return cell;
    }

    private PdfPCell bodyCell(String text, Font font, boolean newDay) {
        PdfPCell cell = new PdfPCell(new Phrase(text, font));
        cell.setBorder(Rectangle.TOP);
        cell.setBorderColorTop(newDay ? DAY_RULE : LIGHT_RULE);
        cell.setBorderWidthTop(newDay ? 0.8f : 0.5f);
        cell.setPaddingTop(8);
        cell.setPaddingBottom(8);
        cell.setPaddingLeft(6);
        cell.setPaddingRight(6);
        cell.setVerticalAlignment(Element.ALIGN_MIDDLE);
        return cell;
    }

    /** The double-sitting notice: boxed, so it isn't read past. */
    private PdfPTable warning(String text) {
        PdfPTable box = new PdfPTable(1);
        box.setWidthPercentage(100);
        PdfPCell cell = new PdfPCell(new Phrase(text, WARNING_FONT));
        cell.setBorder(Rectangle.BOX);
        cell.setBorderColor(TEXT);
        cell.setBorderWidth(1f);
        cell.setPadding(8);
        box.addCell(cell);
        return box;
    }

    /** A horizontal rule, drawn as a bordered table because OpenPDF has none. */
    private PdfPTable rule(Color color, float spacingBefore, float spacingAfter) {
        PdfPTable line = new PdfPTable(1);
        line.setWidthPercentage(100);
        line.setSpacingBefore(spacingBefore);
        line.setSpacingAfter(spacingAfter);
        PdfPCell cell = new PdfPCell(new Phrase(" ", SPACER_FONT));
        cell.setFixedHeight(0.1f);
        cell.setBorder(Rectangle.BOTTOM);
        cell.setBorderColorBottom(color);
        cell.setBorderWidthBottom(0.5f);
        line.addCell(cell);
        return line;
    }

    /** "Mon, 14 Dec 2026" -- the day and the date read as one thing. */
    private String formatDate(LocalDate date) {
        return date.format(DAY) + ", " + date.format(DATE);
    }

    /**
     * The sitting time. UG publishes a start only, so the common case is one
     * time; a timetable that gives both still renders as a range.
     */
    private String formatSlot(LocalTime start, LocalTime end) {
        if (start == null && end == null) {
            return "—";
        }
        if (end == null) {
            return start.format(TIME);
        }
        if (start == null) {
            return "until " + end.format(TIME);
        }
        return start.format(TIME) + " – " + end.format(TIME);
    }

    private String orDash(String value) {
        return value == null || value.isBlank() ? "—" : value;
    }

    private Paragraph spacer(float height) {
        Paragraph paragraph = new Paragraph(" ");
        paragraph.setLeading(height);
        return paragraph;
    }
}
