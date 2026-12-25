import type { CourseOption, ScheduledExam } from '@/types'

/*
 * Formatting lives here rather than in the components because the page and the
 * generated PDF must agree to the character. These mirror
 * PersonalSchedulePdfWriter.
 */

/*
 * Spelled out rather than taken from Intl. `Intl.DateTimeFormat` with a short
 * month renders September as "Sept", while Java's `MMM` renders "Sep" — and the
 * exact abbreviation shifts with the browser's ICU version. Since the page has
 * to read identically to the PDF, both ends use a fixed table.
 */
const WEEKDAYS = ['Sun', 'Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat']
const MONTHS = [
  'Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun',
  'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec',
]

/**
 * Reads an ISO date as a local date.
 *
 * `new Date('2026-08-29')` is parsed as UTC midnight, which lands on the 28th
 * anywhere west of Greenwich — Accra is on UTC, but a student opening this
 * abroad is not.
 */
export function parseIsoDate(iso: string): Date {
  const [year, month, day] = iso.split('-').map(Number)
  return new Date(year, month - 1, day)
}

/** "Sat, 29 Aug 2026" — the day and the date as one thing. */
export function formatDate(iso: string): string {
  const date = parseIsoDate(iso)
  return `${WEEKDAYS[date.getDay()]}, ${formatDateShort(iso)}`
}

/** "29 Aug 2026", for spans where the weekday is noise. */
export function formatDateShort(iso: string): string {
  const date = parseIsoDate(iso)
  return `${date.getDate()} ${MONTHS[date.getMonth()]} ${date.getFullYear()}`
}

/** "7:30 AM". */
export function formatTime(iso: string): string {
  const [hours, minutes] = iso.split(':').map(Number)
  const suffix = hours < 12 ? 'AM' : 'PM'
  const hour = hours % 12 === 0 ? 12 : hours % 12
  return `${hour}:${String(minutes).padStart(2, '0')} ${suffix}`
}

/**
 * The sitting time. UG publishes a start only, so this is usually one time; a
 * timetable that gives both still reads as a range.
 */
export function formatSlot(start: string | null, end: string | null): string {
  if (!start && !end) return '—'
  if (!end) return formatTime(start!)
  if (!start) return `until ${formatTime(end)}`
  return `${formatTime(start)} – ${formatTime(end)}`
}

/**
 * The comparison form of a course code, mirroring TimetableTokens.codeKey.
 *
 * The same course is spelled DCIT204 on the timetable and the registration, and
 * DCIT 204 or dcit-204 when typed by hand, so a selection made one way would not
 * show as ticked another way. Selections are held in this form, and the server
 * normalises the same way on receipt.
 */
export function codeKey(code: string | undefined | null): string {
  // Tolerates a missing code rather than throwing: this is called while
  // mapping over a server payload, and one absent field should not take the
  // whole page down with it.
  return (code ?? '').toUpperCase().replace(/[^A-Z0-9]/g, '')
}

/** Whether the paper is sat online, for the mark beside its exam mode. */
export function isOnline(mode: string | null): boolean {
  return /online|sakai|remote|virtual/i.test(mode ?? '')
}

/** Whole days from today until the exam; negative once it has passed. */
export function daysUntil(iso: string): number {
  const today = new Date()
  today.setHours(0, 0, 0, 0)
  const target = parseIsoDate(iso)
  return Math.round((target.getTime() - today.getTime()) / 86_400_000)
}

/** The soonest exam that has not already happened. */
export function nextExam(exams: ScheduledExam[]): ScheduledExam | null {
  return exams.find((exam) => daysUntil(exam.examDate) >= 0) ?? null
}

/** "in 3 days", "today", "tomorrow", "passed". */
export function relativeDay(iso: string): string {
  const days = daysUntil(iso)
  if (days < 0) return 'passed'
  if (days === 0) return 'today'
  if (days === 1) return 'tomorrow'
  return `in ${days} days`
}

const WEEKDAYS_LONG = [
  'Sunday', 'Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday',
]
const MONTHS_LONG = [
  'January', 'February', 'March', 'April', 'May', 'June',
  'July', 'August', 'September', 'October', 'November', 'December',
]

/** "Wednesday 3 February", for a sentence. The PDF never prints this form. */
export function formatDateLong(iso: string): string {
  const date = parseIsoDate(iso)
  return `${WEEKDAYS_LONG[date.getDay()]} ${date.getDate()} ${MONTHS_LONG[date.getMonth()]}`
}

/** "23 Jan to 14 Feb 2027", or with both years when they differ. */
export function formatDateRange(first: string, last: string): string {
  const a = parseIsoDate(first)
  const b = parseIsoDate(last)
  const start =
    a.getFullYear() === b.getFullYear()
      ? `${a.getDate()} ${MONTHS[a.getMonth()]}`
      : formatDateShort(first)
  return `${start} to ${formatDateShort(last)}`
}

/**
 * A real course code from the loaded timetable, for "e.g." text.
 *
 * Examples used to be typed in, and the one typed in (DCIT204) stopped being on
 * the timetable the next semester. This takes the first ordinary course, one
 * with a title and a single sitting, that the student has not already ticked,
 * so it always names something a search will find.
 */
export function exampleCourse(courses: CourseOption[], selected?: Set<string>): CourseOption | null {
  const ordinary = (course: CourseOption) =>
    /^[A-Z]{4}\d{3}$/.test(course.courseCode) &&
    !!course.courseName &&
    course.sittings === 1 &&
    !selected?.has(codeKey(course.courseCode))
  return courses.find(ordinary) ?? courses[0] ?? null
}

/** Title words that would match half the timetable, so say nothing. */
const FILLER = new Set([
  'introduction', 'introductory', 'principles', 'fundamentals', 'general',
  'advanced', 'elementary', 'basic', 'topics', 'studies', 'special',
])

/** One word of a course's title to search by, e.g. "biology". */
export function exampleTitleWord(course: CourseOption | null): string {
  const words = (course?.courseName ?? '')
    .toLowerCase()
    .split(/[^a-z]+/)
    .filter((word) => word.length >= 5 && !FILLER.has(word))
  return words.sort((a, b) => b.length - a.length)[0] ?? ''
}

/**
 * The timetable's own name for the semester, as the PDF prints it under the
 * summary: "2026/27 First Semester, provisional timetable".
 *
 * Taken from the timetable on the server rather than from a registration,
 * which may be a year old and would otherwise put last year's semester on
 * this year's papers.
 */
export function periodLine(title: string, provisional: boolean): string {
  const cased = title.replace(/\b([a-z])/g, (letter) => letter.toUpperCase())
  return provisional ? `${cased}, provisional timetable` : cased
}
