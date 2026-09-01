package com.richmond.examscheduler.service;

import com.richmond.examscheduler.domain.ExamEntry;
import com.richmond.examscheduler.repository.ExamEntryRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Loads the semester's timetable from the CSV the application ships with.
 *
 * <p>The timetable is the same for every student and changes a few times a
 * year, so it is data the build carries rather than something each person
 * uploads. {@link TimetableCsvExport} produces the file from the published PDF;
 * this reads it at startup.
 *
 * <p>Only loads when the table is empty, so a timetable uploaded mid-semester --
 * DAMS reissues them -- is not overwritten on the next restart. To go back to
 * the shipped one, delete the entries and restart, or re-upload.
 */
@Component
public class TimetableCsvLoader implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(TimetableCsvLoader.class);

    private final ExamEntryRepository repository;
    private final Resource csv;

    public TimetableCsvLoader(ExamEntryRepository repository,
                              @Value("${timetable.csv:classpath:timetable/exams-2025-2026-sem2.csv}")
                              Resource csv) {
        this.repository = repository;
        this.csv = csv;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (repository.count() > 0) {
            log.info("Timetable already loaded ({} sittings); leaving it alone", repository.count());
            return;
        }
        if (!csv.exists()) {
            log.warn("No timetable CSV at {}; the app starts empty and needs an upload", csv);
            return;
        }
        try {
            List<ExamEntry> entries = read();
            repository.saveAll(entries);
            log.info("Loaded {} sittings from {}", entries.size(), csv.getFilename());
        } catch (IOException e) {
            log.error("Could not read the timetable CSV at {}", csv, e);
        }
    }

    private List<ExamEntry> read() throws IOException {
        List<ExamEntry> entries = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(csv.getInputStream(), StandardCharsets.UTF_8))) {
            reader.readLine();  // header
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isBlank()) {
                    continue;
                }
                String[] cell = split(line);
                entries.add(new ExamEntry(
                        cell[0],
                        blankToNull(cell[1]),
                        LocalDate.parse(cell[2]),
                        time(cell[3]),
                        time(cell[4]),
                        // 7 is venue, 6 is mode: the constructor takes venue first.
                        blankToNull(cell[7]),
                        blankToNull(cell[6])));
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
