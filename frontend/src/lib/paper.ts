import { codeKey } from '@/lib/schedule'
import type { ScheduledExam } from '@/types'

/*
 * How a paper's own words are shown on the page.
 *
 * The master timetable prints every title and session in capitals because it
 * is a 37-page grid set for a notice board. On a phone at night a list of
 * shouted titles is harder to read and harder to tell apart, so the page sets
 * them in the case a person would write them. The PDF keeps the timetable's own,
 * so it can be checked word for word against the official notice board.
 */

/** Joining words that stay lower case inside a title. */
const SMALL_WORDS = new Set([
  'a', 'an', 'and', 'as', 'at', 'by', 'for', 'from', 'in', 'into', 'of', 'on',
  'or', 'the', 'to', 'via', 'with',
])

/** Course numbering: "Academic Writing II". Kept in capitals. */
const ROMAN = /^(?:I{1,3}|IV|V|VI{1,3}|IX|X)$/

/**
 * Abbreviations that are read letter by letter, so stay in capitals. IT is
 * among them: in a course title it is information technology, never the word.
 */
const ACRONYMS = new Set([
  'AIDS', 'AU', 'DNA', 'ECOWAS', 'EU', 'GIS', 'GPS', 'HIV', 'ICT', 'ICTS', 'IT', 'NGO',
  'RNA', 'SQL', 'UG', 'UGRC', 'UK', 'UN', 'USA',
])

/**
 * A timetable title in title case: "MULTI MEDIA AND WEB DESIGN" becomes
 * "Multi Media and Web Design".
 *
 * Title case rather than sentence case, because sentence case has to guess
 * which words are names, and "History of ghana" is the result of guessing
 * wrong. Title case gets Ghana, French and Akan right without knowing them.
 * A title that is already in mixed case is left as the timetable wrote it.
 */
export function displayTitle(title: string | null | undefined): string | null {
  const text = title?.trim()
  if (!text) return null
  if (text !== text.toUpperCase()) return text

  let first = true
  return text.replace(/[A-Z][A-Z']*/g, (word, offset: number) => {
    const before = text[offset - 1] ?? ''
    const after = text[offset + word.length] ?? ''
    const isFirst = first
    first = false
    // Part of a code or a figure, like STAT455 or 3D. A long word after a
    // figure is a title the timetable ran into a code ("111CIVILISATIONS").
    if (/\d/.test(after) || (/\d/.test(before) && word.length <= 2)) return word
    if (ACRONYMS.has(word) || ROMAN.test(word)) return word
    const lower = word.toLowerCase()
    // A joining word only mid-sentence: not first, not after a colon or a bracket.
    if (!isFirst && SMALL_WORDS.has(lower) && !/[:(]\s*$/.test(text.slice(0, offset))) {
      return lower
    }
    return lower.charAt(0).toUpperCase() + lower.slice(1)
  })
}

/** "MORNING" as "Morning". */
export function displaySession(session: string | null | undefined): string | null {
  const text = session?.trim()
  if (!text) return null
  return text.charAt(0).toUpperCase() + text.slice(1).toLowerCase()
}

/** Two or more different courses at the same time on the same day. */
export type Clash = {
  date: string
  startTime: string
  codes: string[]
}

/**
 * The student's clashes.
 *
 * Two sittings of one course in the same slot are not a clash. UG examines
 * some courses on two campuses at once, and the student goes to one of them.
 */
export function findClashes(exams: ScheduledExam[]): Clash[] {
  const slots = new Map<string, Map<string, string>>()
  for (const exam of exams) {
    if (!exam.startTime) continue
    const slot = `${exam.examDate}|${exam.startTime}`
    const courses = slots.get(slot) ?? new Map<string, string>()
    courses.set(codeKey(exam.courseCode), exam.courseCode)
    slots.set(slot, courses)
  }
  const clashes: Clash[] = []
  for (const [slot, courses] of slots) {
    if (courses.size < 2) continue
    const [date, startTime] = slot.split('|')
    clashes.push({ date, startTime, codes: [...courses.values()] })
  }
  return clashes
}

/** Whether to label shortcuts with the Command key. */
export function isMac(): boolean {
  return typeof navigator !== 'undefined' && /Mac|iPhone|iPad|iPod/.test(navigator.userAgent)
}

/** What a student has to settle before the PDF is right. */
export type Issues = {
  clashes: Clash[]
  /** Courses still listed with more than one sitting, as the timetable spells them. */
  undecided: string[]
}

export function findIssues(exams: ScheduledExam[]): Issues {
  const sittings = new Map<string, number>()
  for (const exam of exams) {
    const key = codeKey(exam.courseCode)
    sittings.set(key, (sittings.get(key) ?? 0) + 1)
  }
  const undecided = [
    ...new Set(
      exams
        .filter((exam) => (sittings.get(codeKey(exam.courseCode)) ?? 0) > 1)
        .map((exam) => exam.courseCode),
    ),
  ]
  return { clashes: findClashes(exams), undecided }
}

/** How many separate things there are to sort out: each clash, each undecided course. */
export function issueCount(issues: Issues): number {
  return issues.clashes.length + issues.undecided.length
}
