package com.richmond.examscheduler.parser;

import com.richmond.examscheduler.domain.ExamEntry;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;

/**
 * The layout the University of Ghana publishes its final examinations timetable in.
 *
 * <p>A repeated date heading delimits <em>session blocks</em>: the same date
 * appears once for each sitting time of that day, and the courses beneath it all
 * sit at that time. The time itself is a merged cell in the source spreadsheet,
 * so text extraction drops it wherever it happened to align vertically — on its
 * own line, or glued to the front of whichever course row sat level with it.
 * Neither position means anything, so the block is read twice: once to find its
 * single time, then again for the rows.
 *
 * <p>A row ends with the per-campus enrolment figures and then the mode of
 * examination, which is what makes it recognisable:
 *
 * <pre>
 *   DCIT204 DATA STRUCTURES &amp; ALGORITHM I 0 0 251 0 ONLINE/ONSITE USING SAKAI
 *   └ code ┘└──────── title ─────────────┘└ counts ┘└─────── mode ─────────┘
 * </pre>
 *
 * <p>Long titles wrap, and so does the code cell of a combined paper. The
 * fragments arrive as separate lines around the row that carries the figures:
 *
 * <pre>
 *   CURRICULUM STUDIES IN CONSUMER SCIENCE/CURRICULUM STUDIES IN     ← title, line 1
 *   EDCO204/TECS204/                                                 ← codes, line 1
 *   COMPUTER SCIENCE/CURRICULUM STUD. IN INFORM. &amp; COMM. TECH.- 0 0 156 0 ONLINE/…
 *   TEIT204/EDSC204                                                  ← codes, line 2
 *   ICT/CURRICULUM STUDIES IN SCIENCE                                ← title, line 3
 * </pre>
 *
 * <p>There is no venue column. The four numeric columns are enrolment counts per
 * campus, not rooms — UG allocates venues separately, which is why its own
 * student export shows most of them as "Pending".
 */
final class SessionBlockLayout implements TimetableLayout {

    /** Page furniture, including the header row broken across five lines. */
    private static final List<String> FURNITURE = List.of(
            "university of ghana",
            "final examinations timetable",
            "coll of",
            "accra city main campus:",
            "campus full-time",
            "sciences");

    @Override
    public String name() {
        return "UG session blocks";
    }

    /**
     * Recognised by two things together: a date heading standing on its own line,
     * and rows that end in enrolment figures followed by a mode. Neither alone is
     * enough — plenty of timetables have date headings — but a row ending in four
     * bare integers and then capitalised prose is particular to this shape.
     * <p>
     * Deliberately not a volume threshold. The real document has 1093 such rows,
     * but a single-day extract is still this layout and must still parse.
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
            } else if (TimetableTokens.ENROLMENT_TAIL.matcher(line).matches()) {
                rows++;
            }
        }
        return dated && rows > 0 ? rows + 1 : 0;
    }

    @Override
    public ParseResult parse(List<String> lines) {
        List<ExamEntry> entries = new ArrayList<>();
        List<String> skipped = new ArrayList<>();

        List<Block> blocks = splitIntoBlocks(lines, skipped);
        for (Block block : blocks) {
            LocalTime time = block.findTime();
            for (Row row : block.readRows(skipped)) {
                for (String code : row.codes()) {
                    entries.add(new ExamEntry(
                            code, row.title(), block.date(), time, null, null, row.mode()));
                }
            }
        }
        return new ParseResult(dedupe(entries), skipped, lines.size());
    }

    /**
     * Cuts the document at every date heading. Anything before the first heading
     * is a cover or a page header and has nothing to hang an exam on.
     */
    private List<Block> splitIntoBlocks(List<String> lines, List<String> skipped) {
        List<Block> blocks = new ArrayList<>();
        Block current = null;

        for (String raw : lines) {
            String line = TimetableTokens.normalise(raw);
            if (line.isEmpty()) {
                continue;
            }
            if (TimetableTokens.isDateHeading(line)) {
                current = new Block(TimetableTokens.findDate(line).orElseThrow().date());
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
        return FURNITURE.contains(lower) || lower.startsWith("time course code");
    }

    /** One sitting time's worth of courses on a given day. */
    private record Block(LocalDate date, List<String> lines) {

        Block(LocalDate date) {
            this(date, new ArrayList<>());
        }

        /**
         * The block's one sitting time, wherever in the block it landed.
         */
        LocalTime findTime() {
            for (String line : lines) {
                Optional<LocalTime> found = TimetableTokens.leadingTime(line);
                if (found.isPresent()) {
                    return found.get();
                }
            }
            return null;
        }

        /**
         * The rows of the block, with wrapped fragments folded back into the row
         * they belong to.
         */
        List<Row> readRows(List<String> skipped) {
            List<Row> rows = new ArrayList<>();
            List<Fragment> pending = new ArrayList<>();

            for (int index = 0; index < lines.size(); index++) {
                String original = lines.get(index);
                if (TimetableTokens.TIME_ONLY.matcher(original).matches()) {
                    continue;
                }
                String line = TimetableTokens.stripLeadingTime(original);
                if (line.isEmpty() || isFurniture(line)) {
                    continue;
                }

                Matcher tail = TimetableTokens.ENROLMENT_TAIL.matcher(line);
                if (!tail.matches()) {
                    pending.add(new Fragment(index, line));
                    continue;
                }

                Row row = new Row(tail.group(2).trim());
                row.add(index, tail.group(1).trim());
                attach(pending, rows.isEmpty() ? null : rows.getLast(), row);
                rows.add(row);
            }

            if (!pending.isEmpty()) {
                if (rows.isEmpty()) {
                    pending.forEach(fragment -> skipped.add(fragment.text()));
                } else {
                    pending.forEach(fragment -> rows.getLast().add(fragment.index(), fragment.text()));
                }
            }

            List<Row> complete = new ArrayList<>();
            for (Row row : rows) {
                // A row still missing its code or its title after everything was
                // folded in is reported rather than guessed at.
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
         * <p>A wrapped cell is centred on the line carrying the enrolment figures,
         * so fragments sit both above and below it. Between two rows the run is
         * claimed by whichever of them is still missing a code or a title; when
         * both are complete the run is the tail of the earlier one.
         */
        private void attach(List<Fragment> pending, Row previous, Row next) {
            if (pending.isEmpty()) {
                return;
            }
            Row target;
            if (previous != null && !previous.isComplete()) {
                target = previous;
            } else if (!next.isComplete()) {
                target = next;
            } else {
                target = previous != null ? previous : next;
            }
            pending.forEach(fragment -> target.add(fragment.index(), fragment.text()));
            pending.clear();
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
        private final List<Fragment> codeParts = new ArrayList<>();
        private final List<Fragment> titleParts = new ArrayList<>();

        Row(String mode) {
            this.mode = mode;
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
            return !codeParts.isEmpty() && !titleParts.isEmpty();
        }

        List<String> codes() {
            return TimetableTokens.codesIn(join(codeParts));
        }

        String title() {
            return join(titleParts);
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
         * at a hyphen or a slash is continued without a space, because that is
         * where the source broke it.
         */
        private static String join(List<Fragment> parts) {
            StringBuilder out = new StringBuilder();
            parts.stream().sorted(Comparator.comparingInt(Fragment::index)).forEach(part -> {
                if (out.isEmpty()) {
                    out.append(part.text());
                } else if (out.charAt(out.length() - 1) == '-' || out.charAt(out.length() - 1) == '/') {
                    out.append(part.text());
                } else {
                    out.append(' ').append(part.text());
                }
            });
            return out.toString();
        }
    }

    private static List<ExamEntry> dedupe(List<ExamEntry> entries) {
        return List.copyOf(new LinkedHashSet<>(entries));
    }
}
