package com.richmond.examscheduler.support;

import org.openpdf.text.Document;
import org.openpdf.text.Font;
import org.openpdf.text.FontFactory;
import org.openpdf.text.PageSize;
import org.openpdf.text.Paragraph;
import org.openpdf.text.pdf.PdfWriter;

import java.io.ByteArrayOutputStream;

/**
 * Builds a stand-in master timetable PDF for tests, laid out the way UG's is:
 * a date heading, a session time, then the courses sitting in that slot, each
 * with its venue and how the paper is sat.
 *
 * <p>{@code UGRC 150} is examined twice, as the real Critical Thinking paper is
 * -- it runs for more than one cohort, and a student sits one of the sittings.
 *
 * <p>Courier keeps the column gaps intact through text extraction, which is what
 * the parser reads them from.
 */
public final class SampleTimetablePdf {

    private static final Font MONO = FontFactory.getFont(FontFactory.COURIER, 10);

    private static final String[] LINES = {
            "UNIVERSITY OF GHANA",
            "FIRST SEMESTER EXAMINATION TIMETABLE 2026/2027",
            "",
            "COURSE CODE   COURSE TITLE                          VENUE        MODE OF WRITING",
            "",
            "MONDAY, 14TH DECEMBER, 2026",
            "7:30AM - 9:30AM",
            "DCIT 201      Introduction to Computer Science      JQB 12       Written",
            "UGRC 110      Academic Writing                      NNB 3        Online",
            "UGRC 150      Critical Thinking                     Great Hall   Written",
            "11:30AM - 1:30PM",
            "DCIT 205      Programming Fundamentals              JQB 12       Written",
            "",
            "TUESDAY, 15TH DECEMBER, 2026",
            "7:30AM - 9:30AM",
            "MATH 122      Calculus II                           Great Hall   Written",
            "DCIT 204      Data Structures And Algorithms        JQB 12       Take Home",
            "11:30AM - 1:30PM",
            "UGRC 150      Critical Thinking                     NNB 3        Written",
            "",
            "Page 1 of 1",
    };

    private SampleTimetablePdf() {
    }

    public static byte[] bytes() {
        Document document = new Document(PageSize.A4, 36, 36, 36, 36);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            PdfWriter.getInstance(document, out);
            document.open();
            for (String line : LINES) {
                document.add(new Paragraph(line.isEmpty() ? " " : line, MONO));
            }
            document.close();
        } catch (Exception e) {
            throw new IllegalStateException("Could not build the sample timetable", e);
        }
        return out.toByteArray();
    }
}
