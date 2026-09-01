package com.richmond.examscheduler.controller;

import com.richmond.examscheduler.dto.GenerateRequest;
import com.richmond.examscheduler.dto.SchedulePreview;
import com.richmond.examscheduler.registration.Registration;
import com.richmond.examscheduler.pdf.ScheduleHeader;
import com.richmond.examscheduler.registration.RegistrationParser;
import com.richmond.examscheduler.service.TimetableService;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;

/**
 * Turns a student's Proof of Registration straight into their exam schedule.
 *
 * <p>This is the short path, and the reason the handbook is no longer needed:
 * the registration already says what the student is sitting, so nothing has to
 * be inferred from a programme, a level, or a set of prescribed courses that
 * may not match what they actually registered for.
 */
@RestController
@RequestMapping("/registration")
public class RegistrationController {

    private final RegistrationParser parser;
    private final TimetableService timetable;

    public RegistrationController(RegistrationParser parser, TimetableService timetable) {
        this.parser = parser;
        this.timetable = timetable;
    }

    /**
     * Reads the registration and returns the schedule for what it lists.
     *
     * <p>The courses come back alongside the schedule, so a student can check
     * the parser agreed with their own document before trusting the dates. A
     * course with no sitting is listed in {@link SchedulePreview}'s not-found
     * list. It is never silently dropped: a missing exam is the one thing
     * someone must be told about.
     */
    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<RegistrationSchedule> upload(@RequestParam("file") MultipartFile file)
            throws IOException {
        if (file.isEmpty()) {
            throw new TimetableService.TimetableParseException("The uploaded file is empty.");
        }
        String name = file.getOriginalFilename();
        if (name == null || !name.toLowerCase().endsWith(".pdf")) {
            throw new TimetableService.TimetableParseException("Only PDF files can be uploaded.");
        }
        Registration registration = parser.parse(file.getBytes());
        if (registration.courses().isEmpty()) {
            throw new TimetableService.TimetableParseException(
                    "No registered courses found. Is this a Proof of Registration from the "
                            + "student portal?");
        }
        SchedulePreview schedule = timetable.previewPersonalSchedule(
                new GenerateRequest(registration.courseCodes(), List.of(), List.of(), null));

        return ResponseEntity.ok(new RegistrationSchedule(
                registration.courses(), ScheduleHeader.of(registration), schedule));
    }

    /**
     * The same, as the PDF the student downloads -- headed with their
     * university, college, school and programme, all read from the document
     * they uploaded.
     */
    @PostMapping(value = "/generate", produces = MediaType.APPLICATION_PDF_VALUE)
    public ResponseEntity<byte[]> generate(@RequestParam("file") MultipartFile file)
            throws IOException {
        Registration registration = parser.parse(file.getBytes());
        if (registration.courses().isEmpty()) {
            throw new TimetableService.TimetableParseException(
                    "No registered courses found. Is this a Proof of Registration from the "
                            + "student portal?");
        }
        byte[] pdf = timetable.generatePersonalSchedule(
                new GenerateRequest(registration.courseCodes(), List.of(), List.of(), null),
                ScheduleHeader.of(registration));

        // Named for the session, not the student: a file called
        // exam-schedule-22305188.pdf announces whose it is to anyone who sees it
        // in a downloads folder or an email attachment.
        return ResponseEntity.ok()
                .header("Content-Disposition", "attachment; filename=\"exam-schedule.pdf\"")
                .body(pdf);
    }

    /**
     * The courses read, the letterhead built from the document, and the schedule.
     *
     * <p>The name and student number the registration carries are deliberately
     * not here. The parser reads them because they are on the page, but nothing
     * downstream needs them, and a payload that does not contain them cannot
     * leak them into a log, a cache or a screenshot.
     *
     * <p>The header comes back so the page can send it with the download it
     * eventually asks for -- by then the student may have chosen a sitting or
     * corrected a date, and those go through the ordinary generate call.
     */
    public record RegistrationSchedule(List<Registration.RegisteredCourse> courses,
                                       ScheduleHeader header, SchedulePreview schedule) {
    }
}
