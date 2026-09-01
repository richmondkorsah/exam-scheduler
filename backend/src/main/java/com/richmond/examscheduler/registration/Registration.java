package com.richmond.examscheduler.registration;

import java.util.List;

/**
 * What a student's Proof of Registration says they are sitting.
 *
 * <p>This is the authoritative answer to "which exams are mine". A handbook can
 * only say what a programme prescribes, which is a different question and one
 * with a worse answer: it cannot know about a resit, a deferred paper, a course
 * taken outside the programme, or one dropped after registration.
 *
 * @param studentNumber as printed; used to label the output, never to look
 *                      anything up
 * @param studentName   as printed
 * @param school        from "Faculty", as printed: {@code SCH. OF PHYSICAL & MATH. SC.}
 * @param qualification from "Qualification", as printed and often truncated
 * @param level         100-400, from "Period of Study", or 0 when absent
 * @param semester      1 or 2, from "Block", or 0 when absent
 * @param academicYear  from "Year", or 0 when absent
 * @param courses       the registered courses, in the order printed
 */
public record Registration(String studentNumber, String studentName,
                           String school, String qualification,
                           int level, int semester, int academicYear,
                           List<RegisteredCourse> courses) {

    /**
     * One registered course.
     *
     * @param code  the course code, spaces removed, e.g. {@code DCIT204}
     * @param title as printed -- <b>often truncated</b>. The portal cuts titles
     *              to fit its column: "INTRODUCTION TO REGRESSION AND TIME
     *              SERIES AN". Display the timetable's title instead; this one
     *              is only useful for showing the student what their own
     *              document said.
     */
    public record RegisteredCourse(String code, String title) {
    }

    /** The codes, for looking up sittings. */
    public List<String> courseCodes() {
        return courses.stream().map(RegisteredCourse::code).toList();
    }
}
