package com.richmond.examscheduler.domain;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Which timetable this is, as a student would name it: "2026/27 first
 * semester", and whether the university still calls it provisional.
 *
 * <p>Read from the shipped file's name, {@code exams-2026-2027-sem1-provisional.csv},
 * so that naming the file is the whole of saying what it is. The page shows
 * it, which is the only way a student can tell the timetable they are looking
 * at is the one their department means.
 */
public record TimetableEdition(String title, boolean provisional) {

    private static final Pattern NAMED = Pattern.compile(
            "(?i)exams?-(\\d{4})-(\\d{4})-sem(?:ester)?-?(\\d)");

    private static final String[] ORDINALS = {"", "first", "second", "third"};

    /** Reads the name a shipped CSV is given; any other name is shown as it is. */
    public static TimetableEdition fromFileName(String fileName) {
        String name = fileName == null ? "" : fileName.replaceFirst("(?i)\\.csv$", "");
        boolean provisional = name.toLowerCase(Locale.ROOT).contains("provisional");
        Matcher named = NAMED.matcher(name);
        if (named.find()) {
            int semester = Integer.parseInt(named.group(3));
            String which = semester < ORDINALS.length ? ORDINALS[semester] : "semester " + semester;
            String title = "%s/%s %s".formatted(named.group(1), named.group(2).substring(2),
                    semester < ORDINALS.length ? which + " semester" : which);
            return new TimetableEdition(title, provisional);
        }
        String title = name.replaceAll("[-_]+", " ").trim();
        return new TimetableEdition(title.isEmpty() ? "Exam timetable" : title, provisional);
    }
}
