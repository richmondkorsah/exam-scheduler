package com.richmond.examscheduler.service;

import com.richmond.examscheduler.domain.ExamEntry;
import com.richmond.examscheduler.domain.Timetable;
import com.richmond.examscheduler.domain.TimetableEdition;
import com.richmond.examscheduler.parser.TimetableCsvExport;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.format.DateTimeParseException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Loads the semester's timetable from the CSVs the application ships with.
 *
 * <p>The timetable is the same for every student and changes a few times a
 * year, so it is data the build carries rather than something anyone uploads.
 * {@link TimetableCsvExport} produces the file from the published PDF; this
 * reads it once, at startup, into a {@link Timetable} that never changes.
 *
 * <p>Which file is not written down anywhere. Every CSV in {@code timetable/}
 * is a candidate, and the one whose exams are still to come or under way is
 * taken, the soonest to finish if there are several; once every exam period is
 * over, the latest. So a new semester is a new file dropped in beside the old
 * one, and the switch happens on the day after the old exams end. Setting
 * {@code timetable.csv} picks one by hand. The file's name also says what the
 * timetable is called on the page; see {@link TimetableEdition}.
 *
 * <p>A CSV that is missing or does not parse stops the application from
 * starting, and so do two whose exam periods overlap, since which of them is
 * meant is not something to guess. That is deliberate: on Railway a failed
 * health check keeps the previous deploy serving, so a broken file costs a
 * failed deploy rather than a page telling every student there is no timetable.
 */
@Configuration
public class TimetableCsv {

    private static final Logger log = LoggerFactory.getLogger(TimetableCsv.class);

    /** Where shipped timetables live. */
    static final String SHIPPED = "classpath*:timetable/*.csv";

    /** The CSV chosen, read. Everything else is derived from it. */
    @Bean
    Candidate shippedTimetable(@Value("${timetable.csv:}") String chosenByHand) throws IOException {
        PathMatchingResourcePatternResolver resolver = new PathMatchingResourcePatternResolver();
        List<Resource> files = chosenByHand.isBlank()
                ? List.of(resolver.getResources(SHIPPED))
                : List.of(resolver.getResource(chosenByHand));

        List<Candidate> candidates = new ArrayList<>();
        for (Resource file : files) {
            if (!file.exists()) {
                throw new IllegalStateException("No timetable CSV at " + file);
            }
            candidates.add(new Candidate(file.getFilename(), load(file)));
        }
        Candidate chosen = choose(candidates, LocalDate.now());
        Timetable timetable = chosen.timetable();
        log.info("Loaded {} sittings of {} courses from {}, exams {} to {}{}",
                timetable.size(), timetable.courseCount(), chosen.name(),
                timetable.firstDate(), timetable.lastDate(),
                candidates.size() > 1 ? " (chosen from %d timetables)".formatted(candidates.size()) : "");
        return chosen;
    }

    @Bean
    Timetable timetable(Candidate shippedTimetable) {
        return shippedTimetable.timetable();
    }

    @Bean
    TimetableEdition timetableEdition(Candidate shippedTimetable) {
        return TimetableEdition.fromFileName(shippedTimetable.name());
    }

    private static Timetable load(Resource csv) {
        try (InputStream in = csv.getInputStream()) {
            return Timetable.of(read(in));
        } catch (IOException e) {
            throw new UncheckedIOException("Could not read the timetable CSV at " + csv, e);
        }
    }

    /** A timetable that could be the one served, and the file it came from. */
    public record Candidate(String name, Timetable timetable) {
    }

    /**
     * The timetable to serve on {@code today}: of those not yet over, the one
     * that finishes first; when all are over, the one that finished last.
     *
     * @throws IllegalStateException when there is none, when one is empty, or
     *                               when two cover overlapping dates
     */
    static Candidate choose(List<Candidate> candidates, LocalDate today) {
        if (candidates.isEmpty()) {
            throw new IllegalStateException("No timetable CSV in " + SHIPPED);
        }
        for (Candidate candidate : candidates) {
            if (candidate.timetable().isEmpty()) {
                throw new IllegalStateException("The timetable CSV " + candidate.name() + " has no sittings");
            }
        }
        List<Candidate> byStart = candidates.stream()
                .sorted(Comparator.comparing(c -> c.timetable().firstDate()))
                .toList();
        for (int i = 1; i < byStart.size(); i++) {
            Candidate earlier = byStart.get(i - 1);
            Candidate later = byStart.get(i);
            if (!later.timetable().firstDate().isAfter(earlier.timetable().lastDate())) {
                throw new IllegalStateException(
                        "The timetables %s and %s cover overlapping dates; remove the one that is out of date, or set timetable.csv"
                                .formatted(earlier.name(), later.name()));
            }
        }
        return byStart.stream()
                .filter(c -> !c.timetable().lastDate().isBefore(today))
                .findFirst()
                .orElse(byStart.getLast());
    }

    /**
     * Reads the rows {@link TimetableCsvExport} writes.
     *
     * @throws IllegalArgumentException naming the line, when a row does not parse
     */
    public static List<ExamEntry> read(InputStream in) throws IOException {
        List<ExamEntry> entries = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            reader.readLine();  // header
            String line;
            int number = 1;
            while ((line = reader.readLine()) != null) {
                number++;
                if (line.isBlank()) {
                    continue;
                }
                String[] cell = split(line);
                if (cell[0].isBlank()) {
                    throw new IllegalArgumentException(
                            "Timetable CSV line %d has no course code: %s".formatted(number, line));
                }
                try {
                    entries.add(new ExamEntry(
                            cell[0],
                            blankToNull(cell[1]),
                            LocalDate.parse(cell[2]),
                            time(cell[3]),
                            time(cell[4]),
                            // 7 is venue, 6 is mode: the constructor takes venue first.
                            blankToNull(cell[7]),
                            blankToNull(cell[6])));
                } catch (DateTimeParseException | NullPointerException e) {
                    throw new IllegalArgumentException(
                            "Timetable CSV line %d does not parse: %s".formatted(number, line), e);
                }
            }
        }
        return entries;
    }

    /**
     * Splits one CSV record, honouring the quoting {@link TimetableCsvExport}
     * writes -- course titles carry commas, so a plain {@code split(",")} tears
     * them in half and shifts every later column.
     */
    private static String[] split(String line) {
        List<String> cells = new ArrayList<>(8);
        StringBuilder cell = new StringBuilder();
        boolean quoted = false;

        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (quoted) {
                if (c == '"') {
                    if (i + 1 < line.length() && line.charAt(i + 1) == '"') {
                        cell.append('"');
                        i++;
                    } else {
                        quoted = false;
                    }
                } else {
                    cell.append(c);
                }
            } else if (c == '"') {
                quoted = true;
            } else if (c == ',') {
                cells.add(cell.toString());
                cell.setLength(0);
            } else {
                cell.append(c);
            }
        }
        cells.add(cell.toString());
        while (cells.size() < 8) {
            cells.add("");
        }
        return cells.toArray(String[]::new);
    }

    private static LocalTime time(String value) {
        return value == null || value.isBlank() ? null : LocalTime.parse(value);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }
}
