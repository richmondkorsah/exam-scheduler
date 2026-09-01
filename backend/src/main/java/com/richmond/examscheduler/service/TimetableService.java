package com.richmond.examscheduler.service;

import com.richmond.examscheduler.domain.ExamEntry;
import com.richmond.examscheduler.dto.CourseOption;
import com.richmond.examscheduler.dto.GenerateRequest;
import com.richmond.examscheduler.dto.SchedulePreview;
import com.richmond.examscheduler.dto.ScheduledExam;
import com.richmond.examscheduler.dto.SittingOverride;
import com.richmond.examscheduler.dto.UploadSummary;
import com.richmond.examscheduler.parser.ParseResult;
import com.richmond.examscheduler.parser.PdfTextExtractor;
import com.richmond.examscheduler.parser.PdfTimetableParser;
import com.richmond.examscheduler.parser.TimetableTokens;
import com.richmond.examscheduler.pdf.PersonalSchedulePdfWriter;
import com.richmond.examscheduler.pdf.ScheduleHeader;
import com.richmond.examscheduler.repository.ExamEntryRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Holds the semester's timetable and answers questions about it.
 * <p>
 * One timetable at a time: uploading a new master PDF replaces whatever came before.
 */
@Service
public class TimetableService {

    /** How many unplaced lines to hand back after an upload, as a tuning hint. */
    private static final int UNPLACED_SAMPLE_SIZE = 15;

    private final ExamEntryRepository repository;
    private final PdfTimetableParser parser;
    private final PersonalSchedulePdfWriter pdfWriter;

    public TimetableService(ExamEntryRepository repository,
                            PdfTimetableParser parser,
                            PersonalSchedulePdfWriter pdfWriter) {
        this.repository = repository;
        this.parser = parser;
        this.pdfWriter = pdfWriter;
    }

    @Transactional
    public UploadSummary replaceTimetable(String fileName, byte[] pdf) throws IOException {
        ParseResult result = parser.parse(pdf);
        if (result.entries().isEmpty()) {
            throw new TimetableParseException(
                    "No exam entries could be read from this PDF. "
                            + "Read %d lines but placed none of them.".formatted(result.totalLines()));
        }

        repository.deleteAllInBatch();
        repository.saveAll(result.entries());

        List<LocalDate> dates = result.entries().stream().map(ExamEntry::getExamDate).sorted().toList();
        long distinct = result.entries().stream().map(ExamEntry::getCourseCode).distinct().count();

        return new UploadSummary(
                fileName,
                PdfTextExtractor.pageCount(pdf),
                result.entries().size(),
                (int) distinct,
                dates.getFirst(),
                dates.getLast(),
                result.skippedLines().size(),
                result.skippedLines().stream().limit(UNPLACED_SAMPLE_SIZE).toList());
    }

    /** Every course in the timetable, alphabetical, for the picker. */
    @Transactional(readOnly = true)
    public List<CourseOption> listCourses() {
        Map<String, CourseOption> byCode = new LinkedHashMap<>();
        for (ExamEntry entry : repository.findAllByOrderByExamDateAscStartTimeAscCourseCodeAsc()) {
            byCode.merge(
                    entry.getCourseCode(),
                    new CourseOption(entry.getCourseCode(), entry.getCourseName(), 1),
                    (existing, added) -> new CourseOption(
                            existing.courseCode(),
                            // keep the first non-null title we saw for this course
                            existing.courseName() != null ? existing.courseName() : added.courseName(),
                            existing.sittings() + 1));
        }
        return byCode.values().stream()
                .sorted(Comparator.comparing(CourseOption::courseCode))
                .toList();
    }

    @Transactional(readOnly = true)
    public long entryCount() {
        return repository.count();
    }

    /** Builds the student's personal schedule PDF for the codes they picked. */
    @Transactional(readOnly = true)
    public byte[] generatePersonalSchedule(GenerateRequest request) {
        return generatePersonalSchedule(request, request.header());
    }

    /**
     * The same, headed with the student's institution and standing.
     *
     * @param header from a Proof of Registration, or null when the student
     *               ticked courses by hand and there is nobody to name
     */
    @Transactional(readOnly = true)
    public byte[] generatePersonalSchedule(GenerateRequest request, ScheduleHeader header) {
        Resolved resolved = resolve(request.courseCodes(), request.sittingIds());
        return pdfWriter.write(scheduled(resolved.entries(), request.overrides()),
                resolved.notFound(), header);
    }

    /**
     * The same rows {@link #generatePersonalSchedule} would put in the PDF, as
     * data, so the page can show the student what they are about to download.
     */
    @Transactional(readOnly = true)
    public SchedulePreview previewPersonalSchedule(GenerateRequest request) {
        Resolved resolved = resolve(request.courseCodes(), request.sittingIds());
        return new SchedulePreview(
                scheduled(resolved.entries(), request.overrides()),
                resolved.notFound(),
                resolved.alternatives().stream().map(ScheduledExam::of).toList());
    }

    /**
     * The rows as the student will see them: as published, then moved to wherever
     * they say they sit, then put back in date order.
     * <p>
     * The re-sort is the point. Moving a paper to a new date without reordering
     * would leave the schedule -- and the "next exam" read off the top of it --
     * claiming a date that is no longer first.
     * <p>
     * Overrides are applied here rather than to the {@link ExamEntry} rows
     * themselves: those are managed JPA instances, and editing one would write a
     * student's private correction into the timetable everybody else reads.
     */
    private static List<ScheduledExam> scheduled(List<ExamEntry> entries,
                                                 List<SittingOverride> overrides) {
        Map<Long, SittingOverride> byId = new LinkedHashMap<>();
        for (SittingOverride override : overrides) {
            if (override != null && override.sittingId() != null && !override.isEmpty()) {
                byId.put(override.sittingId(), override);
            }
        }

        Stream<ScheduledExam> exams = entries.stream()
                .map(ScheduledExam::of)
                .map(exam -> exam.movedBy(byId.get(exam.id())));

        if (byId.isEmpty()) {
            return exams.toList();
        }
        return exams.sorted(
                        Comparator.comparing(ScheduledExam::examDate)
                                .thenComparing(ScheduledExam::startTime,
                                        Comparator.nullsLast(Comparator.naturalOrder()))
                                .thenComparing(ScheduledExam::courseCode))
                .toList();
    }

    /**
     * Turns the codes the student ticked into the rows they sit, date-ordered,
     * plus the codes the timetable has nothing for. Shared so the preview and
     * the PDF can never disagree about what a selection means.
     */
    private Resolved resolve(List<String> requestedCodes, List<Long> chosenSittings) {
        if (repository.count() == 0) {
            throw new TimetableParseException("No timetable has been uploaded yet.");
        }

        // Keyed by the match form, but remembering how the student wrote it, so a
        // course the timetable has no row for is named back the way they typed it.
        Map<String, String> wanted = new LinkedHashMap<>();
        for (String code : requestedCodes) {
            String key = normaliseCode(code);
            if (!key.isBlank()) {
                wanted.putIfAbsent(key, code.trim());
            }
        }
        if (wanted.isEmpty()) {
            throw new TimetableParseException("Select at least one course.");
        }

        List<ExamEntry> entries = repository.findByCourseCodes(wanted.keySet());

        LinkedHashSet<String> found = new LinkedHashSet<>();
        entries.forEach(entry -> found.add(entry.getCodeKey()));
        List<String> notFound = wanted.entrySet().stream()
                .filter(entry -> !found.contains(entry.getKey()))
                .map(Map.Entry::getValue)
                .toList();

        Chosen chosen = applyChoices(entries, chosenSittings);
        return new Resolved(chosen.kept(), notFound, chosen.ruledOut());
    }

    /**
     * Narrows a course examined more than once to the sitting the student named.
     * <p>
     * Twelve courses on UG's timetable are sat twice -- Academic Writing runs on
     * two days, Critical Thinking on four -- and a student sits one of them.
     * Without this every one of them lands on the schedule.
     * <p>
     * Silence is not a choice: a course none of whose sittings are named keeps
     * all of them. Guessing which one a student sits would put a date on a PDF
     * that nobody chose, and the extra rows are what prompt them to choose.
     */
    private static Chosen applyChoices(List<ExamEntry> entries, List<Long> chosenSittings) {
        if (chosenSittings == null || chosenSittings.isEmpty()) {
            return new Chosen(entries, List.of());
        }
        Set<Long> chosen = new LinkedHashSet<>(chosenSittings);

        // Which courses the student has spoken for. A choice only narrows the
        // course it belongs to; the rest are untouched.
        Set<String> decided = entries.stream()
                .filter(entry -> chosen.contains(entry.getId()))
                .map(ExamEntry::getCodeKey)
                .collect(Collectors.toSet());

        List<ExamEntry> kept = new ArrayList<>(entries.size());
        List<ExamEntry> ruledOut = new ArrayList<>();
        for (ExamEntry entry : entries) {
            if (!decided.contains(entry.getCodeKey()) || chosen.contains(entry.getId())) {
                kept.add(entry);
            } else {
                ruledOut.add(entry);
            }
        }
        return new Chosen(kept, ruledOut);
    }

    private record Chosen(List<ExamEntry> kept, List<ExamEntry> ruledOut) {
    }

    private record Resolved(List<ExamEntry> entries, List<String> notFound,
                            List<ExamEntry> alternatives) {
    }

    /**
     * Accepts {@code dcit204}, {@code DCIT-204} or {@code DCIT 204} and returns
     * {@code DCIT204}, the form entries are matched on.
     */
    static String normaliseCode(String raw) {
        return TimetableTokens.codeKey(TimetableTokens.normalise(raw == null ? "" : raw));
    }

    /** Something about the uploaded PDF or the request could not be worked with. */
    public static class TimetableParseException extends RuntimeException {
        public TimetableParseException(String message) {
            super(message);
        }
    }
}
