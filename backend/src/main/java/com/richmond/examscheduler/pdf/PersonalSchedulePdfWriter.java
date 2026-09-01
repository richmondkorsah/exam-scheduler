package com.richmond.examscheduler.pdf;

import com.richmond.examscheduler.dto.ScheduledExam;
import org.openpdf.text.Document;
import org.openpdf.text.DocumentException;
import org.openpdf.text.Chunk;
import org.openpdf.text.Element;
import org.openpdf.text.Font;
import org.openpdf.text.FontFactory;
import org.openpdf.text.PageSize;
import org.openpdf.text.Rectangle;
import org.openpdf.text.Paragraph;
import org.openpdf.text.Phrase;
import org.openpdf.text.pdf.ColumnText;
import org.openpdf.text.pdf.PdfContentByte;
import org.openpdf.text.pdf.PdfPCell;
import org.openpdf.text.pdf.PdfPageEvent;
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
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.Locale;

/**
 * Renders a student's own exam sittings as a one-page-ish PDF, ordered by date.
 * <p>
 * Landscape A4: a full course title has to sit beside the date, the slot and a
 * mode of examination spelled out in words, and portrait made all of it wrap.
 */
@Component
public class PersonalSchedulePdfWriter {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter SHORT_DATE = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("EEE", Locale.ENGLISH);
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH);
    private static final DateTimeFormatter GENERATED_AT = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);

    /**
     * A4 on its side. Built from the page's own dimensions rather than
     * {@code PageSize.A4.rotate()}, which keeps the media box portrait and hangs
     * a /Rotate 90 on it -- that displays landscape but is still a portrait page
     * to anything that reads the box, printers included.
     */
    private static final Rectangle LANDSCAPE_A4 =
            new Rectangle(PageSize.A4.getHeight(), PageSize.A4.getWidth());

    private static final Color INK = new Color(0x11, 0x18, 0x27);
    private static final Color MUTED = new Color(0x6B, 0x72, 0x80);
    /** Row separators. Light enough to group rows without drawing a grid. */
    private static final Color RULE = new Color(0xE5, 0xE7, 0xEB);
    /** Under the column headings and the letterhead: the only strong lines. */
    private static final Color ACCENT = new Color(0x1E, 0x3A, 0x5F);
    /** The masthead band. Dark enough to carry white type at 13pt. */
    private static final Color BAND = new Color(0x14, 0x2A, 0x47);
    private static final Color ON_BAND = new Color(0xFF, 0xFF, 0xFF);
    private static final Color ON_BAND_MUTED = new Color(0xB8, 0xC5, 0xD6);
    /** Alternating row tint. Barely there on screen; enough to track a row across. */
    private static final Color ZEBRA = new Color(0xF8, 0xFA, 0xFC);
    /** The double-sitting notice: a tint and a bar, not raised italics. */
    private static final Color CAUTION_BG = new Color(0xFE, 0xF6, 0xEC);
    private static final Color CAUTION_BAR = new Color(0xC2, 0x6A, 0x1B);

    /** Height of the masthead band, and how far the text sits inside the page. */
    private static final float BAND_HEIGHT = 86f;
    private static final float PAGE_INSET = 42f;

    private static final Font UNIVERSITY_FONT = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 15, ON_BAND);
    private static final Font INSTITUTION_FONT = FontFactory.getFont(FontFactory.HELVETICA, 9, ON_BAND_MUTED);
    /** The programme, in the band: the line a student looks for first. */
    private static final Font PROGRAMME_FONT = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 12, ON_BAND);
    private static final Font META_FONT = FontFactory.getFont(FontFactory.HELVETICA, 9.5f, MUTED);
    private static final Font META_STRONG_FONT = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 9.5f, INK);
    private static final Font DATE_FONT = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 10, INK);
    /** The mode is the longest shouted string on the page; small keeps it calm. */
    private static final Font MODE_FONT = FontFactory.getFont(FontFactory.HELVETICA, 8.5f, MUTED);
    private static final Font TITLE_FONT = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 24, INK);
    private static final Font SUBTITLE_FONT = FontFactory.getFont(FontFactory.HELVETICA, 9.5f, MUTED);
    /** Column headings: small and quiet, because the rule under them does the work. */
    private static final Font TH_FONT = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 7.5f, MUTED);
    private static final Font TD_FONT = FontFactory.getFont(FontFactory.HELVETICA, 10, INK);
    private static final Font TD_BOLD_FONT = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 10, INK);
    private static final Font NOTE_FONT = FontFactory.getFont(FontFactory.HELVETICA_OBLIQUE, 9, MUTED);
    private static final Font WARNING_FONT =
            FontFactory.getFont(FontFactory.HELVETICA_BOLD, 9, new Color(0x9A, 0x34, 0x12));
    private static final Font TD_ADJUSTED_FONT =
            FontFactory.getFont(FontFactory.HELVETICA_OBLIQUE, 10, INK);

    /** Marks a row the student moved, so it cannot pass for the published time. */
    private static final String ADJUSTED_MARK = " *";

    /**
     * @param entries      the student's sittings, already filtered and date-ordered
     * @param notFound     requested course codes with no row in the timetable
     */
    public byte[] write(List<ScheduledExam> entries, List<String> notFound) {
        return write(entries, notFound, null);
    }

    /**
     * @param header the institution and student lines, or null for a bare
     *               schedule -- the course-ticking path has no registration
     *               behind it and therefore nobody to name
     */
    public byte[] write(List<ScheduledExam> entries, List<String> notFound, ScheduleHeader header) {
        // The top margin clears the masthead, which is painted edge to edge by a
        // page event rather than added as content -- a band that stops at the
        // margin reads as a floating bar rather than as the head of the page.
        float top = header == null ? 44 : BAND_HEIGHT + 22;
        Document document = new Document(LANDSCAPE_A4, PAGE_INSET, PAGE_INSET, top, 44);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            PdfWriter writer = PdfWriter.getInstance(document, out);
            if (header != null) {
                writer.setPageEvent(new Masthead(header));
            }
            document.addTitle("Personal Exam Schedule");
            document.open();

            document.add(titleRow(entries, header));
            document.add(spacer(12));
            document.add(scheduleTable(entries));

            List<String> twiceExamined = examinedMoreThanOnce(entries);
            if (!twiceExamined.isEmpty()) {
                document.add(spacer(14));
                document.add(caution(
                        "Two sittings are listed for " + String.join(", ", twiceExamined)
                                + ". The timetable does not say which one is yours. Check with "
                                + "your department before the earlier date."));
            }

            if (entries.stream().anyMatch(ScheduledExam::adjusted)) {
                document.add(spacer(12));
                document.add(new Paragraph(
                        "* You changed this date or time yourself; it is not what the master "
                                + "timetable published. Confirm it before you rely on it.",
                        NOTE_FONT));
            }

            if (!notFound.isEmpty()) {
                document.add(spacer(14));
                document.add(new Paragraph(
                        "Not on the timetable: " + String.join(", ", notFound), NOTE_FONT));
            }

            document.add(rule(RULE, 0.5f, 20, 8));
            document.add(new Paragraph(
                    "Generated " + LocalDate.now().format(GENERATED_AT)
                            + " from the master examination timetable. Always confirm against the official notice board.",
                    NOTE_FONT));

            document.close();
        } catch (DocumentException e) {
            throw new IllegalStateException("Could not generate the schedule PDF", e);
        }
        return out.toByteArray();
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

    private Paragraph title() {
        Paragraph paragraph = new Paragraph("Examination Schedule", TITLE_FONT);
        paragraph.setSpacingAfter(3);
        return paragraph;
    }

    /**
     * The title on the left, the facts about this schedule on the right.
     * <p>
     * Two columns rather than a stack: the title and the counts are different
     * kinds of information, and setting them apart lets each be read without
     * the other.
     */
    private PdfPTable titleRow(List<ScheduledExam> entries, ScheduleHeader header) {
        PdfPTable row = new PdfPTable(new float[]{1.1f, 1f});
        row.setWidthPercentage(100);

        Paragraph left = new Paragraph();
        left.add(new Chunk("Examination Schedule", TITLE_FONT));
        row.addCell(borderless(left, Element.ALIGN_LEFT));

        Paragraph right = new Paragraph();
        right.add(new Chunk(countAndSpan(entries), META_STRONG_FONT));
        if (header != null && !header.period().isBlank()) {
            right.add(Chunk.NEWLINE);
            right.add(new Chunk(header.period(), META_FONT));
        }
        row.addCell(borderless(right, Element.ALIGN_RIGHT));
        return row;
    }

    private PdfPCell borderless(Paragraph content, int alignment) {
        PdfPCell cell = new PdfPCell(content);
        cell.setBorder(Rectangle.NO_BORDER);
        cell.setHorizontalAlignment(alignment);
        cell.setPadding(0);
        content.setAlignment(alignment);
        return cell;
    }

    /** "8 exams · 29 Aug – 18 Sep 2026", or what to say when there are none. */
    private String countAndSpan(List<ScheduledExam> entries) {
        if (entries.isEmpty()) {
            return "No exams found";
        }
        LocalDate first = entries.getFirst().examDate();
        LocalDate last = entries.getLast().examDate();
        String span = first.equals(last)
                ? first.format(DATE)
                : first.format(SHORT_DATE) + " – " + last.format(DATE);
        return "%d exam%s   ·   %s".formatted(entries.size(), entries.size() == 1 ? "" : "s", span);
    }

    private PdfPTable scheduleTable(List<ScheduledExam> entries) throws DocumentException {
        // Sized to the longest thing each column can hold. COURSE TITLE and MODE
        // are the two that carry free text and wrap; the rest must not, because a
        // date or a slot breaking over two lines reads badly.
        // SESSION is gone: it said MORNING beside 7:30 AM, which is the same
        // fact twice, and the width is better spent on the title and the mode.
        // Date first: this is a schedule, and the question it answers is "when".
        PdfPTable table = new PdfPTable(new float[]{2.5f, 1.6f, 1.5f, 6.4f, 4.6f});
        table.setWidthPercentage(100);
        table.setHeaderRows(1);

        for (String heading : List.of("DATE", "TIME", "COURSE", "COURSE TITLE", "MODE")) {
            table.addCell(headerCell(heading));
        }

        if (entries.isEmpty()) {
            PdfPCell empty = new PdfPCell(new Phrase("Nothing scheduled.", NOTE_FONT));
            empty.setColspan(5);
            empty.setPadding(10);
            empty.setBorderColor(RULE);
            table.addCell(empty);
            return table;
        }

        boolean tint = false;
        for (ScheduledExam entry : entries) {
            // A moved row is set in italic and flagged, in both the columns a
            // student can move, so the change survives being read off paper.
            Font when = entry.adjusted() ? TD_ADJUSTED_FONT : TD_FONT;
            String mark = entry.adjusted() ? ADJUSTED_MARK : "";
            Color background = tint ? ZEBRA : null;
            tint = !tint;

            table.addCell(bodyCell(formatDate(entry.examDate()) + mark,
                    entry.adjusted() ? when : DATE_FONT, background));
            table.addCell(bodyCell(formatSlot(entry.startTime(), entry.endTime()) + mark, when, background));
            table.addCell(bodyCell(entry.courseCode(), TD_BOLD_FONT, background));
            table.addCell(bodyCell(orDash(entry.courseName()), TD_FONT, background));
            table.addCell(bodyCell(orDash(entry.mode()), MODE_FONT, background));
        }
        return table;
    }

    /**
     * A column heading: small, quiet, and underlined.
     * <p>
     * The old shaded band with a full grid around it fought the text for
     * attention. One rule under the headings separates them from the rows, and
     * the rows then need no vertical lines at all -- the columns are already
     * visible from the alignment.
     */
    private PdfPCell headerCell(String text) {
        PdfPCell cell = new PdfPCell(new Phrase(text, TH_FONT));
        cell.setBorder(Rectangle.BOTTOM);
        cell.setBorderColorBottom(ACCENT);
        cell.setBorderWidthBottom(0.8f);
        cell.setPaddingBottom(6);
        cell.setPaddingTop(2);
        cell.setPaddingLeft(8);
        cell.setPaddingRight(8);
        return cell;
    }

    private PdfPCell bodyCell(String text, Font font) {
        return bodyCell(text, font, null);
    }

    private PdfPCell bodyCell(String text, Font font, Color background) {
        PdfPCell cell = new PdfPCell(new Phrase(text, font));
        if (background != null) {
            cell.setBackgroundColor(background);
        }
        cell.setBorder(Rectangle.BOTTOM);
        cell.setBorderColorBottom(RULE);
        cell.setBorderWidthBottom(0.5f);
        // Generous vertical padding: the rows are what the page is for, and the
        // air between them is what makes a wrapped title readable.
        cell.setPaddingTop(9);
        cell.setPaddingBottom(9);
        cell.setPaddingLeft(8);
        cell.setPaddingRight(8);
        cell.setVerticalAlignment(Element.ALIGN_MIDDLE);
        return cell;
    }

    /**
     * The double-sitting notice, as a tinted panel with a bar down its edge.
     * <p>
     * It was bold dark red running the width of the page, which reads as an
     * error rather than as something to check. This is the one thing on the
     * page that could cost a student a paper, so it should be noticeable and
     * calm rather than loud.
     */
    private PdfPTable caution(String text) {
        PdfPTable panel = new PdfPTable(1);
        panel.setWidthPercentage(100);
        PdfPCell cell = new PdfPCell(new Phrase(text, WARNING_FONT));
        cell.setBackgroundColor(CAUTION_BG);
        cell.setBorder(Rectangle.LEFT);
        cell.setBorderColorLeft(CAUTION_BAR);
        cell.setBorderWidthLeft(3f);
        cell.setPadding(10);
        cell.setPaddingLeft(12);
        panel.addCell(cell);
        return panel;
    }

    /**
     * Paints the masthead edge to edge, on every page.
     * <p>
     * A page event rather than flowed content: it has to reach the paper's edge,
     * and a schedule that runs to a second page should still say whose it is.
     */
    private record Masthead(ScheduleHeader header) implements PdfPageEvent {

        @Override
        public void onEndPage(PdfWriter writer, Document document) {
            Rectangle page = document.getPageSize();
            float top = page.getHeight();

            PdfContentByte canvas = writer.getDirectContentUnder();
            canvas.saveState();
            canvas.setColorFill(BAND);
            canvas.rectangle(0, top - BAND_HEIGHT, page.getWidth(), BAND_HEIGHT);
            canvas.fill();
            canvas.restoreState();

            PdfContentByte text = writer.getDirectContent();
            float centre = page.getWidth() / 2;
            ColumnText.showTextAligned(text, Element.ALIGN_CENTER,
                    new Phrase(header.university(), UNIVERSITY_FONT),
                    centre, top - 30, 0);

            String beneath = Stream.of(header.college(), header.school())
                    .filter(line -> line != null && !line.isBlank())
                    .collect(Collectors.joining("   ·   "));
            if (!beneath.isBlank()) {
                ColumnText.showTextAligned(text, Element.ALIGN_CENTER,
                        new Phrase(beneath, INSTITUTION_FONT),
                        centre, top - 45, 0);
            }
            // The programme sits with the institution rather than under the
            // title: it says whose schedule this is, which is the first thing
            // anyone reads and the last thing that should be set in grey.
            String programme = header.programmeAndLevel();
            if (!programme.isBlank()) {
                ColumnText.showTextAligned(text, Element.ALIGN_CENTER,
                        new Phrase(programme, PROGRAMME_FONT),
                        centre, top - 70, 0);
            }
        }

        // The rest of the lifecycle is of no interest here.
        @Override public void onOpenDocument(PdfWriter writer, Document document) { }
        @Override public void onStartPage(PdfWriter writer, Document document) { }
        @Override public void onCloseDocument(PdfWriter writer, Document document) { }
        @Override public void onParagraph(PdfWriter writer, Document document, float position) { }
        @Override public void onParagraphEnd(PdfWriter writer, Document document, float position) { }
        @Override public void onChapter(PdfWriter writer, Document document, float position, Paragraph title) { }
        @Override public void onChapterEnd(PdfWriter writer, Document document, float position) { }
        @Override public void onSection(PdfWriter writer, Document document, float position, int depth, Paragraph title) { }
        @Override public void onSectionEnd(PdfWriter writer, Document document, float position) { }
        @Override public void onGenericTag(PdfWriter writer, Document document, Rectangle rect, String text) { }
    }

    /** A horizontal rule, drawn as a bordered table because OpenPDF has none. */
    private PdfPTable rule(Color color, float width, float spacingBefore, float spacingAfter) {
        PdfPTable line = new PdfPTable(1);
        line.setWidthPercentage(100);
        line.setSpacingBefore(spacingBefore);
        line.setSpacingAfter(spacingAfter);
        PdfPCell cell = new PdfPCell(new Phrase(" ", SUBTITLE_FONT));
        cell.setFixedHeight(0.1f);
        cell.setBorder(Rectangle.BOTTOM);
        cell.setBorderColorBottom(color);
        cell.setBorderWidthBottom(width);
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
