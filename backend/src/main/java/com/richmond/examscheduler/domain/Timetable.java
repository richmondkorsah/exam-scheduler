package com.richmond.examscheduler.domain;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The semester's timetable: every sitting, in date order, and a lookup by course.
 *
 * <p>Held in memory and never changed. It is the same twelve hundred or so rows
 * for every student, it ships inside the jar, and the only way it changes is a
 * new CSV and a deploy -- so there is nothing for a database to do. A database here used to
 * cost a volume, a dialect, an ORM and a startup step, and its "seed only an
 * empty table" rule meant a new semester's CSV was silently ignored wherever the
 * old database survived the deploy.
 *
 * <h2>Sitting ids</h2>
 *
 * <p>A student's choice of sitting and their corrections to a date are stored
 * in their browser by sitting id, so an id has to mean the same sitting for as
 * long as that sitting exists. It is therefore derived from what the sitting
 * <em>is</em> -- course, date and start time -- rather than from where the row
 * happens to sit in the file. Re-exporting the CSV with a paper added elsewhere
 * leaves every other id alone; a paper that moves gets a new id, so a stored
 * choice for its old slot matches nothing rather than the wrong sitting.
 *
 * <p>Ids are 53 bits, the most a JavaScript number holds exactly.
 */
public final class Timetable {

    /** Date, then time (unknown times last), then course: the order a schedule reads in. */
    public static final Comparator<ExamEntry> SCHEDULE_ORDER =
            Comparator.comparing(ExamEntry::getExamDate)
                    .thenComparing(ExamEntry::getStartTime,
                            Comparator.nullsLast(Comparator.naturalOrder()))
                    .thenComparing(ExamEntry::getCourseCode);

    private static final int ID_BITS = 53;

    private final List<ExamEntry> sittings;
    private final Map<String, List<ExamEntry>> byCodeKey;
    private final String version;

    private Timetable(List<ExamEntry> sittings) {
        this.sittings = sittings;
        this.version = versionOf(sittings);
        Map<String, List<ExamEntry>> index = new LinkedHashMap<>();
        for (ExamEntry sitting : sittings) {
            index.computeIfAbsent(sitting.getCodeKey(), key -> new ArrayList<>()).add(sitting);
        }
        index.replaceAll((key, list) -> List.copyOf(list));
        this.byCodeKey = Map.copyOf(index);
    }

    /**
     * Assembles a timetable from parsed rows, in any order: sorts them, drops
     * exact repeats, and gives each sitting its id.
     */
    public static Timetable of(Collection<ExamEntry> entries) {
        List<ExamEntry> sorted = new LinkedHashSet<>(entries).stream().sorted(SCHEDULE_ORDER).toList();

        // Two rows can share a course, date and time (one sitting split across
        // two rows of the source). The occurrence keeps their ids apart.
        Map<String, Integer> occurrences = new HashMap<>();
        Set<Long> used = new LinkedHashSet<>();
        List<ExamEntry> identified = new ArrayList<>(sorted.size());
        for (ExamEntry entry : sorted) {
            String identity = entry.getCodeKey() + '|' + entry.getExamDate() + '|' + entry.getStartTime();
            int occurrence = occurrences.merge(identity, 1, Integer::sum) - 1;
            long id = idOf(identity + '|' + occurrence);
            if (!used.add(id)) {
                // About 1,200 sittings in a 53-bit space: this is not going to happen,
                // and if it ever does it must stop the deploy, not swap two exams.
                throw new IllegalStateException("Sitting id collision on " + entry);
            }
            identified.add(entry.withId(id));
        }
        return new Timetable(List.copyOf(identified));
    }

    /** Every sitting, in {@link #SCHEDULE_ORDER}. */
    public List<ExamEntry> sittings() {
        return sittings;
    }

    /**
     * The sittings of the given courses, in {@link #SCHEDULE_ORDER}.
     *
     * @param codeKeys course codes in {@link ExamEntry#getCodeKey()} form
     */
    public List<ExamEntry> sittingsFor(Collection<String> codeKeys) {
        Set<String> wanted = Set.copyOf(codeKeys);
        if (wanted.size() == 1) {
            return byCodeKey.getOrDefault(wanted.iterator().next(), List.of());
        }
        return wanted.stream()
                .flatMap(key -> byCodeKey.getOrDefault(key, List.of()).stream())
                .sorted(SCHEDULE_ORDER)
                .toList();
    }

    /** The day of the first sitting. The timetable must not be empty. */
    public LocalDate firstDate() {
        return sittings.getFirst().getExamDate();
    }

    /** The day of the last sitting. The timetable must not be empty. */
    public LocalDate lastDate() {
        return sittings.getLast().getExamDate();
    }

    public boolean isEmpty() {
        return sittings.isEmpty();
    }

    public int size() {
        return sittings.size();
    }

    /** How many distinct courses the timetable examines. */
    public int courseCount() {
        return byCodeKey.size();
    }

    /**
     * A fingerprint of every sitting, which changes whenever anything in the
     * timetable does. Used as the course list's ETag, so a returning visitor
     * revalidates for a few bytes instead of downloading 100 KB again.
     */
    public String version() {
        return version;
    }

    private static String versionOf(List<ExamEntry> sittings) {
        MessageDigest digest = sha256();
        for (ExamEntry sitting : sittings) {
            digest.update((sitting.getId() + "|" + sitting + "|" + sitting.getCourseName() + "\n")
                    .getBytes(StandardCharsets.UTF_8));
        }
        return HexFormat.of().formatHex(digest.digest(), 0, 12);
    }

    private static long idOf(String identity) {
        byte[] digest = sha256().digest(identity.getBytes(StandardCharsets.UTF_8));
        return ByteBuffer.wrap(digest).getLong() >>> (Long.SIZE - ID_BITS);
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is required of every JVM", e);
        }
    }
}
