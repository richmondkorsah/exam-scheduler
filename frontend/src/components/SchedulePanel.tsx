import {
  CircleHelp,
  Laptop,
  Loader2,
  Pencil,
  Plus,
  RotateCcw,
  School,
  Search,
  TriangleAlert,
  X,
  type LucideIcon,
} from 'lucide-react'
import { useEffect, useMemo, useRef, useState, type ReactNode } from 'react'

import { Step, type StepState } from '@/components/Step'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { displayTitle, findIssues, issueCount } from '@/lib/paper'
import {
  codeKey,
  daysUntil,
  formatDate,
  formatDateLong,
  formatSlot,
  formatTime,
  isOnline,
  nextExam,
  parseIsoDate,
  relativeDay,
} from '@/lib/schedule'
import { cn } from '@/lib/utils'
import type { CourseOption, SchedulePreview, ScheduledExam, SittingOverride } from '@/types'

type Props = {
  /** Nothing is ticked, so there is nothing to show yet. */
  empty: boolean
  preview: SchedulePreview | null
  loading: boolean
  error: string | null
  /** Every course on the timetable, for adding one that the list didn't offer. */
  courses: CourseOption[]
  /** A real course from the timetable, for the "e.g." in the add-course field. */
  example: CourseOption | null
  /** Adds one. */
  onAddCourse: (courseCode: string) => void
  /** Drops a course from the schedule outright. */
  onRemoveCourse: (courseCode: string) => void
  /** Settles which sitting of a twice-examined course the student is down for. */
  onChooseSitting: (exam: ScheduledExam) => void
  /** Puts a course's sittings back to undecided. */
  onClearSitting: (courseCode: string) => void
  /** Moves a sitting to when the student says they actually sit it. */
  onMoveSitting: (override: SittingOverride) => void
  /** Puts a moved sitting back to what the timetable published. */
  onRestoreSitting: (sittingId: number) => void
}

/** One paper as the timetable draws it. */
type Row = {
  exam: ScheduledExam
  /** The course is examined more than once and no sitting has been picked. */
  choosable: boolean
  /** A sitting was picked, so the others can be offered back. */
  decided: boolean
  /** Another of the student's courses is at the same date and time. */
  clash: boolean
  /** The first paper of its day, which carries the date. */
  firstOfDay: boolean
  /** The day of the student's next paper. */
  next: boolean
}

/** The papers on one day, which share a heading on a phone. */
type Day = { date: string; rows: Row[] }

type Actions = {
  onRemoveCourse: (courseCode: string) => void
  onChooseSitting: (exam: ScheduledExam) => void
  onClearSitting: (courseCode: string) => void
  onMoveSitting: (override: SittingOverride) => void
  onRestoreSitting: (sittingId: number) => void
}

/**
 * Step 2: the student's exam timetable, and the place to put it right.
 *
 * What needs sorting out comes first, then one row per paper. The rows hold
 * what the generated PDF holds, in the same order, so this is a fair preview of
 * the document.
 *
 * Editing lives here rather than in the course list because this is where a
 * student can see something is wrong: a course they dropped, one their
 * registration didn't list, or a paper that appears twice because the timetable
 * examines it twice and nobody has said which sitting is theirs.
 */
export function SchedulePanel({
  empty,
  preview,
  loading,
  error,
  courses,
  example,
  onAddCourse,
  onRemoveCourse,
  onChooseSitting,
  onClearSitting,
  onMoveSitting,
  onRestoreSitting,
}: Props) {
  const exams = !empty && preview ? preview.exams : []
  const issues = issueCount(findIssues(exams))

  /*
   * Where keyboard focus goes once a row it was on has gone. Removing a course
   * or picking one sitting takes the pressed button off the page with its row;
   * left alone, focus falls back to the top of the document and the next Tab
   * starts again from the header, a hundred course ticks away. Instead it lands
   * on the row that took the old one's place, or on the step's heading when no
   * rows are left.
   */
  const refocusAt = useRef<number | null>(null)
  useEffect(() => {
    const at = refocusAt.current
    if (at === null || (!empty && loading)) return
    refocusAt.current = null
    const rows = [...document.querySelectorAll<HTMLElement>('[data-row-focus]')].filter(
      (el) => el.offsetParent !== null,
    )
    const target = rows[Math.min(at, rows.length - 1)] ?? document.getElementById('schedule-heading')
    target?.focus()
  }, [preview, empty, loading])

  function remember(courseCode: string) {
    const at = exams.findIndex((exam) => codeKey(exam.courseCode) === codeKey(courseCode))
    refocusAt.current = Math.max(0, at)
  }

  let state: StepState = 'current'
  let status: ReactNode = null
  if (empty) {
    state = 'waiting'
  } else if (loading) {
    status = 'Updating…'
  } else if (issues > 0) {
    status = issues === 1 ? '1 thing to sort out' : `${issues} things to sort out`
  } else if (exams.length > 0) {
    state = 'done'
    status = 'Nothing to sort out'
  }

  return (
    <Step
      number={2}
      title="Check your timetable"
      id="schedule-heading"
      anchor="schedule"
      state={state}
      status={status}
      statusTone={issues > 0 && !loading ? 'warning' : 'quiet'}
      className="@container overflow-hidden"
    >
      <div aria-busy={loading}>
        {empty ? (
          <p className="text-muted-foreground px-4 pb-5 sm:px-5 sm:pl-[3.75rem]">
            Once you've added a course, its exam date, time and exam mode show up here, soonest
            first. You can remove a course, pick a sitting or change a date if the timetable is wrong
            for you.
          </p>
        ) : error ? (
          <div className="px-4 pb-4 sm:px-5">
            <Notice icon={TriangleAlert} tone="error">
              {error}
            </Notice>
          </div>
        ) : !preview ? (
          <p className="text-muted-foreground flex items-center gap-2 px-4 pb-5 sm:px-5 sm:pl-[3.75rem]" role="status">
            <Loader2 className="size-4 animate-spin" aria-hidden />
            Looking up your papers…
          </p>
        ) : (
          <div>
            <p className="text-muted-foreground max-w-[68ch] px-4 pb-4 sm:px-5 sm:pl-[3.75rem]" role="status">
              {exams.length === 0
                ? 'None of the courses you picked are on this timetable.'
                : papersSummary(exams)}
            </p>
            <Papers
              preview={preview}
              actions={{
                onRemoveCourse: (courseCode) => {
                  remember(courseCode)
                  onRemoveCourse(courseCode)
                },
                onChooseSitting: (exam) => {
                  remember(exam.courseCode)
                  onChooseSitting(exam)
                },
                onClearSitting,
                onMoveSitting,
                onRestoreSitting,
              }}
            />
            {/*
              On a wide screen the course list is right beside this, and a
              second search box would only compete with it.
            */}
            <div className="border-t px-4 py-4 sm:px-5 lg:hidden print:hidden">
              <AddCourse courses={courses} exams={exams} example={example} onAdd={onAddCourse} />
            </div>
          </div>
        )}
      </div>
    </Step>
  )
}

/** What to sort out, then the papers themselves. */
function Papers({ preview, actions }: { preview: SchedulePreview; actions: Actions }) {
  const { exams, notFound, alternatives } = preview
  const { clashes, undecided } = findIssues(exams)

  const sittings = new Map<string, number>()
  for (const exam of exams) {
    const key = codeKey(exam.courseCode)
    sittings.set(key, (sittings.get(key) ?? 0) + 1)
  }
  // Courses whose choice has already been made, so it can be handed back.
  const decided = new Set(alternatives.map((exam) => codeKey(exam.courseCode)))
  const moved = exams.filter((exam) => exam.adjusted).length
  const clashSlots = new Set(clashes.map((clash) => `${clash.date}|${clash.startTime}`))

  const next = nextExam(exams)

  const days: Day[] = []
  for (const exam of exams) {
    const key = codeKey(exam.courseCode)
    const last = days[days.length - 1]
    const row: Row = {
      exam,
      choosable: (sittings.get(key) ?? 0) > 1,
      decided: decided.has(key),
      clash: clashSlots.has(`${exam.examDate}|${exam.startTime}`),
      firstOfDay: !last || last.date !== exam.examDate,
      next: next?.examDate === exam.examDate,
    }
    if (last && !row.firstOfDay) last.rows.push(row)
    else days.push({ date: exam.examDate, rows: [row] })
  }

  const toSort = [
    ...clashes.map((clash) => (
      <Notice key={`${clash.date}|${clash.startTime}`} icon={TriangleAlert} tone="error">
        <strong className="font-semibold">Clash.</strong> {listed(clash.codes)} are both at{' '}
        {formatTime(clash.startTime)} on {formatDateLong(clash.date)}. Ask your department which one
        moves, then change its date with the pencil.
      </Notice>
    )),
    ...undecided.map((code) => (
      <Notice key={code} icon={CircleHelp} tone="warning">
        <strong className="font-semibold">{code} is examined twice.</strong> Press{' '}
        <strong className="font-semibold">This one</strong> on the sitting you're going to. Until
        you do, the PDF lists both.
      </Notice>
    )),
  ]

  const notes = [
    ...(moved > 0
      ? [
          <li key="moved">
            You moved {moved === 1 ? 'one paper' : `${moved} papers`}. The PDF marks{' '}
            {moved === 1 ? 'it' : 'them'} with a star as changed by you.
          </li>,
        ]
      : []),
    ...(notFound.length > 0
      ? [
          <li key="missing">
            Not on this timetable: <span className="code text-foreground">{notFound.join(', ')}</span>.
            It may not have a written exam, so ask your department.
          </li>,
        ]
      : []),
  ]

  return (
    <>
      {toSort.length > 0 && (
        <div className="flex flex-col gap-2 px-4 pb-4 sm:px-5 print:hidden">{toSort}</div>
      )}
      {notes.length > 0 && (
        <ul className="text-muted-foreground text-note flex flex-col gap-1 px-4 pb-4 sm:px-5 sm:pl-[3.75rem] print:hidden">
          {notes}
        </ul>
      )}

      {days.length > 0 && (
        <div data-tour="corrections" className="border-t">
          {/*
            A narrow panel gets a list, a wide one a table. Cut down to fit, the table
            clipped its own dates and put the actions behind a sideways scroll,
            which is a poor way to show someone the date of an exam.
          */}
          {/*
            Headings and cards are siblings in one flat list rather than cards
            nested under their day. Nested, a card whose date was changed moved
            to another day's group, React built it afresh, and the date fields
            the student was typing into closed under them.
          */}
          <div className="@min-[46rem]:hidden">
            {days.flatMap((day) => [
              <h3
                key={`day-${day.date}`}
                className={cn(
                  'bg-muted flex items-center justify-between gap-3 border-y px-4 py-1.5 first:border-t-0',
                  isPast(day.date) && 'text-muted-foreground',
                )}
              >
                {/*
                  The hidden commas keep a screen reader from running the parts
                  together as "January Next in 6 days".
                */}
                <span className="flex items-center gap-2 font-semibold">
                  {formatDateLong(day.date)}
                  {day.rows[0].next && (
                    <>
                      <span className="sr-only">,</span>
                      <Badge variant="selected">Next</Badge>
                    </>
                  )}
                </span>
                <span className="text-muted-foreground text-note">
                  <span className="sr-only">, </span>
                  {relativeDay(day.date)}
                </span>
              </h3>,
              ...day.rows.map((row) => <PaperCard key={row.exam.id} {...row} {...actions} />),
            ])}
          </div>

          {/*
            One line to a paper where the title allows, like the PDF: the date
            is written on the first paper of each day, and a rule only between
            days, so a day reads as one block.
          */}
          {/*
            Shown once the panel itself is wide enough, which is a question of
            the panel and not the screen: beside the course list on a 1024px
            laptop it is 590px, and a table that wide cut off the pencil and
            remove buttons. The scroll is a fallback for a row with every
            button showing at once.
          */}
          <div className="hidden overflow-x-auto @min-[46rem]:block">
          <table className="w-full border-collapse text-left" aria-label="Your papers, soonest first">
            <thead>
              <tr className="text-note text-muted-foreground">
                <th scope="col" className="w-[9.5rem] py-2 pr-3 pl-5 font-medium">
                  Date
                </th>
                <th scope="col" className="w-[7.5rem] py-2 pr-3 font-medium">
                  Time
                </th>
                <th scope="col" className="py-2 pr-3 font-medium">
                  Course
                </th>
                <th scope="col" className="w-[14rem] py-2 pr-3 font-medium">
                  Exam mode
                </th>
                <th scope="col" className="w-px py-2 pr-4 print:hidden">
                  <span className="sr-only">Changes</span>
                </th>
              </tr>
            </thead>
            <tbody>
              {days.flatMap((day) =>
                day.rows.map((row) => <PaperRow key={row.exam.id} {...row} {...actions} />),
              )}
            </tbody>
          </table>
          </div>
        </div>
      )}
    </>
  )
}

function isPast(date: string): boolean {
  return daysUntil(date) < 0
}

/** "Mon 25 Jan": the date column has no room for the year, and needs none. */
function shortDate(iso: string): string {
  return formatDate(iso).replace(',', '').replace(/ \d{4}$/, '')
}

/**
 * How the timetable says the paper is sat, with a mark that tells online from
 * in a hall at a glance.
 */
function Mode({ mode }: { mode: string | null }) {
  if (!mode) return <span>Not given</span>
  const Icon = isOnline(mode) ? Laptop : School
  return (
    <span className="flex items-start gap-1.5 leading-snug">
      <Icon className="mt-0.5 size-4 shrink-0" aria-hidden />
      {mode}
    </span>
  )
}

/** The time, as published or as the student moved it, in italic if moved. */
function Time({ exam }: { exam: ScheduledExam }) {
  return (
    <span className={cn('figures whitespace-nowrap', exam.adjusted && 'italic')}>
      {formatSlot(exam.startTime, exam.endTime)}
    </span>
  )
}

function ClashBadge() {
  return <Badge variant="destructive">Clash</Badge>
}

/** One paper on a desk. */
function PaperRow({
  exam,
  choosable,
  decided,
  clash,
  firstOfDay,
  next,
  onRemoveCourse,
  onChooseSitting,
  onClearSitting,
  onMoveSitting,
  onRestoreSitting,
}: Row & Actions) {
  const [editing, setEditing] = useState(false)
  const pencil = useRef<HTMLButtonElement>(null)
  const doneEditing = () => {
    setEditing(false)
    pencil.current?.focus()
  }

  return (
    <tr
      className={cn(
        'align-top',
        firstOfDay && 'border-t',
        isPast(exam.examDate) && 'text-muted-foreground',
      )}
    >
      <td className="py-2.5 pr-3 pl-5">
        {firstOfDay ? (
          <span className="flex flex-wrap items-center gap-x-2 gap-y-1">
            <span className={cn('figures font-medium whitespace-nowrap', exam.adjusted && 'italic')}>
              {shortDate(exam.examDate)}
            </span>
            {next && <Badge variant="selected">Next</Badge>}
          </span>
        ) : (
          <span className="sr-only">{shortDate(exam.examDate)}</span>
        )}
      </td>
      <td className="py-2.5 pr-3">
        <span className="flex flex-wrap items-center gap-x-2 gap-y-1">
          <Time exam={exam} />
          {clash && <ClashBadge />}
        </span>
      </td>
      <td className="py-2.5 pr-3">
        <p className="leading-snug">
          <span className="code mr-2">{exam.courseCode}</span>
          {displayTitle(exam.courseName) ?? (
            <span className="text-muted-foreground">No title on the timetable</span>
          )}
        </p>
        {exam.adjusted && <p className="text-note text-muted-foreground italic">Moved by you</p>}
        {decided && (
          <Button
            variant="link"
            className="text-note h-auto p-0 print:hidden"
            onClick={() => onClearSitting(exam.courseCode)}
          >
            See other sittings
          </Button>
        )}
        {editing && (
          <div className="pt-2">
            <WhenFields exam={exam} onMove={onMoveSitting} onDone={doneEditing} />
          </div>
        )}
      </td>
      <td className="text-muted-foreground py-2.5 pr-3 text-[0.9375rem]">
        <Mode mode={exam.mode} />
      </td>
      <td className="py-1.5 pr-4 whitespace-nowrap print:hidden">
        <div className="flex items-center justify-end gap-0.5">
          {choosable && (
            <Button variant="outline" size="sm" className="mr-1.5" onClick={() => onChooseSitting(exam)}>
              This one
            </Button>
          )}
          {exam.adjusted && (
            <Button
              variant="ghost"
              size="icon-sm"
              aria-label={`Restore the published time for ${exam.courseCode}`}
              title="Restore the published date and time"
              onClick={() => onRestoreSitting(exam.id)}
            >
              <RotateCcw />
            </Button>
          )}
          <Button
            variant="ghost"
            size="icon-sm"
            aria-label={`Change the date or time of ${exam.courseCode}`}
            aria-expanded={editing}
            ref={pencil}
            data-row-focus
            title="Change the date or time"
            onClick={() => setEditing(!editing)}
          >
            <Pencil />
          </Button>
          <Button
            variant="ghost"
            size="icon-sm"
            aria-label={`Remove ${exam.courseCode}`}
            title="Remove from your timetable"
            onClick={() => onRemoveCourse(exam.courseCode)}
          >
            <X />
          </Button>
        </div>
      </td>
    </tr>
  )
}

/**
 * One paper on a phone, where the table doesn't fit. The day is the heading
 * above it, so the card starts with the time and the code on one line and
 * gives the title the full width.
 */
function PaperCard({
  exam,
  choosable,
  decided,
  clash,
  onRemoveCourse,
  onChooseSitting,
  onClearSitting,
  onMoveSitting,
  onRestoreSitting,
}: Row & Actions) {
  const [editing, setEditing] = useState(false)
  const pencil = useRef<HTMLButtonElement>(null)
  const doneEditing = () => {
    setEditing(false)
    pencil.current?.focus()
  }
  const hasActions = choosable || decided || exam.adjusted

  return (
    <div
      className={cn(
        'border-t py-2.5 pr-2 pl-4 [h3+&]:border-t-0',
        isPast(exam.examDate) && 'text-muted-foreground',
      )}
    >
      <div className="flex items-start gap-1">
        <div className="min-w-0 flex-1 pt-1.5">
          <p className="flex flex-wrap items-center gap-x-2.5 gap-y-1 leading-snug">
            <span className="font-medium">
              <Time exam={exam} />
            </span>
            <span className="code">{exam.courseCode}</span>
            {clash && <ClashBadge />}
          </p>
          <p className="mt-0.5 leading-snug">
            {displayTitle(exam.courseName) ?? (
              <span className="text-muted-foreground">No title on the timetable</span>
            )}
          </p>
          <div className="text-note text-muted-foreground mt-1">
            <Mode mode={exam.mode} />
          </div>
          {exam.adjusted && <p className="text-note text-muted-foreground italic">Moved by you</p>}
        </div>
        <div className="flex shrink-0 print:hidden">
          <Button
            variant="ghost"
            size="icon"
            aria-label={`Change the date or time of ${exam.courseCode}`}
            aria-expanded={editing}
            ref={pencil}
            data-row-focus
            onClick={() => setEditing(!editing)}
          >
            <Pencil className="size-4" />
          </Button>
          <Button
            variant="ghost"
            size="icon"
            aria-label={`Remove ${exam.courseCode}`}
            onClick={() => onRemoveCourse(exam.courseCode)}
          >
            <X className="size-4" />
          </Button>
        </div>
      </div>

      {editing && (
        <div className="pt-2 pr-2">
          <WhenFields exam={exam} onMove={onMoveSitting} onDone={doneEditing} touch />
        </div>
      )}

      {hasActions && (
        <div className="-ml-2.5 flex flex-wrap items-center gap-1 pt-2 print:hidden">
          {choosable && (
            <Button variant="outline" size="sm" className="ml-2.5" onClick={() => onChooseSitting(exam)}>
              This one
            </Button>
          )}
          {decided && (
            <Button variant="ghost" size="sm" className="text-link" onClick={() => onClearSitting(exam.courseCode)}>
              See other sittings
            </Button>
          )}
          {exam.adjusted && (
            <Button variant="ghost" size="sm" onClick={() => onRestoreSitting(exam.id)}>
              <RotateCcw />
              Restore published time
            </Button>
          )}
        </div>
      )}
    </div>
  )
}

/**
 * The inputs themselves, shared by the table row and the phone card so the two
 * can't drift apart in what they let a student change.
 *
 * A department moves a paper and tells the year group long before a reissued
 * timetable exists. Rather than leave a student holding a schedule they know is
 * wrong, they can put in what they were told, and the row then says, here and
 * on the PDF, that the time is theirs and not the timetable's.
 */
function WhenFields({
  exam,
  onMove,
  onDone,
  touch = false,
}: {
  exam: ScheduledExam
  onMove: (override: SittingOverride) => void
  onDone: () => void
  /** Larger targets, for a finger rather than a pointer. */
  touch?: boolean
}) {
  return (
    <span
      className="flex flex-wrap items-center gap-1.5 print:hidden"
      onKeyDown={(event) => {
        if (event.key === 'Escape') {
          event.preventDefault()
          onDone()
        }
      }}
    >
      {/*
        Focus goes straight to the date. The fields come before the pencil that
        opened them, so without this the next Tab went on to the remove button.
      */}
      <Input
        autoFocus
        type="date"
        className={cn('figures px-2', touch ? 'h-11 w-[10.5rem]' : 'h-9 w-[9.75rem]')}
        defaultValue={exam.examDate}
        aria-label={`Exam date for ${exam.courseCode}`}
        min="2000-01-01"
        max="2099-12-31"
        onChange={(event) => {
          // A date field reports a date at every digit of the year: 0002, 0020,
          // 0202, then 2027. Sent as they come, the paper jumped to the top of
          // the list mid-word, and a sixth digit was a year the server refused,
          // which replaced the whole timetable with an error.
          const value = event.target.value
          if (/^20\d\d-\d\d-\d\d$/.test(value)) onMove({ sittingId: exam.id, examDate: value })
        }}
      />
      <Input
        type="time"
        className={cn('figures px-2', touch ? 'h-11 w-[7.5rem]' : 'h-9 w-[6.75rem]')}
        defaultValue={exam.startTime?.slice(0, 5) ?? ''}
        aria-label={`Start time for ${exam.courseCode}`}
        onChange={(event) =>
          event.target.value && onMove({ sittingId: exam.id, startTime: event.target.value })
        }
      />
      <Button variant="outline" size={touch ? 'default' : 'sm'} onClick={onDone}>
        Done
      </Button>
    </span>
  )
}

/**
 * A line about the timetable, in a box whose colour says how much it matters:
 * red for a clash or a failure, amber for a choice still to make, grey for the
 * rest.
 */
function Notice({
  children,
  icon: Icon,
  tone = 'info',
}: {
  children: ReactNode
  icon: LucideIcon
  tone?: 'error' | 'warning' | 'info'
}) {
  return (
    <div
      role={tone === 'error' ? 'alert' : undefined}
      className={cn(
        'flex items-start gap-2.5 rounded-md border px-3 py-2.5 text-[0.9375rem] leading-snug',
        tone === 'error' && 'bg-destructive-soft border-destructive-line',
        tone === 'warning' && 'bg-warning-soft border-warning-line',
        tone === 'info' && 'bg-muted',
      )}
    >
      <Icon
        aria-hidden
        className={cn(
          'mt-0.5 size-4 shrink-0',
          tone === 'error' && 'text-destructive',
          tone === 'warning' && 'text-warning',
          tone === 'info' && 'text-muted-foreground',
        )}
      />
      <span>{children}</span>
    </div>
  )
}

/** "DCIT301 and DCIT323", "A, B and C". */
function listed(codes: string[]): string {
  if (codes.length <= 1) return codes.join('')
  return `${codes.slice(0, -1).join(', ')} and ${codes[codes.length - 1]}`
}

function courseCount(exams: ScheduledExam[]): number {
  // Papers are courses, not rows: a course listed with two sittings is one
  // paper, sat on one of them.
  return new Set(exams.map((exam) => codeKey(exam.courseCode))).size
}

const MONTHS_LONG = [
  'January', 'February', 'March', 'April', 'May', 'June',
  'July', 'August', 'September', 'October', 'November', 'December',
]

/** "3 to 14 February", "30 January to 2 February". */
function span(first: string, last: string): string {
  const a = parseIsoDate(first)
  const b = parseIsoDate(last)
  const end = `${b.getDate()} ${MONTHS_LONG[b.getMonth()]}`
  const sameMonth = a.getMonth() === b.getMonth() && a.getFullYear() === b.getFullYear()
  return sameMonth ? `${a.getDate()} to ${end}` : `${a.getDate()} ${MONTHS_LONG[a.getMonth()]} to ${end}`
}

/** "on Monday 25 January at 7:30 AM, in 5 days", "tomorrow at 7:30 AM". */
function when(exam: ScheduledExam): string {
  const days = daysUntil(exam.examDate)
  const at = exam.startTime ? ` at ${formatTime(exam.startTime)}` : ''
  if (days === 0) return `today${at}`
  if (days === 1) return `tomorrow${at}`
  return `on ${formatDateLong(exam.examDate)}${at}, in ${days} days`
}

/**
 * The header's line: how many papers, over which days, and the next one.
 *
 * "7 papers, from 25 January to 9 February. Your next one is UGRC220 on Monday
 * 25 January at 7:30 AM, in 5 days."
 */
function papersSummary(exams: ScheduledExam[]): string {
  const papers = courseCount(exams)
  const dates = exams.map((exam) => exam.examDate).sort()
  const first = dates[0]
  const last = dates[dates.length - 1]
  const next = nextExam(exams)

  if (!next) {
    return papers === 1
      ? `You sat your paper on ${formatDateLong(last)}.`
      : `You've sat all ${papers} papers. The last one was on ${formatDateLong(last)}.`
  }

  if (papers === 1) return `One paper: ${next.courseCode} ${when(next)}.`

  const left = courseCount(exams.filter((exam) => daysUntil(exam.examDate) >= 0))
  const count =
    left === papers
      ? first === last
        ? `${papers} papers, all on ${formatDateLong(first)}.`
        : `${papers} papers, from ${span(first, last)}.`
      : left === 1
        ? `This is the last of your ${papers} papers.`
        : `${left} of your ${papers} papers are still to come.`
  return `${count} Your next one is ${next.courseCode} ${when(next)}.`
}

/** How many suggestions to offer. Long enough to find it, short enough to scan. */
const SUGGESTION_LIMIT = 8

/**
 * Adds a course without going back to the course list: a resit, a late add,
 * anything the registration didn't list.
 */
export function AddCourse({
  courses,
  exams,
  example,
  onAdd,
}: {
  courses: CourseOption[]
  exams: ScheduledExam[]
  example: CourseOption | null
  onAdd: (courseCode: string) => void
}) {
  const [query, setQuery] = useState('')
  const box = useRef<HTMLInputElement>(null)

  const already = useMemo(() => new Set(exams.map((exam) => codeKey(exam.courseCode))), [exams])

  const matches = useMemo(() => {
    const needle = query.trim().toLowerCase().replace(/\s+/g, '')
    if (!needle) return []
    return courses
      .filter((course) => !already.has(codeKey(course.courseCode)))
      .filter((course) =>
        (course.courseCode + (course.courseName ?? ''))
          .toLowerCase()
          .replace(/\s+/g, '')
          .includes(needle),
      )
      .slice(0, SUGGESTION_LIMIT)
  }, [courses, already, query])

  function add(courseCode: string) {
    onAdd(courseCode)
    setQuery('')
    // The button pressed goes with the list, so focus goes back to the box,
    // ready for the next course, instead of falling to the top of the page.
    box.current?.focus()
  }

  const eg = example ? `, e.g. ${example.courseCode}` : ''

  return (
    <div className="relative max-w-md">
      <div className="relative">
        <Search className="text-muted-foreground pointer-events-none absolute top-1/2 left-3 size-4 -translate-y-1/2" />
        <Input
          ref={box}
          type="search"
          className="pl-9"
          placeholder={`Add another course${eg}`}
          value={query}
          onChange={(event) => setQuery(event.target.value)}
          aria-label="Add another course"
        />
      </div>

      {/* The list below appears as you type, so a screen reader is told what's in it. */}
      <p className="sr-only" role="status">
        {query.trim() === ''
          ? ''
          : matches.length === 0
            ? 'No course matches.'
            : matches.length === 1
              ? '1 course matches. Tab to it to add it.'
              : `${matches.length} courses match. Tab to one to add it.`}
      </p>

      {query.trim() !== '' && (
        <ul className="border-input bg-popover text-popover-foreground mt-2 overflow-hidden rounded-md border">
          {matches.length === 0 ? (
            <li className="text-muted-foreground px-3 py-2.5">
              Nothing on this timetable matches “{query}”.
            </li>
          ) : (
            matches.map((course) => (
              <li key={course.courseCode} className="border-b last:border-b-0">
                <button
                  onClick={() => add(course.courseCode)}
                  className="hover:bg-accent flex w-full items-start gap-3 px-3 py-2.5 text-left"
                >
                  <Plus className="text-link mt-1 size-4 shrink-0" />
                  <span className="min-w-0 flex-1">
                    <span className="code block">{course.courseCode}</span>
                    {course.courseName && (
                      <span className="text-note text-muted-foreground block leading-snug">
                        {displayTitle(course.courseName)}
                      </span>
                    )}
                  </span>
                  {course.sittings > 1 && (
                    <span className="text-note text-muted-foreground mt-0.5 shrink-0">
                      {course.sittings} sittings
                    </span>
                  )}
                </button>
              </li>
            ))
          )}
        </ul>
      )}
    </div>
  )
}

