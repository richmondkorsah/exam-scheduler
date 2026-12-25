package com.richmond.examscheduler.parser;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Every pattern the timetable parser recognises, in one place.
 * <p>
 * This is the file to tune when a new master timetable lays its rows out
 * differently -- {@link PdfTimetableParser} itself should not need to change.
 */
public final class TimetableTokens {

    private TimetableTokens() {
    }

    /** e.g. {@code DCIT 204}, {@code UGRC110}, {@code MATH 122A}. */
    public static final Pattern COURSE_CODE = Pattern.compile(
            "\\b([A-Z]{3,5})[\\s-]?(\\d{3}[A-Z]?)\\b");

    /** e.g. {@code 12/12/2026}, {@code 12-12-2026}, {@code 12.12.26} (day first). */
    public static final Pattern NUMERIC_DATE = Pattern.compile(
            "\\b(\\d{1,2})[/.-](\\d{1,2})[/.-](\\d{2,4})\\b");

    /** e.g. {@code 2026-12-12}. */
    public static final Pattern ISO_DATE = Pattern.compile(
            "\\b(\\d{4})-(\\d{1,2})-(\\d{1,2})\\b");

    private static final String MONTHS =
            "JAN|FEB|MAR|APR|MAY|JUN|JUL|AUG|SEP|OCT|NOV|DEC";

    /** e.g. {@code 12TH DECEMBER, 2026}. */
    public static final Pattern DAY_MONTH_YEAR = Pattern.compile(
            "\\b(\\d{1,2})(?:ST|ND|RD|TH)?\\s+(" + MONTHS + ")[A-Z]*\\.?,?\\s+(\\d{4})\\b",
            Pattern.CASE_INSENSITIVE);

    /** e.g. {@code DECEMBER 12, 2026}. */
    public static final Pattern MONTH_DAY_YEAR = Pattern.compile(
            "\\b(" + MONTHS + ")[A-Z]*\\.?\\s+(\\d{1,2})(?:ST|ND|RD|TH)?,?\\s+(\\d{4})\\b",
            Pattern.CASE_INSENSITIVE);

    /**
     * A start-end pair such as {@code 9:00AM-11:00AM}, {@code 07:30 - 09:30}
     * or {@code 3 - 5 PM}. Deliberately loose; {@link #parseTimeRange} rejects
     * the false positives (a bare {@code 204 - 12} is not a time).
     */
    public static final Pattern TIME_RANGE = Pattern.compile(
            "\\b(\\d{1,2})(?:[:.](\\d{2}))?\\s*(AM|PM|A\\.M\\.|P\\.M\\.)?"
                    + "\\s*(?:-|TO|UNTIL)\\s*"
                    + "(\\d{1,2})(?:[:.](\\d{2}))?\\s*(AM|PM|A\\.M\\.|P\\.M\\.)?",
            Pattern.CASE_INSENSITIVE);

    /**
     * A weekday-led date heading standing alone on its line, e.g.
     * {@code SATURDAY, AUGUST 29, 2026}. In the UG layout this both names the day
     * and delimits a session block: the same date repeats for each sitting time.
     */
    public static final Pattern DATE_HEADING = Pattern.compile(
            "^(MON|TUE|TUES|WED|WEDNES|THU|THUR|THURS|FRI|SAT|SATUR|SUN)DAY,?\\s+.+$",
            Pattern.CASE_INSENSITIVE);

    /** A single clock time at the start of a line, e.g. {@code 7:30AM}. */
    public static final Pattern LEADING_TIME = Pattern.compile(
            "^\\s*(\\d{1,2}):(\\d{2})\\s*(AM|PM)\\b\\s*",
            Pattern.CASE_INSENSITIVE);

    /** A line that is a clock time and nothing else. */
    public static final Pattern TIME_ONLY = Pattern.compile(
            "^\\s*\\d{1,2}:(\\d{2})\\s*(AM|PM)\\s*$",
            Pattern.CASE_INSENSITIVE);

    /**
     * How many enrolment columns sit between the course title and the mode.
     * UG's timetable carries one per campus -- Accra City, College of Health
     * Sciences, Main Campus full-time, and Manual.
     * <p>
     * The count has to be exact rather than "one or more". A title ending in a
     * number ("MACHINE LEARNING 1") would otherwise have that number swallowed as
     * the first enrolment figure, silently truncating the title.
     */
    private static final int ENROLMENT_COLUMNS = 4;

    /**
     * A complete row: everything up to the enrolment figures is the course, and
     * everything after them is the mode of examination.
     * <p>
     * The leading group is allowed to be empty -- when a row's title wraps over
     * three lines, the middle line can be nothing but the figures and the mode.
     */
    public static final Pattern ENROLMENT_TAIL = Pattern.compile(
            "^(.*?)\\s*" + ("(?:\\d+)\\s+".repeat(ENROLMENT_COLUMNS - 1)) + "(?:\\d+)"
                    + "\\s+([A-Z][A-Z0-9 /.'&,()-]*)$");

    /**
     * How a paper is sat, for timetables that spell it out in a word rather than
     * positioning it after enrolment figures. Matched as a whole cell so that a
     * course called "Practical Chemistry" is not read as a practical.
     * <p>
     * {@link #ENROLMENT_TAIL} needs none of this — there the mode is whatever
     * follows the figures, whatever it says.
     */
    private static final String MODES =
            "written|online|in[\\s-]?person|physical|on[\\s-]?campus|remote|virtual|"
                    + "hybrid|blended|take[\\s-]?home|practical|oral|viva|"
                    + "open[\\s-]?book|closed[\\s-]?book|proctored|e[\\s-]?exam";

    /** A cell that is nothing but a mode, e.g. {@code ONLINE}, {@code In-Person}. */
    public static final Pattern MODE_CELL = Pattern.compile(
            "^(" + MODES + ")(\\s+(exam|examination|mode|paper))?$", Pattern.CASE_INSENSITIVE);

    /** The same, at the end of a row whose columns did not survive extraction. */
    public static final Pattern TRAILING_MODE = Pattern.compile(
            "\\b(" + MODES + ")(\\s+(exam|examination))?\\s*$", Pattern.CASE_INSENSITIVE);

    /**
     * The number of a code with its optional letter, as in {@code MATH122A}. The
     * letter is not taken when another follows it, because then it is the first
     * letter of a title the code ran into: {@code CLAS101/111CIVILISATIONS}.
     */
    private static final String CODE_NUMBER = "\\d{3}(?:[A-Z](?![A-Z]))?(?![0-9])";

    /**
     * A code in a code cell, or the number of one whose letters were left out
     * because they repeat: the {@code 417} of {@code HIST435/417}.
     */
    private static final Pattern CODE_OR_NUMBER = Pattern.compile(
            "(?<![A-Z0-9])([A-Z]{3,5})?(" + CODE_NUMBER + ")");

    /**
     * One or more codes at the head of a line. A trailing slash is kept: the code
     * cell wraps mid-list as {@code EDCO204/TECS204/} then {@code TEIT204/EDSC204}.
     * After a slash the letters may be missing, as in {@code HIST435/417}. A code
     * in brackets is matched so that it is not read as title, but it points at
     * another row rather than naming this one; see {@link #codesIn}.
     */
    public static final Pattern LEADING_CODES = Pattern.compile(
            "^\\s*(\\(?[A-Z]{3,5}" + CODE_NUMBER + "\\)?"
                    + "(?:\\s*/\\s*(?:\\(?(?:[A-Z]{3,5})?" + CODE_NUMBER + "\\)?)?)*)\\s*");

    /**
     * The ways a timetable that spells its mode out writes it, each against the
     * wording the CSV carries. They are matched with spaces removed and case
     * folded, because the source's own spelling wanders: UG's 2026/27 first
     * semester has "Onsite/Phyiscal with Anwer Booklet", "Onsite Physical with
     * answer booklets" and "Onsite/Online uisng Sakai" for the same two modes.
     */
    private static final List<ModeSpelling> MODE_SPELLINGS = List.of(
            new ModeSpelling("Onsite/Physical with Answer Booklet",
                    "(?:on-?site/?)?ph[a-z]{3,5}cal(?:with|using)an[a-z]{2,4}rbooklets?", true),
            new ModeSpelling("Onsite/Online using Sakai",
                    "(?:on-?site/?online|online/?on-?site|online)u[a-z]{3}gsakai", true),
            new ModeSpelling("Offsite/Online using Sakai", "off-?site/?onlineu[a-z]{3}gsakai", true),
            new ModeSpelling("Contact department", "contactdepartment", false),
            new ModeSpelling("Take home", "takehome", false),
            new ModeSpelling("Onsite practical", "on-?sitepractical", false));

    /** The physical mode, when it wrapped and only its last word ends the row. */
    private static final Pattern WRAPPED_MODE_END = Pattern.compile(
            "\\s+booklets?\\s*$", Pattern.CASE_INSENSITIVE);

    /** The first half of that wrapped mode, on the line above the row. */
    private static final Pattern WRAPPED_MODE_START = Pattern.compile(
            "(?:on-?site/?)?ph[a-z]{3,5}cal(?:with|using)an[a-z]{2,4}r$");

    /** The mode that {@link #WRAPPED_MODE_END} stands for. */
    private static final String PHYSICAL = MODE_SPELLINGS.getFirst().mode();

    /**
     * How many enrolment columns a timetable with spelled-out modes has: one for
     * the Main campus and College of Health Sciences together, one for Accra City.
     * They are usually empty.
     */
    private static final int SPELLED_MODE_FIGURES = 2;

    private static final Map<String, Integer> MONTH_NUMBERS = Map.ofEntries(
            Map.entry("JAN", 1), Map.entry("FEB", 2), Map.entry("MAR", 3),
            Map.entry("APR", 4), Map.entry("MAY", 5), Map.entry("JUN", 6),
            Map.entry("JUL", 7), Map.entry("AUG", 8), Map.entry("SEP", 9),
            Map.entry("OCT", 10), Map.entry("NOV", 11), Map.entry("DEC", 12));

    /**
     * Flattens the quirks of PDF text extraction: unicode dashes and spaces
     * become their ASCII equivalents, and runs of whitespace collapse to one space.
     */
    public static String normalise(String line) {
        return line.replaceAll("[\\u2010-\\u2015\\u2212]", "-")
                .replaceAll("[\\u00A0\\u2007\\u202F\\t]", " ")
                .replaceAll("\\s{2,}", " ")
                .trim();
    }

    /** Finds the first date on the line, in any supported notation. */
    public static Optional<DateMatch> findDate(String line) {
        Matcher iso = ISO_DATE.matcher(line);
        if (iso.find()) {
            return build(iso, Integer.parseInt(iso.group(1)),
                    Integer.parseInt(iso.group(2)), Integer.parseInt(iso.group(3)));
        }
        Matcher numeric = NUMERIC_DATE.matcher(line);
        if (numeric.find()) {
            return build(numeric, expandYear(Integer.parseInt(numeric.group(3))),
                    Integer.parseInt(numeric.group(2)), Integer.parseInt(numeric.group(1)));
        }
        Matcher dmy = DAY_MONTH_YEAR.matcher(line);
        if (dmy.find()) {
            return build(dmy, Integer.parseInt(dmy.group(3)),
                    monthNumber(dmy.group(2)), Integer.parseInt(dmy.group(1)));
        }
        Matcher mdy = MONTH_DAY_YEAR.matcher(line);
        if (mdy.find()) {
            return build(mdy, Integer.parseInt(mdy.group(3)),
                    monthNumber(mdy.group(1)), Integer.parseInt(mdy.group(2)));
        }
        return Optional.empty();
    }

    private static Optional<DateMatch> build(Matcher m, int year, int month, int day) {
        try {
            return Optional.of(new DateMatch(LocalDate.of(year, month, day), m.start(), m.end()));
        } catch (java.time.DateTimeException e) {
            return Optional.empty();
        }
    }

    private static int monthNumber(String token) {
        return MONTH_NUMBERS.get(token.substring(0, 3).toUpperCase(Locale.ROOT));
    }

    private static int expandYear(int year) {
        return year >= 100 ? year : 2000 + year;
    }

    /** Finds the first start-end time pair on the line. */
    public static Optional<TimeRangeMatch> parseTimeRange(String line) {
        Matcher m = TIME_RANGE.matcher(line);
        while (m.find()) {
            String startMeridiem = m.group(3);
            String endMeridiem = m.group(6);
            String startMinute = m.group(2);
            String endMinute = m.group(5);

            // Guard against plain number pairs: a real time carries either a
            // meridiem or minutes on both halves.
            boolean looksLikeTime = startMeridiem != null || endMeridiem != null
                    || (startMinute != null && endMinute != null);
            if (!looksLikeTime) {
                continue;
            }

            Optional<LocalTime> start = toTime(m.group(1), startMinute, startMeridiem, endMeridiem);
            Optional<LocalTime> end = toTime(m.group(4), endMinute, endMeridiem, startMeridiem);
            if (start.isPresent() && end.isPresent()) {
                return Optional.of(new TimeRangeMatch(
                        start.get(), adjustEnd(start.get(), end.get(), endMeridiem),
                        m.start(), m.end()));
            }
        }
        return Optional.empty();
    }

    private static Optional<LocalTime> toTime(String hourText, String minuteText,
                                              String meridiem, String otherMeridiem) {
        int hour = Integer.parseInt(hourText);
        int minute = minuteText == null ? 0 : Integer.parseInt(minuteText);
        if (minute > 59) {
            return Optional.empty();
        }

        String effective = meridiem != null ? meridiem : otherMeridiem;
        if (effective != null) {
            boolean pm = effective.toUpperCase(Locale.ROOT).startsWith("P");
            if (hour == 12) {
                hour = pm ? 12 : 0;
            } else if (pm) {
                hour += 12;
            }
        } else if (hour >= 1 && hour <= 6) {
            // No meridiem anywhere: an exam at "1:30" is half past one in the
            // afternoon, never half past one in the morning.
            hour += 12;
        }

        return hour <= 23 ? Optional.of(LocalTime.of(hour, minute)) : Optional.empty();
    }

    /** An exam never ends before it starts; a missing PM on the end time is the usual cause. */
    private static LocalTime adjustEnd(LocalTime start, LocalTime end, String endMeridiem) {
        if (!end.isAfter(start) && endMeridiem == null && end.getHour() < 12) {
            return end.plusHours(12);
        }
        return end;
    }

    /** The mode of writing when a whole cell says nothing else. */
    public static Optional<String> modeCell(String cell) {
        String trimmed = cell.trim();
        return MODE_CELL.matcher(trimmed).matches() ? Optional.of(trimmed) : Optional.empty();
    }

    /**
     * A mode of writing sitting at the end of a line, for rows the PDF ran
     * together. Anchored to the end so it cannot swallow a word out of a title.
     */
    public static Optional<ModeMatch> findTrailingMode(String line) {
        Matcher m = TRAILING_MODE.matcher(line);
        if (!m.find()) {
            return Optional.empty();
        }
        return Optional.of(new ModeMatch(line.substring(m.start(), m.end()).trim(), m.start(), m.end()));
    }

    /** A mode together with where it sat on the line, so it can be cut out. */
    public record ModeMatch(String mode, int start, int end) {
    }

    /**
     * The course and the mode of a row in the layout with four campus figures,
     * or empty if the line does not end that way.
     */
    public static Optional<RowTail> campusFiguresTail(String line) {
        Matcher m = ENROLMENT_TAIL.matcher(line);
        return m.matches()
                ? Optional.of(new RowTail(m.group(1).trim(), m.group(2).trim(), true))
                : Optional.empty();
    }

    /**
     * The course and the mode of a row in a layout that spells its mode out:
     * the course, then at most a pair of enrolment figures, then a mode in one of
     * the {@link #MODE_SPELLINGS}. The mode comes back in its shipped wording.
     *
     * <p>Exactly two trailing numbers are figures; one is the end of the title
     * ("FRENCH 1", "AFRICA UP TO 1500"). Three or more means the row belongs to
     * the layout with four campus figures, and is left for that one.
     */
    public static Optional<RowTail> spelledModeTail(String line) {
        int start = -1;
        ModeSpelling matched = null;
        for (ModeSpelling spelling : MODE_SPELLINGS) {
            int found = squashedTailStart(line, spelling.pattern());
            if (found >= 0 && (start < 0 || found < start)) {
                start = found;
                matched = spelling;
            }
        }
        String mode = matched == null ? null : matched.mode();
        boolean telling = matched != null && matched.telling();
        if (start < 0) {
            Matcher wrapped = WRAPPED_MODE_END.matcher(line);
            if (!wrapped.find()) {
                return Optional.empty();
            }
            start = wrapped.start();
            mode = PHYSICAL;
        }

        String[] words = line.substring(0, start).trim().split(" ");
        int figures = 0;
        while (figures < words.length && words[words.length - 1 - figures].matches("\\d+")) {
            figures++;
        }
        if (figures > SPELLED_MODE_FIGURES) {
            return Optional.empty();
        }
        int keep = words.length - (figures == SPELLED_MODE_FIGURES ? figures : 0);
        String lead = String.join(" ", List.of(words).subList(0, keep)).trim();
        return Optional.of(new RowTail(lead, mode, telling));
    }

    /**
     * The line without the first half of a mode that wrapped onto the next line,
     * e.g. {@code Onsite/Physical using Answer} above a row ending in
     * {@code Booklet}. Whatever title text shared the line is kept.
     */
    public static String withoutWrappedModeStart(String line) {
        int start = squashedTailStart(line, WRAPPED_MODE_START);
        return start < 0 ? line : line.substring(0, start).trim();
    }

    /**
     * Where a match of {@code pattern}, run against the line with its spaces
     * removed and its case folded, begins in the line itself. The pattern has to
     * reach the end of the line and has to start at a word, so that the
     * {@code PHYSICAL} of a title is never read as the start of a mode.
     *
     * @return the index in {@code line}, or -1
     */
    private static int squashedTailStart(String line, Pattern pattern) {
        StringBuilder squashed = new StringBuilder(line.length());
        int[] origin = new int[line.length()];
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (!Character.isWhitespace(c)) {
                origin[squashed.length()] = i;
                squashed.append(Character.toLowerCase(c));
            }
        }
        Matcher m = pattern.matcher(squashed);
        int from = 0;
        while (from < squashed.length()) {
            m.region(from, squashed.length());
            if (!m.find() || m.end() != squashed.length()) {
                return -1;
            }
            int start = origin[m.start()];
            if (start == 0 || Character.isWhitespace(line.charAt(start - 1))
                    || line.charAt(start - 1) == '/') {
                return start;
            }
            from = m.start() + 1;
        }
        return -1;
    }

    /**
     * A wording of a mode, and the pattern it is recognised by.
     *
     * @param telling whether a row ending this way is evidence of the layout.
     *                UG's own phrases are; "Take home" could end a row anywhere.
     */
    private record ModeSpelling(String mode, Pattern pattern, boolean telling) {
        ModeSpelling(String mode, String squashed, boolean telling) {
            this(mode, Pattern.compile("(?:" + squashed + ")$"), telling);
        }
    }

    /**
     * What a row line holds besides its ending: the course text, and the mode it
     * ended with.
     *
     * @param telling whether the ending is particular enough to say which layout
     *                the document is in, rather than merely being readable by it
     */
    public record RowTail(String lead, String mode, boolean telling) {
    }

    /**
     * The date a weekday-led heading names, with the year put right when the
     * weekday shows it is wrong.
     *
     * <p>A timetable for exams that straddle New Year is typed in the old year
     * out of habit: UG's 2026/27 first semester heads twelve days of January and
     * February 2027 with 2026. Those days fall on other weekdays in 2026, and the
     * weekday printed with them is right for 2027. The year is the part that is
     * wrong, because it is the part that is the same on every heading, so the
     * year either side whose weekday matches is taken. When neither matches,
     * something else is wrong, and the date is left as printed.
     */
    public static Optional<HeadingDate> headingDate(String line) {
        Optional<DateMatch> found = findDate(line);
        if (found.isEmpty()) {
            return Optional.empty();
        }
        LocalDate printed = found.get().date();
        Optional<DayOfWeek> weekday = weekdayOf(line);
        if (weekday.isEmpty() || printed.getDayOfWeek() == weekday.get()) {
            return Optional.of(new HeadingDate(printed, printed));
        }
        for (int shift : new int[] {1, -1}) {
            LocalDate candidate = printed.plusYears(shift);
            if (candidate.getDayOfMonth() == printed.getDayOfMonth()
                    && candidate.getDayOfWeek() == weekday.get()) {
                return Optional.of(new HeadingDate(candidate, printed));
            }
        }
        return Optional.of(new HeadingDate(printed, printed));
    }

    private static Optional<DayOfWeek> weekdayOf(String line) {
        Matcher m = DATE_HEADING.matcher(line.trim());
        if (!m.matches()) {
            return Optional.empty();
        }
        return switch (m.group(1).substring(0, 3).toUpperCase(Locale.ROOT)) {
            case "MON" -> Optional.of(DayOfWeek.MONDAY);
            case "TUE" -> Optional.of(DayOfWeek.TUESDAY);
            case "WED" -> Optional.of(DayOfWeek.WEDNESDAY);
            case "THU" -> Optional.of(DayOfWeek.THURSDAY);
            case "FRI" -> Optional.of(DayOfWeek.FRIDAY);
            case "SAT" -> Optional.of(DayOfWeek.SATURDAY);
            case "SUN" -> Optional.of(DayOfWeek.SUNDAY);
            default -> Optional.empty();
        };
    }

    /** A heading's date, and what it said before its year was put right. */
    public record HeadingDate(LocalDate date, LocalDate printed) {
        public boolean corrected() {
            return !date.equals(printed);
        }
    }

    /**
     * A sitting time with an impossible half of the day put right. No paper starts
     * between nine at night and six in the morning, so {@code 11:30 PM} among the
     * 7:30, 11:30 and 3:30 sittings is 11:30 AM with the wrong meridiem.
     */
    public static LocalTime plausibleStart(LocalTime time) {
        int hour = time.getHour();
        return hour >= 21 || hour < 6 ? time.plusHours(12) : time;
    }

    /** True when the line is a standalone date heading rather than a data row. */
    public static boolean isDateHeading(String line) {
        String trimmed = line.trim();
        return DATE_HEADING.matcher(trimmed).matches() && findDate(trimmed).isPresent();
    }

    /** The clock time opening a line, if it has one. */
    public static Optional<LocalTime> leadingTime(String line) {
        Matcher m = LEADING_TIME.matcher(line);
        if (!m.find()) {
            return Optional.empty();
        }
        int hour = Integer.parseInt(m.group(1)) % 12;
        int minute = Integer.parseInt(m.group(2));
        if (m.group(3).toUpperCase(Locale.ROOT).startsWith("P")) {
            hour += 12;
        }
        return minute > 59 ? Optional.empty() : Optional.of(LocalTime.of(hour, minute));
    }

    /** The line with any opening clock time removed. */
    public static String stripLeadingTime(String line) {
        return LEADING_TIME.matcher(line).replaceFirst("").trim();
    }

    /**
     * Every course code in a code cell like {@code EDCO204/TECS204/TEIT204}, in
     * order. A number standing alone after a slash takes the letters of the code
     * before it: {@code HIST435/417} is HIST435 and HIST417.
     *
     * <p>A code in brackets is left out. In UG's 2026/27 first semester,
     * {@code ACTU203/303} over {@code (STAT455)} sits beside a row of STAT455's
     * own, ACTUARIAL STATISTICS I, in the same sitting: the bracket is a pointer
     * to it, and taking it as a code would give STAT455 the ACTU title.
     */
    public static List<String> codesIn(String text) {
        List<String> found = new ArrayList<>();
        String letters = null;
        String unbracketed = text.toUpperCase(Locale.ROOT).replaceAll("\\([^)]*\\)", " ");
        Matcher m = CODE_OR_NUMBER.matcher(unbracketed);
        while (m.find()) {
            if (m.group(1) != null) {
                letters = m.group(1);
            } else if (letters == null) {
                continue;
            }
            found.add(letters + m.group(2));
        }
        return found;
    }

    /**
     * The comparison form of a course code: {@code dcit 204}, {@code DCIT-204}
     * and {@code DCIT204} all key to {@code DCIT204}, so a hand-typed code still
     * matches whatever spelling the timetable used.
     */
    public static String codeKey(String code) {
        return code == null ? "" : code.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
    }

    /** A date together with where it sat on the line, so it can be cut out. */
    public record DateMatch(LocalDate date, int start, int end) {
    }

    /** A start-end pair together with where it sat on the line. */
    public record TimeRangeMatch(LocalTime start, LocalTime end, int startIndex, int endIndex) {
    }
}
