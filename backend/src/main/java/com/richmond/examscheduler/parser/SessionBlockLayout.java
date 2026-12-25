package com.richmond.examscheduler.parser;

import com.richmond.examscheduler.domain.ExamEntry;
import com.richmond.examscheduler.parser.TimetableTokens.HeadingDate;
import com.richmond.examscheduler.parser.TimetableTokens.RowTail;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The layout the University of Ghana publishes its final examinations timetable in.
 *
 * <p>A repeated date heading delimits <em>session blocks</em>: the same date
 * appears once for each sitting time of that day, and the courses beneath it all
 * sit at that time. The time itself is a merged cell in the source spreadsheet,
 * centred on the block, so text extraction drops it halfway down: on its own
 * line, or glued to the front of whichever course row sat level with it.
 *
 * <p>Two editions of it are read, and they differ in how a row ends and in how
 * its cells are aligned. The 2025/26 second semester ends each row with four
 * per-campus enrolment figures and then the mode, and centres its cells:
 *
 * <pre>
 *   DCIT204 DATA STRUCTURES &amp; ALGORITHM I 0 0 251 0 ONLINE/ONSITE USING SAKAI
 *   └ code ┘└──────── title ─────────────┘└ counts ┘└─────── mode ─────────┘
 * </pre>
 *
 * <p>so a long title wraps both above and below the line carrying the figures:
 *
 * <pre>
 *   CURRICULUM STUDIES IN CONSUMER SCIENCE/CURRICULUM STUDIES IN     ← title, line 1
 *   EDCO204/TECS204/                                                 ← codes, line 1
 *   COMPUTER SCIENCE/CURRICULUM STUD. IN INFORM. &amp; COMM. TECH.- 0 0 156 0 ONLINE/…
 *   TEIT204/EDSC204                                                  ← codes, line 2
 *   ICT/CURRICULUM STUDIES IN SCIENCE                                ← title, line 3
 * </pre>
 *
 * <p>The 2026/27 first semester has two figure columns, nearly always empty, and
 * spells the mode out in one of a few ways. Its cells sit on the bottom of the
 * row, so a wrapped title or mode is entirely above the line that ends the row:
 *
 * <pre>
 *   INTRO. TO AFRICAN STUDIES - AFRICAN ART, ITS                     ← title, line 1
 *   UGRC221 PHILOSOPHY AND CRITICISM Onsite/Online using Sakai
 *   Onsite/Physical using Answer                                     ← mode, line 1
 *   ENGL313 PRACTICE IN CRITICISM Booklet
 * </pre>
 *
 * <p>There is no venue column in either. The figures are enrolment counts per
 * campus, not rooms: UG allocates venues separately, which is why its own
 * student export shows most of them as "Pending".
 */
final class SessionBlockLayout implements TimetableLayout {

    /** Where the wrapped lines of a cell sit relative to the line that ends its row. */
    private enum Alignment {
        /** Above and below it. */
        CENTRED,
        /** Above it only. */
        BOTTOM
    }

    /** Page furniture, including the 2025/26 header row broken across five lines. */
    private static final List<String> FURNITURE = List.of(
            "university of ghana",
            "coll of",
            "accra city main campus:",
            "campus full-time",
            "sciences",
            "main/");

    /** Titles, subtitles and footers: any line naming the timetable, its levels, or its page. */
    private static final Pattern FURNITURE_LINE = Pattern.compile(
            "(?i).*\\bexam(?:ination)?s?\\s+timetable\\b.*|^\\(levels?\\b.*\\)$|.*\\bpage\\s+\\d+\\s+of\\s+\\d+$");

    /** UG's 2025/26 second semester: four campus figures then the mode, cells centred. */
    static SessionBlockLayout campusFigures() {
        return new SessionBlockLayout("UG session blocks, four campus figures",
                TimetableTokens::campusFiguresTail, UnaryOperator.identity(), Alignment.CENTRED);
    }

    /** UG's 2026/27 first semester: the mode spelled out, cells on the bottom of the row. */
    static SessionBlockLayout spelledModes() {
        return new SessionBlockLayout("UG session blocks, spelled-out modes",
                TimetableTokens::spelledModeTail, TimetableTokens::withoutWrappedModeStart,
                Alignment.BOTTOM);
    }

    private final String name;
    /** Reads the end of a row off a line, or says the line is not one. */
    private final Function<String, Optional<RowTail>> rowEnd;
    /** Takes off a line whatever is neither course nor row end, such as half a wrapped mode. */
    private final UnaryOperator<String> clean;
    private final Alignment alignment;

    private SessionBlockLayout(String name, Function<String, Optional<RowTail>> rowEnd,
                               UnaryOperator<String> clean, Alignment alignment) {
        this.name = name;
        this.rowEnd = rowEnd;
        this.clean = clean;
        this.alignment = alignment;
    }

    @Override
    public String name() {
        return name;
    }

    /**
     * Recognised by two things together: a date heading, and rows that end the
     * way this edition ends them. Neither alone is enough — plenty of timetables
     * have date headings — and the two editions' row ends exclude each other: a
     * row with four figures before its mode is not a row with at most two. Only
     * an ending particular to UG counts: "Take home" is read as a mode, but it
     * could end a row in anybody's timetable.
     * <p>
     * Deliberately not a volume threshold. A single-day extract is still this
     * layout and must still parse.
     */
    @Override
    public int confidence(List<String> lines) {
        int rows = 0;
        boolean dated = false;
        for (String raw : lines) {
            String line = TimetableTokens.normalise(raw);
            if (line.isEmpty()) {
                continue;
            }
            if (TimetableTokens.isDateHeading(line)) {
                dated = true;
            } else if (rowEnd.apply(TimetableTokens.stripLeadingTime(line))
                    .filter(RowTail::telling).isPresent()) {
                rows++;
            }
        }
        return dated && rows > 0 ? rows + 1 : 0;
    }

    @Override
    public ParseResult parse(List<String> lines) {
        List<ExamEntry> entries = new ArrayList<>();
        List<String> skipped = new ArrayList<>();
        Set<String> corrections = new LinkedHashSet<>();

        for (Block block : splitIntoBlocks(lines, skipped, corrections)) {
            List<Row> rows = block.readRows(skipped);
            Sessions sessions = block.sessions(corrections);
            for (Row row : rows) {
                LocalTime time = sessions.timeAt(row.position());
                for (String code : row.codes()) {
                    entries.add(new ExamEntry(
                            code, row.title(), block.date(), time, null, null, row.mode()));
                }
            }
        }
        return new ParseResult(dedupe(entries), skipped, lines.size(), List.copyOf(corrections));
    }

    /**
     * Cuts the document at every date heading. Anything before the first heading
     * is a cover or a page header and has nothing to hang an exam on.
     */
    private List<Block> splitIntoBlocks(List<String> lines, List<String> skipped,
                                        Set<String> corrections) {
        List<Block> blocks = new ArrayList<>();
        Block current = null;

        for (String raw : lines) {
            String line = TimetableTokens.normalise(raw);
            if (line.isEmpty()) {
                continue;
            }
            if (TimetableTokens.isDateHeading(line)) {
                HeadingDate heading = TimetableTokens.headingDate(line).orElseThrow();
                if (heading.corrected()) {
                    corrections.add("%s read as %s: that is the year in which it falls on the weekday printed"
                            .formatted(heading.printed(), heading.date()));
                }
                current = new Block(heading.date());
                blocks.add(current);
                continue;
            }
            if (current == null) {
                if (!isFurniture(line)) {
                    skipped.add(line);
                }
                continue;
            }
            current.lines().add(line);
        }
        return blocks;
    }

    private static boolean isFurniture(String line) {
        String lower = line.toLowerCase(Locale.ROOT).trim();
        return FURNITURE.contains(lower) || lower.startsWith("time course code")
                || FURNITURE_LINE.matcher(line).matches();
    }

    /**
     * Where a sitting time was printed in its block. Positions count the block's
     * lines of course text, so they say how far down the block the time sat.
     *
     * @param glued whether the time shared its line with a row, rather than
     *              falling between two
     */
    private record Marker(int position, boolean glued, LocalTime time) {
    }

    /** One date heading's worth of courses, normally a single sitting time. */
    private final class Block {
        private final LocalDate date;
        private final List<String> lines = new ArrayList<>();
        private final List<Marker> markers = new ArrayList<>();

        Block(LocalDate date) {
            this.date = date;
        }

        LocalDate date() {
            return date;
        }

        List<String> lines() {
            return lines;
        }

        /**
         * The rows of the block, with wrapped fragments folded back into the row
         * they belong to, noting on the way where each sitting time was printed.
         */
        List<Row> readRows(List<String> skipped) {
            List<Row> rows = new ArrayList<>();
            List<Fragment> pending = new ArrayList<>();
            markers.clear();
            int position = 0;

            for (int index = 0; index < lines.size(); index++) {
                String original = lines.get(index);
                if (isFurniture(original)) {
                    continue;
                }
                if (TimetableTokens.TIME_ONLY.matcher(original).matches()) {
                    markers.add(new Marker(position,
                            false, TimetableTokens.leadingTime(original).orElseThrow()));
                    continue;
                }
                int here = position++;
                Optional<LocalTime> glued = TimetableTokens.leadingTime(original);
                glued.ifPresent(time -> markers.add(new Marker(here, true, time)));

                String line = clean.apply(TimetableTokens.stripLeadingTime(original));
                if (line.isEmpty() || isFurniture(line)) {
                    continue;
                }

                Optional<RowTail> tail = rowEnd.apply(line);
                if (tail.isEmpty()) {
                    pending.add(new Fragment(index, line));
                    continue;
                }

                Row row = new Row(tail.get().mode(), here, alignment == Alignment.CENTRED);
                row.add(index, tail.get().lead());
                attach(pending, rows.isEmpty() ? null : rows.getLast(), row);
                rows.add(row);
            }

            if (!pending.isEmpty()) {
                // Bottom-aligned cells put nothing of a row below it, so what is
                // left after the last row is not part of one.
                if (rows.isEmpty() || alignment == Alignment.BOTTOM) {
                    pending.forEach(fragment -> skipped.add(fragment.text()));
                } else {
                    pending.forEach(fragment -> rows.getLast().add(fragment.index(), fragment.text()));
                }
            }

            List<Row> complete = new ArrayList<>();
            for (Row row : rows) {
                // A row still missing what it needs after everything was folded
                // in is reported rather than guessed at.
                if (row.isComplete()) {
                    complete.add(row);
                } else {
                    skipped.add(row.describe());
                }
            }
            return complete;
        }

        /**
         * Decides which row a run of wrapped fragments belongs to.
         *
         * <p>With bottom-aligned cells it is always the row below. With centred
         * ones, fragments sit both above and below the line that ends a row, so a
         * run between two rows is claimed by whichever of them is still missing a
         * code or a title; when both are complete it is the tail of the earlier one.
         */
        private void attach(List<Fragment> pending, Row previous, Row next) {
            if (pending.isEmpty()) {
                return;
            }
            Row target;
            if (alignment == Alignment.BOTTOM) {
                target = next;
            } else if (previous != null && !previous.isComplete()) {
                target = previous;
            } else if (!next.isComplete()) {
                target = next;
            } else {
                target = previous != null ? previous : next;
            }
            pending.forEach(fragment -> target.add(fragment.index(), fragment.text()));
            pending.clear();
        }

        /**
         * Which sitting time each part of the block is at. Call after
         * {@link #readRows}, which finds the times.
         *
         * <p>Usually a block has one time and every row sits at it. The first day
         * of UG's 2026/27 first semester has three under one heading, though. Each
         * time is centred on its own sitting, so a sitting reaches as far below
         * its time as it started above it, and the next one starts there.
         */
        Sessions sessions(Set<String> corrections) {
            List<LocalTime> times = new ArrayList<>();
            for (Marker marker : markers) {
                LocalTime time = TimetableTokens.plausibleStart(marker.time());
                if (!time.equals(marker.time())) {
                    corrections.add("%s at %s read as %s: no paper starts at night"
                            .formatted(date, marker.time(), time));
                }
                times.add(time);
            }

            List<Integer> ends = new ArrayList<>();
            int start = 0;
            for (int k = 0; k < markers.size() - 1; k++) {
                Marker marker = markers.get(k);
                int above = marker.position() - start;
                int end = marker.position() + above + (marker.glued() ? 1 : 0);
                // The sitting keeps its own time's line, and leaves the next its.
                int floor = marker.position() + (marker.glued() ? 1 : 0);
                end = Math.min(Math.max(end, floor), markers.get(k + 1).position());
                ends.add(end);
                start = end;
            }
            return new Sessions(times, ends);
        }
    }

    /**
     * The sitting times of a block, and the position each but the last one ends at.
     */
    private record Sessions(List<LocalTime> times, List<Integer> ends) {

        LocalTime timeAt(int position) {
            if (times.isEmpty()) {
                return null;
            }
            for (int k = 0; k < ends.size(); k++) {
                if (position < ends.get(k)) {
                    return times.get(k);
                }
            }
            return times.getLast();
        }
    }

    /** A wrapped line waiting to be folded into a row, and where it came from. */
    private record Fragment(int index, String text) {
    }

    /**
     * One examination row under construction, gathering codes and title text as
     * the wrapped lines arrive.
     */
    private static final class Row {
        private final String mode;
        /** The position, within its block, of the line that ended the row. */
        private final int position;
        /**
         * Whether a row without a title is incomplete rather than untitled. With
         * centred cells a missing title is a fragment that went to the wrong row.
         * With bottom-aligned cells everything above a row is its own, so a row
         * with nothing above it has an empty title cell: EDSS101 in 2026/27.
         */
        private final boolean titleRequired;
        private final List<Fragment> codeParts = new ArrayList<>();
        private final List<Fragment> titleParts = new ArrayList<>();

        Row(String mode, int position, boolean titleRequired) {
            this.mode = mode;
            this.position = position;
            this.titleRequired = titleRequired;
        }

        /**
         * Splits a fragment into its leading codes and the title text after them.
         * <p>
         * The line index travels with the text because fragments do not arrive in
         * reading order: a row's wrapped first line is seen before the line
         * carrying the figures, but belongs in front of it.
         */
        void add(int index, String text) {
            if (text.isBlank()) {
                return;
            }
            String remainder = text.trim();
            Matcher codes = TimetableTokens.LEADING_CODES.matcher(remainder);
            if (codes.find() && !codes.group(1).isBlank()) {
                codeParts.add(new Fragment(index, codes.group(1).trim()));
                remainder = remainder.substring(codes.end()).trim();
            }
            if (!remainder.isEmpty()) {
                titleParts.add(new Fragment(index, remainder));
            }
        }

        boolean isComplete() {
            return !codeParts.isEmpty() && (!titleRequired || !titleParts.isEmpty());
        }

        int position() {
            return position;
        }

        List<String> codes() {
            return TimetableTokens.codesIn(join(codeParts));
        }

        /** The title, or null when the cell was empty. */
        String title() {
            return titleParts.isEmpty() ? null : join(titleParts);
        }

        String mode() {
            return mode;
        }

        /** What this row had, for the unplaced report. */
        String describe() {
            return "%s %s [%s]".formatted(join(codeParts), join(titleParts), mode);
        }

        /**
         * Rejoins a wrapped cell in the order the source had it. A fragment broken
         * at a slash, or at a hyphen inside a word ({@code TECH.-} then
         * {@code ICT}), is continued without a space, because that is where the
         * source broke it. A dash with a space before it ({@code ACADEMIC WRITING
         * I -}) separates words, so a space follows it too.
         */
        private static String join(List<Fragment> parts) {
            StringBuilder out = new StringBuilder();
            parts.stream().sorted(Comparator.comparingInt(Fragment::index)).forEach(part -> {
                int last = out.length() - 1;
                boolean brokenInsideWord = last > 0
                        && (out.charAt(last) == '/'
                        || (out.charAt(last) == '-' && out.charAt(last - 1) != ' '));
                if (!out.isEmpty() && !brokenInsideWord) {
                    out.append(' ');
                }
                out.append(part.text());
            });
            return out.toString();
        }
    }

    private static List<ExamEntry> dedupe(List<ExamEntry> entries) {
        return List.copyOf(new LinkedHashSet<>(entries));
    }
}
