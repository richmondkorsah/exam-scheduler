package com.richmond.examscheduler.parser;

import com.richmond.examscheduler.domain.ExamEntry;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A timetable whose rows carry their own date, or sit under a heading that does.
 *
 * <p>Two shapes, read by the same pass:
 * <ul>
 *   <li><b>Self-contained rows</b> -- every row carries its own date and time,
 *       e.g. {@code DCIT 204   12/12/2026   9:00AM-11:00AM   JQB 12}.</li>
 *   <li><b>Grouped rows</b> -- a date (and often a session time) appears once as
 *       a heading and the course rows beneath it inherit that slot.</li>
 * </ul>
 *
 * <p>Rows are read as columns wherever the PDF preserved the gaps between them,
 * and fall back to scanning the whole line when it did not. This is also the
 * fallback layout: it makes what it can of anything no other layout claims.
 */
final class GroupedRowLayout implements TimetableLayout {

    /** Column gaps survive text extraction as runs of two or more spaces. */
    private static final Pattern COLUMN_GAP = Pattern.compile(" {2,}");

    /** Page furniture that should never become an exam entry. */
    private static final Pattern NOISE = Pattern.compile(
            "^(page\\s*\\d+|.*\\bpage \\d+ of \\d+\\b.*|university of ghana.*|"
                    + "college of.*|school of.*|.*examination(s)? time ?table.*|"
                    + "semester.*|academic year.*|course\\s*code.*|.*\\bvenue\\b\\s*$|"
                    + ".*\\bmode of writing\\b.*)$",
            Pattern.CASE_INSENSITIVE);

    /** Words that mark a cell as a room rather than a course title. */
    private static final Pattern VENUE_HINT = Pattern.compile(
            "\\b(hall|room|rm|aud|auditorium|lab|laboratory|block|bldg|building|"
                    + "centre|center|annex|pav|pavilion|theatre|theater|jqb|nnb|ncb|"
                    + "gym|park|field|floor)\\b",
            Pattern.CASE_INSENSITIVE);

    /** Short all-caps codes with a number, e.g. {@code JQB 12}, {@code NNB3}. */
    private static final Pattern VENUE_SHAPE = Pattern.compile("^[A-Z][A-Z.'/-]{1,12}\\s?\\d{1,3}[A-Z]?$");

    @Override
    public String name() {
        return "date and session headings";
    }

    /**
     * The fallback layout, so it always offers a floor of 1: when nothing else
     * recognises the document this is what reads it.
     */
    @Override
    public int confidence(List<String> lines) {
        return 1;
    }

    @Override
    public ParseResult parse(List<String> lines) {
        List<ExamEntry> entries = new ArrayList<>();
        List<String> skipped = new ArrayList<>();
        int totalLines = 0;

        // Carried forward from heading rows onto the course rows beneath them.
        LocalDate currentDate = null;
        TimetableTokens.TimeRangeMatch currentSlot = null;

        for (String rawLine : lines) {
            String line = rawLine.stripTrailing();
            if (TimetableTokens.normalise(line).isEmpty()) {
                continue;
            }
            totalLines++;

            String normalised = TimetableTokens.normalise(line);
            if (NOISE.matcher(normalised).matches()) {
                continue;
            }

            Row row = readRow(line);

            if (row.courseCodes().isEmpty()) {
                // A heading: remember whatever slot information it carries.
                if (row.date() != null) {
                    currentDate = row.date();
                    currentSlot = null; // a new day invalidates the previous session time
                }
                if (row.slot() != null) {
                    currentSlot = row.slot();
                }
                if (row.date() == null && row.slot() == null) {
                    skipped.add(normalised);
                }
                continue;
            }

            LocalDate date = row.date() != null ? row.date() : currentDate;
            if (date == null) {
                // A course row before any date was established -- nothing to hang it on.
                skipped.add(normalised);
                continue;
            }
            if (row.date() != null) {
                currentDate = row.date();
            }

            TimetableTokens.TimeRangeMatch slot = row.slot() != null ? row.slot() : currentSlot;
            if (row.slot() != null) {
                currentSlot = row.slot();
            }

            for (String code : row.courseCodes()) {
                entries.add(new ExamEntry(
                        code,
                        blankToNull(row.courseName()),
                        date,
                        slot == null ? null : slot.start(),
                        slot == null ? null : slot.end(),
                        blankToNull(row.venue()),
                        blankToNull(row.mode())));
            }
        }

        return new ParseResult(dedupe(entries), skipped, totalLines);
    }

    /**
     * Reads one line into its parts, preferring the PDF's own column boundaries
     * and falling back to scanning the line as a whole.
     */
    private Row readRow(String line) {
        List<String> cells = splitCells(line);
        return cells.size() >= 2 ? readColumnRow(cells) : readInlineRow(TimetableTokens.normalise(line));
    }

    private List<String> splitCells(String line) {
        List<String> cells = new ArrayList<>();
        for (String cell : COLUMN_GAP.split(line.strip())) {
            String trimmed = TimetableTokens.normalise(cell);
            if (!trimmed.isEmpty()) {
                cells.add(trimmed);
            }
        }
        return cells;
    }

    private Row readColumnRow(List<String> cells) {
        LocalDate date = null;
        TimetableTokens.TimeRangeMatch slot = null;
        String mode = null;
        List<String> codes = new ArrayList<>();
        List<String> leftovers = new ArrayList<>();

        for (String cell : cells) {
            List<String> cellCodes = findCourseCodes(cell);
            // A room like "JQB 100" is shaped exactly like a course code. The
            // course column comes first, so once codes are in hand a later
            // code-shaped cell is the room, not another course.
            boolean roomNotCourse = !codes.isEmpty() && looksLikeVenue(cell);
            if (!cellCodes.isEmpty() && !roomNotCourse) {
                codes.addAll(cellCodes);
                String remainder = stripCourseCodes(cell);
                if (!remainder.isBlank()) {
                    leftovers.add(remainder);
                }
                continue;
            }
            if (mode == null) {
                Optional<String> found = TimetableTokens.modeCell(cell);
                if (found.isPresent()) {
                    mode = found.get();
                    continue;
                }
            }
            if (date == null) {
                Optional<TimetableTokens.DateMatch> found = TimetableTokens.findDate(cell);
                if (found.isPresent()) {
                    date = found.get().date();
                    continue;
                }
            }
            if (slot == null) {
                Optional<TimetableTokens.TimeRangeMatch> found = TimetableTokens.parseTimeRange(cell);
                if (found.isPresent()) {
                    slot = found.get();
                    continue;
                }
            }
            leftovers.add(cell);
        }

        Split split = splitNameAndVenue(leftovers);
        return new Row(codes, date, slot, split.name(), split.venue(), mode);
    }

    private Row readInlineRow(String line) {
        String remainder = line;

        LocalDate date = null;
        Optional<TimetableTokens.DateMatch> dateMatch = TimetableTokens.findDate(remainder);
        if (dateMatch.isPresent()) {
            date = dateMatch.get().date();
            remainder = cut(remainder, dateMatch.get().start(), dateMatch.get().end());
        }

        TimetableTokens.TimeRangeMatch slot = null;
        Optional<TimetableTokens.TimeRangeMatch> timeMatch = TimetableTokens.parseTimeRange(remainder);
        if (timeMatch.isPresent()) {
            slot = timeMatch.get();
            remainder = cut(remainder, timeMatch.get().startIndex(), timeMatch.get().endIndex());
        }

        String mode = null;
        Optional<TimetableTokens.ModeMatch> modeMatch = TimetableTokens.findTrailingMode(remainder);
        if (modeMatch.isPresent()) {
            mode = modeMatch.get().mode();
            remainder = cut(remainder, modeMatch.get().start(), modeMatch.get().end());
        }

        List<String> codes = findCourseCodes(remainder);
        remainder = TimetableTokens.normalise(stripCourseCodes(remainder));

        Split split = splitNameAndVenue(remainder.isBlank() ? List.of() : List.of(remainder));
        return new Row(codes, date, slot, split.name(), split.venue(), mode);
    }

    /**
     * Decides which of the leftover text cells is the course title and which is
     * the room. With two or more, the last one is the room; with a single cell
     * the shape of the text decides.
     */
    private Split splitNameAndVenue(List<String> leftovers) {
        List<String> cleaned = leftovers.stream()
                .map(this::trimSeparators)
                .filter(s -> !s.isBlank())
                .toList();

        if (cleaned.isEmpty()) {
            return new Split(null, null);
        }
        if (cleaned.size() == 1) {
            String only = cleaned.getFirst();
            return looksLikeVenue(only) ? new Split(null, only) : new Split(only, null);
        }
        String venue = cleaned.getLast();
        String name = String.join(" ", cleaned.subList(0, cleaned.size() - 1));
        return new Split(name, venue);
    }

    private boolean looksLikeVenue(String text) {
        if (VENUE_HINT.matcher(text).find()) {
            return true;
        }
        return text.length() <= 20 && VENUE_SHAPE.matcher(text.toUpperCase(Locale.ROOT)).matches();
    }

    private List<String> findCourseCodes(String text) {
        LinkedHashSet<String> found = new LinkedHashSet<>();
        Matcher matcher = TimetableTokens.COURSE_CODE.matcher(text.toUpperCase(Locale.ROOT));
        while (matcher.find()) {
            found.add(matcher.group(1) + " " + matcher.group(2));
        }
        return List.copyOf(found);
    }

    private String stripCourseCodes(String text) {
        return TimetableTokens.normalise(
                TimetableTokens.COURSE_CODE.matcher(text).replaceAll(" "));
    }

    private String trimSeparators(String text) {
        return text.replaceAll("^[\\s,;:|/-]+", "").replaceAll("[\\s,;:|/-]+$", "").trim();
    }

    private String cut(String text, int start, int end) {
        return TimetableTokens.normalise(text.substring(0, start) + " " + text.substring(end));
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }

    /** Preserves order while dropping rows the PDF repeated verbatim. */
    private static List<ExamEntry> dedupe(List<ExamEntry> entries) {
        return List.copyOf(new LinkedHashSet<>(entries));
    }

    private record Row(List<String> courseCodes, LocalDate date,
                       TimetableTokens.TimeRangeMatch slot, String courseName,
                       String venue, String mode) {
    }

    private record Split(String name, String venue) {
    }
}
