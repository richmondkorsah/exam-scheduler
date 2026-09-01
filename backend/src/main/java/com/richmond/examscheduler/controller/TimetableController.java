package com.richmond.examscheduler.controller;

import com.richmond.examscheduler.dto.CourseOption;
import com.richmond.examscheduler.dto.GenerateRequest;
import com.richmond.examscheduler.dto.SchedulePreview;
import com.richmond.examscheduler.dto.UploadSummary;
import com.richmond.examscheduler.service.TimetableService;
import jakarta.validation.Valid;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/timetable")
public class TimetableController {

    private final TimetableService service;

    public TimetableController(TimetableService service) {
        this.service = service;
    }

    /** Admin action: upload the semester's master timetable, replacing the previous one. */
    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public UploadSummary upload(@RequestParam("file") MultipartFile file) throws IOException {
        if (file.isEmpty()) {
            throw new TimetableService.TimetableParseException("The uploaded file is empty.");
        }
        String name = file.getOriginalFilename() == null ? "timetable.pdf" : file.getOriginalFilename();
        if (!name.toLowerCase().endsWith(".pdf")) {
            throw new TimetableService.TimetableParseException("Only PDF files can be uploaded.");
        }
        return service.replaceTimetable(name, file.getBytes());
    }

    /** Every course code in the current timetable, for the picker. */
    @GetMapping("/courses")
    public List<CourseOption> courses() {
        return service.listCourses();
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
