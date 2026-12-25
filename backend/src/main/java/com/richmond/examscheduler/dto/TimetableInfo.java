package com.richmond.examscheduler.dto;

import java.time.LocalDate;

/**
 * What the page says about the timetable before anyone picks a course: which
 * one it is, the days it covers and how big a registration it will read.
 *
 * <p>Each of these used to be written into the frontend as well as here, and
 * each had already gone stale once: the upload limit, the example course code,
 * the semester. Asked for instead, they change with the deploy that changes
 * them.
 *
 * @param institution      whose timetable it is, as the PDF prints it at the top
 * @param title            the timetable as a student names it, e.g. "2026/27 first semester"
 * @param provisional      the university has not yet confirmed it
 * @param firstDate        the day of the first paper
 * @param lastDate         the day of the last
 * @param courses          courses on it
 * @param sittings         papers on it, a course sat twice counting twice
 * @param uploadLimitBytes the largest registration PDF the server accepts
 */
public record TimetableInfo(
        String institution,
        String title,
        boolean provisional,
        LocalDate firstDate,
        LocalDate lastDate,
        int courses,
        int sittings,
        long uploadLimitBytes) {
}
