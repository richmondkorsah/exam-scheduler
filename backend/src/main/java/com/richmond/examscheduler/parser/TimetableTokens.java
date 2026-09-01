package com.richmond.examscheduler.parser;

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

    /** e.g. {@code DCIT204}, or {@code GEOG214/GEOD204} for a combined paper. */
    public static final Pattern CODE_TOKEN = Pattern.compile("[A-Z]{3,5}\\d{3}[A-Z]?");

    /**
     * One or more codes at the head of a line. A trailing slash is kept: the code
     * cell wraps mid-list as {@code EDCO204/TECS204/} then {@code TEIT204/EDSC204}.
     */
    public static final Pattern LEADING_CODES = Pattern.compile(
            "^\\s*((?:[A-Z]{3,5}\\d{3}[A-Z]?)(?:\\s*/\\s*(?:[A-Z]{3,5}\\d{3}[A-Z]?)?)*)\\s*");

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
     * Every course code in a run like {@code EDCO204/TECS204/TEIT204}, in order.
     */
    public static List<String> codesIn(String text) {
        List<String> found = new ArrayList<>();
        Matcher m = CODE_TOKEN.matcher(text.toUpperCase(Locale.ROOT));
        while (m.find()) {
            found.add(m.group());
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
