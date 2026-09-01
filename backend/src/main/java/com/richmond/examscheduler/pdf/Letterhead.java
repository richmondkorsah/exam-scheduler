package com.richmond.examscheduler.pdf;

import java.util.Locale;
import java.util.Map;

/**
 * The institution lines at the top of a personal schedule: university, college,
 * school, programme.
 *
 * <p>Everything here comes from the student's own Proof of Registration, which
 * prints it abbreviated and upper-case for a fixed-width column
 * ({@code SCH. OF PHYSICAL & MATH. SC.}). That is fine in a portal listing and
 * wrong on a document someone prints and pins up, so it is expanded and cased
 * here.
 *
 * <p>The college is the exception: the registration does not carry it. It is
 * looked up from the school, and only for the five schools that UG's College of
 * Basic and Applied Sciences handbook actually lists. A school outside that set
 * gets no college line rather than a guessed one -- a wrong institution on a
 * student's own document is worse than a missing one.
 */
public final class Letterhead {

    public static final String UNIVERSITY = "University of Ghana";

    private static final String CBAS = "College of Basic and Applied Sciences";

    /**
     * School to college, keyed on a normalised form of the school name.
     * <p>
     * These five are the schools the CBAS handbook contains, so the mapping is
     * evidence rather than recollection.
     */
    private static final Map<String, String> COLLEGES = Map.of(
            "PHYSICALMATHEMATICALSCIENCES", CBAS,
            "PHYSICALMATHSC", CBAS,
            "BIOLOGICALSCIENCES", CBAS,
            "AGRICULTURE", CBAS,
            "ENGINEERINGSCIENCES", CBAS,
            "VETERINARYMEDICINE", CBAS);

    /** Abbreviations the portal uses, longest first so prefixes do not shadow. */
    private static final String[][] EXPANSIONS = {
            {"SCH. OF", "School of"},
            {"SCH OF", "School of"},
            {"MATH.", "Mathematical"},
            {"SC.", "Sciences"},
            {"&", "and"},
    };

    private Letterhead() {
    }

    /** The school, expanded and cased: {@code School of Physical and Mathematical Sciences}. */
    public static String school(String asPrinted) {
        if (asPrinted == null || asPrinted.isBlank()) {
            return "";
        }
        String expanded = asPrinted.trim();
        for (String[] expansion : EXPANSIONS) {
            expanded = expanded.replace(expansion[0], expansion[1]);
        }
        return titleCase(expanded);
    }

    /** The college the school belongs to, or "" when it is not one we can vouch for. */
    public static String college(String schoolAsPrinted) {
        if (schoolAsPrinted == null) {
            return "";
        }
        String key = schoolAsPrinted.toUpperCase(Locale.ROOT)
                .replace("SCHOOL", "").replace("SCH", "").replace("OF", "")
                .replaceAll("[^A-Z]", "");
        return COLLEGES.getOrDefault(key, "");
    }

    /**
     * The programme, cased and with a truncation tidied.
     * <p>
     * The portal cuts the field to its column width, so
     * {@code BACHELOR OF SCIENCE (MATHEMATICAL SCI} arrives with the bracket
     * still open. The unfinished bracket is dropped rather than closed: closing
     * it presents a name the document never finished saying as though it were
     * complete, and completing it would be invention. What is left --
     * {@code Bachelor of Science} -- is true, and the school line above already
     * names the discipline.
     */
    public static String programme(String asPrinted) {
        if (asPrinted == null || asPrinted.isBlank()) {
            return "";
        }
        String cased = titleCase(asPrinted.trim());
        long open = cased.chars().filter(c -> c == '(').count();
        long close = cased.chars().filter(c -> c == ')').count();
        if (open > close) {
            cased = cased.substring(0, cased.lastIndexOf('(')).trim();
        }
        return cased;
    }

    /** {@code Second Semester, 2025/2026} from the registration's year and block. */
    public static String period(int semester, int academicYear) {
        String half = switch (semester) {
            case 1 -> "First Semester";
            case 2 -> "Second Semester";
            default -> "";
        };
        if (academicYear <= 0) {
            return half;
        }
        // The portal prints the calendar year the session ends in.
        String session = "%d/%d".formatted(academicYear - 1, academicYear);
        return half.isEmpty() ? session : half + ", " + session;
    }

    /** Upper-case source to title case, leaving the small joining words alone. */
    private static String titleCase(String value) {
        StringBuilder titled = new StringBuilder(value.length());
        boolean startOfWord = true;
        for (String word : value.split(" ", -1)) {
            if (!titled.isEmpty()) {
                titled.append(' ');
            }
            String lower = word.toLowerCase(Locale.ROOT);
            if (!startOfWord && (lower.equals("of") || lower.equals("and") || lower.equals("in"))) {
                titled.append(lower);
            } else {
                titled.append(capitalise(word));
            }
            startOfWord = false;
        }
        return titled.toString();
    }

    private static String capitalise(String word) {
        StringBuilder built = new StringBuilder(word.length());
        boolean startOfPart = true;
        for (char c : word.toCharArray()) {
            built.append(startOfPart ? Character.toUpperCase(c) : Character.toLowerCase(c));
            startOfPart = !Character.isLetter(c);
        }
        return built.toString();
    }
}
