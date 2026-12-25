package com.richmond.examscheduler;

import com.richmond.examscheduler.domain.ExamEntry;
import com.richmond.examscheduler.domain.Timetable;
import com.richmond.examscheduler.parser.ParseResult;
import com.richmond.examscheduler.parser.PdfTextExtractor;
import com.richmond.examscheduler.parser.PdfTimetableParser;
import com.richmond.examscheduler.support.SampleTimetablePdf;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * A master timetable parsed from a real PDF, some courses picked, a personal
 * schedule back -- the whole path, with real PDFs at both ends.
 */
@SpringBootTest
@AutoConfigureMockMvc
class TimetableEndToEndTest {

    @Autowired
    private MockMvc mvc;

    /** The sample timetable, through the same parser the CSV export uses. */
    private static ParseResult sample() throws Exception {
        return new PdfTimetableParser().parse(SampleTimetablePdf.bytes());
    }

    /** Stands in for the shipped CSV, so the assertions can name every sitting. */
    @TestConfiguration
    static class SampleTimetable {
        @Bean
        @Primary
        Timetable sampleTimetable() throws Exception {
            return Timetable.of(sample().entries());
        }
    }

    @Test
    @DisplayName("the sample PDF parses completely, as the CSV export would read it")
    void parsesTheSampleTimetable() throws Exception {
        ParseResult result = sample();

        assertEquals(7, result.entries().size());
        // UGRC 150 is examined twice, so there is one fewer course than sitting.
        assertEquals(6, result.entries().stream().map(ExamEntry::getCodeKey).distinct().count());
        assertEquals(LocalDate.of(2026, 12, 14), result.entries().getFirst().getExamDate());
        assertEquals(LocalDate.of(2026, 12, 15), result.entries().getLast().getExamDate());
        assertEquals(List.of(), result.skippedLines(), "some lines of the sample could not be placed");
    }

    @Test
    @DisplayName("the page is told which timetable is loaded, the days it covers and the upload limit")
    void describesTheTimetable() throws Exception {
        List<LocalDate> dates = sample().entries().stream().map(ExamEntry::getExamDate).sorted().toList();
        mvc.perform(get("/timetable/info"))
                .andExpect(status().isOk())
                .andExpect(header().exists("ETag"))
                .andExpect(jsonPath("$.institution").value("University of Ghana"))
                .andExpect(jsonPath("$.title").value("2026/27 first semester"))
                .andExpect(jsonPath("$.provisional").value(true))
                .andExpect(jsonPath("$.firstDate").value(dates.getFirst().toString()))
                .andExpect(jsonPath("$.lastDate").value(dates.getLast().toString()))
                .andExpect(jsonPath("$.uploadLimitBytes").value(5 * 1024 * 1024));
    }

    @Test
    @DisplayName("the picker gets every course, alphabetically, with its title")
    void listsCoursesForThePicker() throws Exception {
        mvc.perform(get("/timetable/courses"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(6))
                .andExpect(jsonPath("$[0].courseCode").value("DCIT 201"))
                .andExpect(jsonPath("$[0].courseName").value("Introduction to Computer Science"))
                .andExpect(jsonPath("$[4].courseCode").value("UGRC 110"))
                .andExpect(jsonPath("$[5].courseCode").value("UGRC 150"))
                .andExpect(jsonPath("$[5].sittings").value(2));
    }

    @Test
    @DisplayName("a returning visitor revalidates the course list instead of downloading it again")
    void revalidatesTheCourseList() throws Exception {
        String etag = mvc.perform(get("/timetable/courses"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-cache"))
                .andReturn().getResponse().getHeader("ETag");

        mvc.perform(get("/timetable/courses").header("If-None-Match", etag))
                .andExpect(status().isNotModified());
        // A different timetable must still get through.
        mvc.perform(get("/timetable/courses").header("If-None-Match", "\"something-else\""))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("the generated PDF holds the chosen courses and nothing else")
    void generatesAPersonalSchedule() throws Exception {
        MvcResult result = mvc.perform(post("/timetable/generate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"courseCodes": ["DCIT 204", "UGRC 110"]}
                                """))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_PDF))
                .andExpect(header().string("Content-Disposition",
                        org.hamcrest.Matchers.containsString("attachment")))
                .andReturn();

        String text = textOf(result);

        assertTrue(text.contains(flatten("Examination Schedule")), "title missing");
        assertTrue(text.contains(flatten("DCIT 204")), "selected course missing");
        assertTrue(text.contains(flatten("UGRC 110")), "selected course missing");
        assertFalse(text.contains(flatten("MATH 122")), "unselected course leaked into the schedule");
        assertFalse(text.contains(flatten("DCIT 201")), "unselected course leaked into the schedule");
        assertTrue(text.contains(flatten("Data Structures And Algorithms")), "course name missing");
    }

    @Test
    @DisplayName("the PDF carries the agreed columns, mode of writing included")
    void rendersTheAgreedColumns() throws Exception {
        MvcResult result = mvc.perform(post("/timetable/generate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"courseCodes": ["DCIT 204", "UGRC 110"]}
                                """))
                .andExpect(status().isOk())
                .andReturn();

        String text = textOf(result);

        // Sentence case since the redesign: capitals for labels were shouting.
        for (String heading : List.of("Date", "Time", "Course", "Course title", "Mode")) {
            assertTrue(text.contains(flatten(heading)), "column missing: " + heading);
        }
        // The master timetable carries no venue, so the column is not rendered.
        assertFalse(text.toLowerCase().contains("venue"), "venue column should be off the table");
        // SESSION was dropped: it printed MORNING beside 7:30 AM, which is the
        // same fact twice, and the width reads better spent on the title.
        assertFalse(text.toLowerCase().contains("session"), "session column should be off the table");
        // The day and the date read as one cell.
        assertTrue(text.contains(flatten("Tue, 15 Dec 2026")), "day and date not joined");
        assertTrue(text.contains(flatten("Take Home")), "exam mode missing");
        assertTrue(text.contains(flatten("Online")), "exam mode missing");
    }

    @Test
    @DisplayName("the generated PDF is landscape")
    void generatesLandscapePages() throws Exception {
        MvcResult result = mvc.perform(post("/timetable/generate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"courseCodes": ["DCIT 204"]}
                                """))
                .andExpect(status().isOk())
                .andReturn();

        try (org.apache.pdfbox.pdmodel.PDDocument document = org.apache.pdfbox.Loader.loadPDF(
                result.getResponse().getContentAsByteArray())) {
            org.apache.pdfbox.pdmodel.common.PDRectangle box =
                    document.getPage(0).getMediaBox();
            assertTrue(box.getWidth() > box.getHeight(),
                    "expected landscape, got %.0f x %.0f".formatted(box.getWidth(), box.getHeight()));
        }
    }

    @Test
    @DisplayName("the preview lists the same sittings the PDF will contain")
    void previewsTheSchedule() throws Exception {
        mvc.perform(post("/timetable/preview")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"courseCodes": ["DCIT 204", "UGRC 110"]}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.exams.length()").value(2))
                // UGRC 110 sits on the 14th, DCIT 204 on the 15th -- date order, as the PDF has it.
                .andExpect(jsonPath("$.exams[0].courseCode").value("UGRC 110"))
                .andExpect(jsonPath("$.exams[0].courseName").value("Academic Writing"))
                .andExpect(jsonPath("$.exams[0].examDate").value("2026-12-14"))
                .andExpect(jsonPath("$.exams[0].startTime").value("07:30:00"))
                .andExpect(jsonPath("$.exams[0].endTime").value("09:30:00"))
                .andExpect(jsonPath("$.exams[0].mode").value("Online"))
                .andExpect(jsonPath("$.exams[0].venue").doesNotExist())
                .andExpect(jsonPath("$.exams[1].courseCode").value("DCIT 204"))
                .andExpect(jsonPath("$.exams[1].mode").value("Take Home"))
                .andExpect(jsonPath("$.notFound.length()").value(0));
    }

    @Test
    @DisplayName("the preview names the courses the timetable has nothing for")
    void previewReportsMissingCourses() throws Exception {
        mvc.perform(post("/timetable/preview")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"courseCodes": ["dcit204", "DCIT 999"]}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.exams.length()").value(1))
                .andExpect(jsonPath("$.exams[0].courseCode").value("DCIT 204"))
                .andExpect(jsonPath("$.notFound[0]").value("DCIT 999"));
    }

    @Test
    @DisplayName("previewing with nothing selected is a bad request")
    void previewRejectsEmptySelection() throws Exception {
        mvc.perform(post("/timetable/preview")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"courseCodes": []}
                                """))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("earlier exams come first in the generated PDF")
    void ordersTheScheduleByDate() throws Exception {
        MvcResult result = mvc.perform(post("/timetable/generate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"courseCodes": ["DCIT 204", "DCIT 205", "UGRC 110"]}
                                """))
                .andExpect(status().isOk())
                .andReturn();

        String text = textOf(result);

        // UGRC 110 sits on the 14th at 7:30, DCIT 205 on the 14th at 11:30, DCIT 204 on the 15th.
        assertTrue(text.indexOf(flatten("UGRC 110")) < text.indexOf(flatten("DCIT 205")),
                "same-day slots out of order");
        assertTrue(text.indexOf(flatten("DCIT 205")) < text.indexOf(flatten("DCIT 204")),
                "days out of order");
    }

    @Test
    @DisplayName("a hand-typed course code still matches")
    void toleratesLooselyTypedCodes() throws Exception {
        MvcResult result = mvc.perform(post("/timetable/generate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"courseCodes": ["dcit204"]}
                                """))
                .andExpect(status().isOk())
                .andReturn();

        assertTrue(textOf(result).contains(flatten("DCIT 204")));
    }

    @Test
    @DisplayName("courses that are not on the timetable are called out on the PDF")
    void flagsCoursesMissingFromTheTimetable() throws Exception {
        MvcResult result = mvc.perform(post("/timetable/generate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"courseCodes": ["DCIT 204", "DCIT 999"]}
                                """))
                .andExpect(status().isOk())
                .andReturn();

        String text = textOf(result);
        assertTrue(text.contains(flatten("Not on the timetable")), "missing-course note absent");
        assertTrue(text.contains(flatten("DCIT 999")));
    }

    @Test
    @DisplayName("a course examined twice puts both sittings on the schedule until one is chosen")
    void offersBothSittingsUntilOneIsChosen() throws Exception {
        // Silence is not a choice. Guessing would put a date on the PDF that
        // nobody picked; showing both is what prompts the student to pick.
        mvc.perform(post("/timetable/preview")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"courseCodes": ["UGRC 150"]}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.exams.length()").value(2))
                .andExpect(jsonPath("$.alternatives.length()").value(0));
    }

    @Test
    @DisplayName("choosing a sitting narrows that course and leaves the others alone")
    void narrowsAChosenCourseOnly() throws Exception {
        String preview = mvc.perform(post("/timetable/preview")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"courseCodes": ["UGRC 150", "DCIT 204"]}
                                """))
                .andReturn().getResponse().getContentAsString();

        // The second UGRC 150 sitting: the 15th, not the 14th.
        long second = sittingId(preview, "2026-12-15");

        mvc.perform(post("/timetable/preview")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"courseCodes": ["UGRC 150", "DCIT 204"], "sittingIds": [%d]}
                                """.formatted(second)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.exams.length()").value(2))
                .andExpect(jsonPath("$.exams[?(@.courseCode == 'UGRC 150')].examDate")
                        .value("2026-12-15"))
                // DCIT 204 was never in question, so it is untouched.
                .andExpect(jsonPath("$.exams[?(@.courseCode == 'DCIT 204')].examDate")
                        .value("2026-12-15"))
                // The sitting ruled out comes back, so the choice can be undone.
                .andExpect(jsonPath("$.alternatives.length()").value(1))
                .andExpect(jsonPath("$.alternatives[0].courseCode").value("UGRC 150"))
                .andExpect(jsonPath("$.alternatives[0].examDate").value("2026-12-14"));
    }

    @Test
    @DisplayName("the generated PDF carries the chosen sitting and not the other")
    void writesOnlyTheChosenSitting() throws Exception {
        String preview = mvc.perform(post("/timetable/preview")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"courseCodes": ["UGRC 150"]}
                                """))
                .andReturn().getResponse().getContentAsString();

        MvcResult result = mvc.perform(post("/timetable/generate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"courseCodes": ["UGRC 150"], "sittingIds": [%d]}
                                """.formatted(sittingId(preview, "2026-12-14"))))
                .andExpect(status().isOk())
                .andReturn();

        String text = textOf(result);
        assertTrue(text.contains(flatten("14 Dec 2026")), "the chosen sitting is missing");
        assertFalse(text.contains(flatten("15 Dec 2026")), "the sitting ruled out is still there");
        assertFalse(text.contains(flatten("Two sittings are listed")), "warned about a choice already made");
    }

    @Test
    @DisplayName("a course examined twice, with no sitting chosen, is printed with both and a warning")
    void warnsAboutAnUnchosenSitting() throws Exception {
        MvcResult result = mvc.perform(post("/timetable/generate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"courseCodes": ["UGRC 150"]}
                                """))
                .andExpect(status().isOk())
                .andReturn();

        String text = textOf(result);
        assertTrue(text.contains(flatten("Mon, 14 Dec 2026")), "the first sitting is missing");
        assertTrue(text.contains(flatten("Tue, 15 Dec 2026")), "the second sitting is missing");
        assertTrue(text.contains(flatten("Two sittings are listed for UGRC 150")), "no warning");
        // One paper, sat on one of two days: not two papers.
        assertTrue(text.contains(flatten("1 paper, 14 Dec to 15 Dec 2026")), "summary line wrong");
    }

    @Test
    @DisplayName("the PDF says whose schedule it is: institution, programme and level, semester")
    void printsTheLetterhead() throws Exception {
        MvcResult result = mvc.perform(post("/timetable/generate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"courseCodes": ["DCIT 204"],
                                 "header": {"college": "College of Basic and Applied Sciences",
                                            "school": "School of Physical and Mathematical Sciences",
                                            "programme": "BSc Computer Science",
                                            "period": "First Semester, 2026/2027", "level": 200}}
                                """))
                .andExpect(status().isOk())
                .andReturn();

        String text = textOf(result);
        assertTrue(text.contains(flatten("University of Ghana")), "university missing");
        assertTrue(text.contains(flatten(
                "College of Basic and Applied Sciences, School of Physical and Mathematical Sciences")),
                "college and school missing");
        assertTrue(text.contains(flatten("BSc Computer Science, Level 200")), "programme and level missing");
        assertTrue(text.contains(flatten("First Semester, 2026/2027")), "semester missing");
        assertTrue(text.contains(flatten("1 paper, on 15 Dec 2026")), "summary line wrong");
    }

    /** The id of the UGRC 150 sitting on a given date, read out of a preview. */
    private static long sittingId(String previewJson, String date) {
        com.jayway.jsonpath.DocumentContext json = com.jayway.jsonpath.JsonPath.parse(previewJson);
        return ((Number) json.read(
                "$.exams[?(@.courseCode == 'UGRC 150' && @.examDate == '" + date + "')].id",
                List.class).getFirst()).longValue();
    }

    @Test
    @DisplayName("a student can move a sitting, and the schedule reorders around it")
    void movesASitting() throws Exception {
        String preview = mvc.perform(post("/timetable/preview")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"courseCodes": ["UGRC 110", "DCIT 204"]}
                                """))
                .andReturn().getResponse().getContentAsString();
        long ugrc = ((Number) com.jayway.jsonpath.JsonPath.parse(preview)
                .read("$.exams[?(@.courseCode == 'UGRC 110')].id", List.class)
                .getFirst()).longValue();

        // UGRC 110 is published on the 14th, before DCIT 204 on the 15th. Moved
        // to the 16th it has to fall to the bottom, or the "next exam" the page
        // reads off the top of this list would be a date the student has moved.
        mvc.perform(post("/timetable/preview")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"courseCodes": ["UGRC 110", "DCIT 204"],
                                 "overrides": [{"sittingId": %d, "examDate": "2026-12-16",
                                                "startTime": "14:00"}]}
                                """.formatted(ugrc)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.exams[0].courseCode").value("DCIT 204"))
                .andExpect(jsonPath("$.exams[1].courseCode").value("UGRC 110"))
                .andExpect(jsonPath("$.exams[1].examDate").value("2026-12-16"))
                .andExpect(jsonPath("$.exams[1].startTime").value("14:00:00"))
                // The session follows the time it was moved to.
                .andExpect(jsonPath("$.exams[1].session").value("AFTERNOON"))
                .andExpect(jsonPath("$.exams[1].adjusted").value(true))
                .andExpect(jsonPath("$.exams[0].adjusted").value(false));
    }

    @Test
    @DisplayName("a moved sitting reaches the PDF, flagged as the student's own")
    void writesAMovedSittingAsTheirs() throws Exception {
        String preview = mvc.perform(post("/timetable/preview")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"courseCodes": ["DCIT 204"]}
                                """))
                .andReturn().getResponse().getContentAsString();
        long sitting = ((Number) com.jayway.jsonpath.JsonPath.parse(preview)
                .read("$.exams[0].id", Object.class)).longValue();

        MvcResult result = mvc.perform(post("/timetable/generate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"courseCodes": ["DCIT 204"],
                                 "overrides": [{"sittingId": %d, "examDate": "2026-12-21"}]}
                                """.formatted(sitting)))
                .andExpect(status().isOk())
                .andReturn();

        String text = textOf(result);
        assertTrue(text.contains(flatten("21 Dec 2026")), "the moved date is missing");
        assertFalse(text.contains(flatten("15 Dec 2026")), "the published date is still there");
        // Nothing on the page should let a hand-edited date pass for the official one.
        assertTrue(text.contains(flatten("You changed this date or time yourself")),
                "the PDF does not say the row was edited");
    }

    @Test
    @DisplayName("changing only the date leaves the published time alone")
    void anOverrideOnlyChangesWhatItNames() throws Exception {
        String preview = mvc.perform(post("/timetable/preview")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"courseCodes": ["DCIT 204"]}
                                """))
                .andReturn().getResponse().getContentAsString();
        long sitting = ((Number) com.jayway.jsonpath.JsonPath.parse(preview)
                .read("$.exams[0].id", Object.class)).longValue();

        mvc.perform(post("/timetable/preview")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"courseCodes": ["DCIT 204"],
                                 "overrides": [{"sittingId": %d, "examDate": "2026-12-21"}]}
                                """.formatted(sitting)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.exams[0].examDate").value("2026-12-21"))
                .andExpect(jsonPath("$.exams[0].startTime").value("07:30:00"));
    }

    @Test
    @DisplayName("a registration that is not a PDF is refused")
    void rejectsNonPdfUploads() throws Exception {
        MockMultipartFile notAPdf = new MockMultipartFile(
                "file", "registration.docx", "application/msword", "not a pdf".getBytes());

        mvc.perform(multipart("/registration/upload").file(notAPdf))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    @DisplayName("nobody can replace the timetable over HTTP")
    void hasNoTimetableUpload() throws Exception {
        MockMultipartFile pdf = new MockMultipartFile(
                "file", "master-timetable.pdf", MediaType.APPLICATION_PDF_VALUE,
                SampleTimetablePdf.bytes());

        mvc.perform(multipart("/timetable/upload").file(pdf))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("the deployed app does not publish its OpenAPI document")
    void keepsTheApiDocumentLocal() throws Exception {
        mvc.perform(get("/v3/api-docs")).andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("a request for an absurd number of courses is refused, saying why")
    void capsTheSelection() throws Exception {
        String codes = java.util.stream.IntStream.range(0, 61)
                .mapToObj(i -> "\"DCIT%03d\"".formatted(i))
                .collect(java.util.stream.Collectors.joining(","));

        mvc.perform(post("/timetable/preview")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"courseCodes\": [" + codes + "]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("That's too many courses for one schedule"));
    }

    @Test
    @DisplayName("a letterhead line too long to print is refused")
    void capsTheLetterhead() throws Exception {
        mvc.perform(post("/timetable/generate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"courseCodes": ["DCIT 204"],
                                 "header": {"university": "", "college": "", "school": "",
                                            "programme": "%s", "period": "", "level": 200}}
                                """.formatted("X".repeat(161))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail")
                        .value("That's too long to print at the top of the schedule"));
    }

    @Test
    @DisplayName("a malformed request gets a readable answer")
    void explainsAnUnreadableRequest() throws Exception {
        mvc.perform(post("/timetable/preview")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"courseCodes": ["DCIT 204"],
                                 "overrides": [{"sittingId": 1, "examDate": "next tuesday"}]}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("The request could not be read."));
    }

    @Test
    @DisplayName("generating with no courses selected is a bad request")
    void rejectsEmptySelection() throws Exception {
        mvc.perform(post("/timetable/generate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"courseCodes": []}
                                """))
                .andExpect(status().isBadRequest());
    }

    /**
     * The generated PDF read back as text, with whitespace removed.
     * <p>
     * PDFBox reconstructs text from glyph positions, so it sprinkles stray spaces
     * into proportional type ("P ersonal"). Those artefacts are in the reader, not
     * the document, so assertions ignore whitespace entirely.
     */
    private static String textOf(MvcResult result) throws Exception {
        return flatten(PdfTextExtractor.extract(result.getResponse().getContentAsByteArray()));
    }

    private static String flatten(String text) {
        return text.replaceAll("\\s+", "");
    }
}
