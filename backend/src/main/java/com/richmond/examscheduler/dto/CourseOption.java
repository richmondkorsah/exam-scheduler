package com.richmond.examscheduler.dto;

/**
 * One selectable course in the picker.
 *
 * @param courseCode e.g. {@code DCIT 204}
 * @param courseName title, when the source PDF carried one
 * @param sittings   how many rows this course has (usually one)
 */
public record CourseOption(String courseCode, String courseName, int sittings) {
}
