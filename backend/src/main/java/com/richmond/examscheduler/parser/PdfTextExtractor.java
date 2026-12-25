package com.richmond.examscheduler.parser;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.contentstream.operator.Operator;
import org.apache.pdfbox.cos.COSBase;
import org.apache.pdfbox.cos.COSNumber;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.util.Matrix;
import org.apache.pdfbox.util.Vector;

import java.awt.geom.GeneralPath;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.io.IOException;
import java.util.List;

/**
 * Pulls the selectable text out of a PDF, preserving column gaps.
 */
public final class PdfTextExtractor {

    private PdfTextExtractor() {
    }

    public static String extract(byte[] pdf) throws IOException {
        return extract(pdf, Integer.MAX_VALUE);
    }

    /**
     * The text of the first {@code maxPages} pages only. For a document that is
     * known to be short, so that a long one sent in its place costs no more to
     * read than a short one.
     */
    public static String extract(byte[] pdf, int maxPages) throws IOException {
        try (PDDocument document = Loader.loadPDF(pdf)) {
            PDFTextStripper stripper = new PDFTextStripper();
            configure(stripper, maxPages);
            return stripper.getText(document);
        }
    }

    /**
     * The text of a spreadsheet exported to PDF, row by row, leaving out what a
     * cell's clip hides above or below it.
     *
     * <p>The export keeps the whole text of a cell even when the row is too short
     * to show it. The overflow is clipped on the page, but plain extraction still
     * returns it, at the height of the row above. There it collides with that
     * row's own text letter by letter: UG's 2026/27 first semester timetable gives
     * "TINRTARUOM. TAO A ANFDR..." for a course a reader sees as "TRAUMA AND
     * EMERGENCY NURSING".
     *
     * <p>What a clip hides to the side is kept. It stays on its own line, in
     * reading order, and can be the part that matters: the same timetable's
     * "CLAS101/111" shows only as far as "CLAS101/11" in its narrow code cell.
     */
    public static String extractRows(byte[] pdf) throws IOException {
        try (PDDocument document = Loader.loadPDF(pdf)) {
            PDFTextStripper stripper = new RowTextStripper();
            configure(stripper, Integer.MAX_VALUE);
            return stripper.getText(document);
        }
    }

    private static void configure(PDFTextStripper stripper, int maxPages) {
        // Without this, PDFBox emits text in drawing order, which scrambles tables.
        stripper.setSortByPosition(true);
        stripper.setEndPage(maxPages);
    }

    public static int pageCount(byte[] pdf) throws IOException {
        try (PDDocument document = Loader.loadPDF(pdf)) {
            return document.getNumberOfPages();
        }
    }

    /**
     * Drops each glyph whose centre is above or below the current clipping path.
     *
     * <p>{@link PDFTextStripper} reads only text and graphics-state operators.
     * It never sees a clip being set, so its clipping path is always the whole
     * page. This follows the rectangles a spreadsheet clips each cell to
     * ({@code x y w h re W n}), which is all the clipping such a document does.
     * A clip built from any other path is left out: the glyphs under it stay in,
     * as they would without this class.
     *
     * <p>The test is made on the glyph's matrix rather than on the finished text
     * positions because the matrix and the clip are both in the page's user
     * space. Text positions are shifted to the crop box.
     */
    private static final class RowTextStripper extends PDFTextStripper {

        /** The path under construction, in user space; null once it is not a plain rectangle set. */
        private GeneralPath path = new GeneralPath();
        private boolean clipPending;

        @Override
        protected void processOperator(Operator operator, List<COSBase> operands) throws IOException {
            switch (operator.getName()) {
                case "re" -> appendRectangle(operands);
                case "m", "l", "c", "v", "y", "h" -> path = null;
                case "W", "W*" -> clipPending = true;
                case "n", "f", "F", "f*", "S", "s", "B", "B*", "b", "b*" -> endPath();
                default -> {
                }
            }
            super.processOperator(operator, operands);
        }

        private void appendRectangle(List<COSBase> operands) {
            if (path == null || operands.size() < 4
                    || !operands.stream().limit(4).allMatch(COSNumber.class::isInstance)) {
                path = null;
                return;
            }
            float x = ((COSNumber) operands.get(0)).floatValue();
            float y = ((COSNumber) operands.get(1)).floatValue();
            float w = ((COSNumber) operands.get(2)).floatValue();
            float h = ((COSNumber) operands.get(3)).floatValue();
            Matrix ctm = getGraphicsState().getCurrentTransformationMatrix();
            Point2D.Float p0 = ctm.transformPoint(x, y);
            Point2D.Float p1 = ctm.transformPoint(x + w, y);
            Point2D.Float p2 = ctm.transformPoint(x + w, y + h);
            Point2D.Float p3 = ctm.transformPoint(x, y + h);
            path.moveTo(p0.x, p0.y);
            path.lineTo(p1.x, p1.y);
            path.lineTo(p2.x, p2.y);
            path.lineTo(p3.x, p3.y);
            path.closePath();
        }

        /** A path is used up by whatever paints it; a pending clip takes effect here. */
        private void endPath() {
            if (clipPending && path != null) {
                getGraphicsState().intersectClippingPath(path);
            }
            clipPending = false;
            path = new GeneralPath();
        }

        @Override
        protected void showGlyph(Matrix glyph, PDFont font, int code, Vector displacement)
                throws IOException {
            Rectangle2D clip = getGraphicsState().getCurrentClippingPath().getBounds2D();
            // A third of the font size above the baseline: inside any letter,
            // and clear of a cell border the baseline may sit on.
            double y = glyph.getTranslateY() + glyph.getScalingFactorY() / 3;
            if (y >= clip.getMinY() && y <= clip.getMaxY()) {
                super.showGlyph(glyph, font, code, displacement);
            }
        }
    }
}
