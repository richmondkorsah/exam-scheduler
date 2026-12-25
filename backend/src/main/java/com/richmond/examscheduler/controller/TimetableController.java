package com.richmond.examscheduler.controller;

import com.richmond.examscheduler.domain.TimetableEdition;
import com.richmond.examscheduler.dto.CourseOption;
import com.richmond.examscheduler.dto.GenerateRequest;
import com.richmond.examscheduler.dto.SchedulePreview;
import com.richmond.examscheduler.dto.TimetableInfo;
import com.richmond.examscheduler.service.TimetableService;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.util.unit.DataSize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

/**
 * The semester's timetable, read-only.
 *
 * <p>There is deliberately no upload here. The timetable is the same for every
 * student and ships with the build as a CSV (see {@code TimetableCsvExport}), so
 * a new one is a new deploy. An upload route on a service with no accounts is a
 * route anyone can use to replace every student's timetable at once.
 */
@RestController
@RequestMapping("/timetable")
public class TimetableController {

    private final TimetableService service;
    private final TimetableEdition edition;
    private final DataSize uploadLimit;

    public TimetableController(TimetableService service, TimetableEdition edition,
                               @Value("${spring.servlet.multipart.max-file-size:1MB}") DataSize uploadLimit) {
        this.service = service;
        this.edition = edition;
        this.uploadLimit = uploadLimit;
    }

    /** Which timetable is loaded and what it covers, for the page's heading. */
    @GetMapping("/info")
    public ResponseEntity<TimetableInfo> info() {
        return ResponseEntity.ok()
                .eTag("W/\"" + service.timetableVersion() + "\"")
                .cacheControl(CacheControl.noCache())
                .body(service.describe(edition, uploadLimit.toBytes()));
    }

    /**
     * Every course code in the current timetable, for the picker.
     *
     * <p>About 100 KB of JSON that only changes with a deploy, and every visit
     * asks for it. {@code no-cache} plus an ETag means the browser always asks
     * whether it is still current, so a reissue is never missed, and is told
     * 304 in a few bytes when it is.
     *
     * <p>The ETag is weak on purpose. Tomcat will not gzip a response that has a
     * strong one, because a strong ETag promises identical bytes and the gzipped
     * body is not. A weak one says "the same content", which is the truth.
     */
    @GetMapping("/courses")
    public ResponseEntity<List<CourseOption>> courses() {
        return ResponseEntity.ok()
                .eTag("W/\"" + service.timetableVersion() + "\"")
                .cacheControl(CacheControl.noCache())
                .body(service.listCourses());
    }

    /**
     * The same schedule as JSON, so the page can show it before the student
     * commits to a download.
     */
    @PostMapping("/preview")
    public SchedulePreview preview(@Valid @RequestBody GenerateRequest request) {
        return service.previewPersonalSchedule(request);
    }

    /** Builds the student's personal schedule as a downloadable PDF. */
    @PostMapping(value = "/generate", produces = MediaType.APPLICATION_PDF_VALUE)
    public ResponseEntity<byte[]> generate(@Valid @RequestBody GenerateRequest request) {
        byte[] pdf = service.generatePersonalSchedule(request);

        ContentDisposition disposition = ContentDisposition.attachment()
                .filename("exam-schedule-" + LocalDate.now() + ".pdf")
                .build();

        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .contentType(MediaType.APPLICATION_PDF)
                .body(pdf);
    }
}
