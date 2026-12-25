package com.richmond.examscheduler.parser;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Reading a spreadsheet export the way its rows show it, on a page drawn the way
 * Excel draws a cell: clip to the cell, then write the text.
 */
class PdfTextExtractorTest {

    @Test
    @DisplayName("text a cell's clip hides above it is left out, and text it hides to the side is kept")
    void dropsOverflowOntoOtherRowsOnly() throws IOException {
        byte[] pdf = page();

        String rows = PdfTextExtractor.extractRows(pdf);
        assertTrue(rows.contains("TRAUMA AND EMERGENCY NURSING"), rows);
        assertFalse(rows.contains("INTRO. TO AFRICAN STUDIES"), rows);
        assertTrue(rows.contains("CLAS101/111"), rows);

        // Plain extraction has no idea a clip was set.
        assertTrue(PdfTextExtractor.extract(pdf).contains("INTRO. TO AFRICAN STUDIES"));
    }

    /**
     * A row 20pt tall at y=700 whose cell holds a line that overflows upwards,
     * and a narrow code cell at y=600 whose last digit runs past its right edge.
     */
    private static byte[] page() throws IOException {
        PDType1Font font = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
        try (PDDocument document = new PDDocument()) {
            PDPage page = new PDPage(PDRectangle.LETTER);
            document.addPage(page);
            try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                cell(content, font, 100, 700, 300, 20, 105, 705, "TRAUMA AND EMERGENCY NURSING");
                // Two lines up: entirely above the cell, as in the real document.
                cell(content, font, 100, 700, 300, 20, 105, 728, "INTRO. TO AFRICAN STUDIES");
                cell(content, font, 100, 600, 52, 20, 102, 605, "CLAS101/111");
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            document.save(out);
            return out.toByteArray();
        }
    }

    private static void cell(PDPageContentStream content, PDType1Font font,
                             float x, float y, float width, float height,
                             float textX, float textY, String text) throws IOException {
        content.saveGraphicsState();
        content.addRect(x, y, width, height);
        content.clip();
        content.beginText();
        content.setFont(font, 9);
        content.newLineAtOffset(textX, textY);
        content.showText(text);
        content.endText();
        content.restoreGraphicsState();
    }
}
