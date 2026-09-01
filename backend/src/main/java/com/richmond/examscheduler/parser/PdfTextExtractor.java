package com.richmond.examscheduler.parser;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;

import java.io.IOException;

/**
 * Pulls the selectable text out of a PDF, preserving column gaps.
 */
public final class PdfTextExtractor {

    private PdfTextExtractor() {
    }

    public static String extract(byte[] pdf) throws IOException {
        try (PDDocument document = Loader.loadPDF(pdf)) {
            PDFTextStripper stripper = new PDFTextStripper();
            // Without this, PDFBox emits text in drawing order, which scrambles tables.
            stripper.setSortByPosition(true);
            return stripper.getText(document);
        }
    }

    public static int pageCount(byte[] pdf) throws IOException {
        try (PDDocument document = Loader.loadPDF(pdf)) {
            return document.getNumberOfPages();
        }
    }
}
