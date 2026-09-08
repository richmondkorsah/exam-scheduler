import { AlertTriangle, Download, Loader2, Pencil, Plus, RotateCcw, Search, X } from 'lucide-react'
import { useMemo, useState } from 'react'

import { StatCards } from '@/components/StatCards'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card'
import { Input } from '@/components/ui/input'
import {
  Table,
  TableBody,
  TableCell,
  TableHead,
  TableHeader,
  TableRow,
} from '@/components/ui/table'
import { codeKey, formatDate, formatSlot, isOnline } from '@/lib/schedule'
import { cn } from '@/lib/utils'
import type { CourseOption, SchedulePreview, ScheduledExam, SittingOverride } from '@/types'

type Props = {
  preview: SchedulePreview | null
  loading: boolean
  error: string | null
  generating: boolean
  generateError: string | null
  onGenerate: () => void
  /** Every course on the timetable, for adding one that no picker offered. */
  courses: CourseOption[]
  /** Drops a course from the schedule outright. */
  onRemoveCourse: (courseCode: string) => void
  /** Adds one. */
  onAddCourse: (courseCode: string) => void
  /** Settles which sitting of a twice-examined course the student is down for. */
  onChooseSitting: (exam: ScheduledExam) => void
  /** Puts a course's sittings back to undecided. */
  onClearSitting: (courseCode: string) => void
  /** Moves a sitting to when the student says they actually sit it. */
  onMoveSitting: (override: SittingOverride) => void
  /** Puts a moved sitting back to what the timetable published. */
  onRestoreSitting: (sittingId: number) => void
}

/**
 * The schedule as it will be downloaded, and the last place to correct it.
 *
 * The columns, their order and their formatting mirror the generated PDF, which
 * in turn mirrors UG's own student export. A preview that renders differently
 * from the document is worse than no preview.
 *
 * Editing lives here rather than in the pickers because this is where a student
 * can see something is wrong — a course they dropped, one the handbook did not
 * know about, or a paper that appears twice because the timetable examines it
 * twice and nobody has said which sitting is theirs.
 */
export function SchedulePanel({
  preview,
  loading,
  error,
  generating,
  generateError,
  onGenerate,
  courses,
  onRemoveCourse,
  onAddCourse,
  onChooseSitting,
  onClearSitting,
  onMoveSitting,
  onRestoreSitting,
}: Props) {
  if (error) {
    return (
      <Card>
        <CardContent className="text-destructive flex items-center gap-2 text-sm">
          <AlertTriangle className="size-4 shrink-0" />
          {error}
        </CardContent>
      </Card>
    )
  }

  if (!preview) {
    return (
      <Card data-tour="schedule">
        <CardContent className="text-muted-foreground py-10 text-center text-sm">
          {loading ? (
            <span className="inline-flex items-center gap-2">
              <Loader2 className="size-4 animate-spin" />
              Building your schedule…
            </span>
          ) : (
            'Upload your registration, or add courses one at a time.'
          )}
        </CardContent>
        {/*
          The same field the schedule carries, offered before there is a
          schedule. Without it the empty page had no way in but the list on the
          left, which is the long way round for someone who already knows the
          code they want.
        */}
        {!loading && <AddCourse courses={courses} exams={[]} onAdd={onAddCourse} />}
      </Card>
    )
  }

  const { exams, notFound, alternatives } = preview

  // How many sittings of each course are still on the schedule. More than one
  // means the timetable examines it twice and the student has not said which.
  const sittings = new Map<string, number>()
  for (const exam of exams) {
    const key = codeKey(exam.courseCode)
    sittings.set(key, (sittings.get(key) ?? 0) + 1)
  }
  const undecided = [...sittings.values()].filter((count) => count > 1).length

  // Courses whose choice has already been made, so it can be handed back.
  const decided = new Set(alternatives.map((exam) => codeKey(exam.courseCode)))

  const moved = exams.filter((exam) => exam.adjusted).length

  return (
    <div className="flex min-w-0 flex-col gap-3">
      {exams.length > 0 && <StatCards exams={exams} />}

      <Card
        className={cn('min-w-0 overflow-hidden', loading && 'opacity-60 transition-opacity')}
        aria-busy={loading}
        data-tour="schedule"
      >
        <CardHeader className="flex-col items-stretch gap-3 sm:flex-row sm:items-start sm:justify-between">
          <div>
            <CardTitle>Your schedule</CardTitle>
            <CardDescription>
              {exams.length === 0
                ? 'No exams found for the selected courses.'
                : `${exams.length} exam${exams.length === 1 ? '' : 's'} · exactly what the PDF will contain`}
            </CardDescription>
          </div>
          <Button
            size="sm"
            className="w-full sm:w-auto"
            onClick={onGenerate}
            disabled={generating || exams.length === 0}
            data-tour="download"
          >
            {generating ? (
              <>
                <Loader2 className="animate-spin" />
                Building…
              </>
            ) : (
              <>
                <Download />
                Download PDF
              </>
            )}
          </Button>
        </CardHeader>

        {undecided > 0 && (
          <p className="bg-muted/40 flex items-start gap-2 border-y px-5 py-2.5 text-sm">
            <AlertTriangle className="text-muted-foreground mt-0.5 size-4 shrink-0" />
            <span>
              {undecided === 1 ? 'One course is' : `${undecided} courses are`} examined more than
              once. Pick which sitting is yours, or the PDF lists them all.
            </span>
          </p>
        )}

        {moved > 0 && (
          <p className="bg-muted/40 flex items-start gap-2 border-y px-5 py-2.5 text-sm">
            <Pencil className="text-muted-foreground mt-0.5 size-4 shrink-0" />
            <span>
              You moved {moved === 1 ? 'one sitting' : `${moved} sittings`}. The PDF marks those
              rows as yours, not the timetable's. Check them before you rely on them.
            </span>
          </p>
        )}

        <CardContent className="px-0 pt-4 pb-0">
          {exams.length === 0 ? (
            <p className="text-muted-foreground px-5 pb-5 text-sm">
              Nothing scheduled for the courses you picked.
            </p>
          ) : (
            <div data-tour="corrections">
              {/*
                A phone gets cards, not a table. Even cut down to four columns
                the table clipped its own dates ("Sat, 29 Au…") and put the
                actions behind a sideways scroll, which is a poor way to show
                someone the date of an exam they are sitting.
              */}
              <ul className="divide-y border-t md:hidden">
                {exams.map((exam) => {
                  const key = codeKey(exam.courseCode)
                  const choosable = (sittings.get(key) ?? 0) > 1
                  return (
                    <li key={exam.id} className="flex flex-col gap-2 px-4 py-3.5">
                      <div className="flex items-start justify-between gap-3">
                        <div className="min-w-0">
                          <p className="font-mono font-semibold">{exam.courseCode}</p>
                          <p className="text-muted-foreground text-sm">{exam.courseName ?? '—'}</p>
                        </div>
                        <Button
                          variant="ghost"
                          size="icon"
                          className="-mr-2 shrink-0"
                          aria-label={`Remove ${exam.courseCode}`}
                          onClick={() => onRemoveCourse(exam.courseCode)}
                        >
                          <X className="size-4" />
                        </Button>
                      </div>

                      <p className="text-sm font-medium tabular-nums">
                        {formatDate(exam.examDate)}
                        <span className="text-muted-foreground font-normal">
                          {' · '}
                          {formatSlot(exam.startTime, exam.endTime)}
                        </span>
                        {exam.adjusted && (
                          <span className="text-muted-foreground font-normal"> · moved by you</span>
                        )}
                      </p>

                      <div className="flex flex-wrap items-center gap-2">
                        {exam.mode && (
                          <Badge variant={isOnline(exam.mode) ? 'online' : 'onsite'}>
                            {exam.mode}
                          </Badge>
                        )}
                        {choosable && (
                          <Button variant="outline" size="sm" onClick={() => onChooseSitting(exam)}>
                            This one
                          </Button>
                        )}
                        {decided.has(key) && (
                          <Button
                            variant="ghost"
                            size="sm"
                            onClick={() => onClearSitting(exam.courseCode)}
                          >
                            See other sittings
                          </Button>
                        )}
                        {exam.adjusted && (
                          <Button
                            variant="ghost"
                            size="sm"
                            onClick={() => onRestoreSitting(exam.id)}
                          >
                            <RotateCcw className="size-4" />
                            Restore
                          </Button>
                        )}
                      </div>
                    </li>
                  )
                })}
              </ul>

              <div className="hidden md:block">
            <Table>
              <TableHeader>
                <TableRow className="hover:bg-transparent">
                  <TableHead className="pl-5">Course</TableHead>
                  <TableHead>Course title</TableHead>
                  <TableHead>Exam date</TableHead>
                  <TableHead>Time</TableHead>
                  <TableHead>Session</TableHead>
                  <TableHead>Exam mode</TableHead>
                  <TableHead className="pr-5 text-right">
                    <span className="sr-only">Actions</span>
                  </TableHead>
                </TableRow>
              </TableHeader>
              <TableBody>
                {exams.map((exam) => {
                  const key = codeKey(exam.courseCode)
                  const choosable = (sittings.get(key) ?? 0) > 1
                  return (
                    <TableRow key={exam.id}>
                      <TableCell className="pl-5 font-mono font-semibold whitespace-nowrap">
                        {exam.courseCode}
                      </TableCell>
                      <TableCell className="max-w-[22rem] sm:min-w-[11rem]">
                        {exam.courseName ?? '—'}
                        {decided.has(key) && (
                          <button
                            onClick={() => onClearSitting(exam.courseCode)}
                            className="text-muted-foreground hover:text-foreground ml-2 text-xs underline underline-offset-2"
                          >
                            see other sittings
                          </button>
                        )}
                      </TableCell>
                      <TableCell className="whitespace-nowrap tabular-nums">
                        <EditableWhen exam={exam} onMove={onMoveSitting} />
                      </TableCell>
                      <TableCell className="whitespace-nowrap tabular-nums">
                        {formatSlot(exam.startTime, exam.endTime)}
                      </TableCell>
                      <TableCell className="text-muted-foreground text-xs whitespace-nowrap">
                        {exam.session ?? '—'}
                      </TableCell>
                      <TableCell>
                        {exam.mode ? (
                          <Badge variant={isOnline(exam.mode) ? 'online' : 'onsite'}>
                            {exam.mode}
                          </Badge>
                        ) : (
                          '—'
                        )}
                      </TableCell>
                      <TableCell className="pr-5 text-right whitespace-nowrap">
                        {exam.adjusted && (
                          <Button
                            variant="ghost"
                            size="icon"
                            aria-label={`Restore the published time for ${exam.courseCode}`}
                            onClick={() => onRestoreSitting(exam.id)}
                          >
                            <RotateCcw className="size-4" />
                          </Button>
                        )}
                        {choosable && (
                          <Button
                            variant="outline"
                            size="sm"
                            className="mr-1 px-2"
                            onClick={() => onChooseSitting(exam)}
                          >
                            This one
                          </Button>
                        )}
                        <Button
                          variant="ghost"
                          size="icon"
                          aria-label={`Remove ${exam.courseCode}`}
                          onClick={() => onRemoveCourse(exam.courseCode)}
                        >
                          <X className="size-4" />
                        </Button>
                      </TableCell>
                    </TableRow>
                  )
                })}
              </TableBody>
            </Table>
              </div>
            </div>
          )}

          <AddCourse courses={courses} exams={exams} onAdd={onAddCourse} />

          {(notFound.length > 0 || generateError) && (
            <div className="flex flex-col gap-2 border-t px-5 py-4 text-sm">
              {notFound.length > 0 && (
                <p className="text-muted-foreground">
                  Not on the timetable: <span className="font-mono">{notFound.join(', ')}</span>
                </p>
              )}
              {generateError && (
                <p className="text-destructive flex items-center gap-2">
                  <AlertTriangle className="size-4 shrink-0" />
                  {generateError}
                </p>
              )}
            </div>
          )}
        </CardContent>
      </Card>
    </div>
  )
}

/**
 * The date and time of one sitting, editable in place.
 *
 * A department moves a paper and tells the year group long before a reissued
 * timetable exists. Rather than leave a student holding a schedule they know is
 * wrong, they can put in what they were told — and the row then says, here and
 * on the PDF, that the time is theirs and not the timetable's.
 */
function EditableWhen({
  exam,
  onMove,
}: {
  exam: ScheduledExam
  onMove: (override: SittingOverride) => void
}) {
  const [editing, setEditing] = useState(false)

  if (!editing) {
    return (
      <button
        onClick={() => setEditing(true)}
        aria-label={`Change the date or time of ${exam.courseCode}`}
        className={cn(
          'group hover:text-foreground -mx-1 rounded px-1 text-left transition-colors',
          exam.adjusted && 'italic underline decoration-dotted underline-offset-4',
        )}
      >
        {formatDate(exam.examDate)}
        <Pencil className="text-muted-foreground/0 group-hover:text-muted-foreground ml-1.5 inline size-3 transition-colors" />
      </button>
    )
  }

  return (
    <span className="flex flex-wrap items-center gap-1.5">
      <Input
        type="date"
        className="h-8 w-[9.5rem] px-2"
        defaultValue={exam.examDate}
        aria-label={`Exam date for ${exam.courseCode}`}
        onChange={(event) =>
          event.target.value && onMove({ sittingId: exam.id, examDate: event.target.value })
        }
      />
      <Input
        type="time"
        className="h-8 w-[6.5rem] px-2"
        defaultValue={exam.startTime?.slice(0, 5) ?? ''}
        aria-label={`Start time for ${exam.courseCode}`}
        onChange={(event) =>
          event.target.value && onMove({ sittingId: exam.id, startTime: event.target.value })
        }
      />
      <Button variant="ghost" size="sm" onClick={() => setEditing(false)}>
        Done
      </Button>
    </span>
  )
}

/** How many suggestions to offer. Long enough to find it, short enough to scan. */
const SUGGESTION_LIMIT = 8

/**
 * Adds a course the pickers did not offer — a resit, a course from another
 * department, anything the handbook does not know a student is sitting.
 */
function AddCourse({
  courses,
  exams,
  onAdd,
}: {
  courses: CourseOption[]
  exams: ScheduledExam[]
  onAdd: (courseCode: string) => void
}) {
  const [query, setQuery] = useState('')
  // "Add another" is wrong when this is the first one.
  const first = exams.length === 0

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
  }

  return (
    <div className="border-t px-5 py-4">
      <div className="relative max-w-md">
        <Search className="text-muted-foreground pointer-events-none absolute top-1/2 left-3 size-4 -translate-y-1/2" />
        <Input
          type="search"
          className="pl-9"
          placeholder={first ? 'Enter a course code, e.g. DCIT204' : 'Add another course, e.g. DCIT204'}
          value={query}
          onChange={(event) => setQuery(event.target.value)}
          aria-label={first ? 'Enter a course code' : 'Add another course'}
        />
      </div>

      {query.trim() !== '' && (
        <ul className="mt-2 max-w-md overflow-hidden rounded-md border">
          {matches.length === 0 ? (
            <li className="text-muted-foreground px-3 py-2 text-sm">
              Nothing on the timetable matches “{query}”.
            </li>
          ) : (
            matches.map((course) => (
              <li key={course.courseCode} className="border-b last:border-b-0">
                <button
                  onClick={() => add(course.courseCode)}
                  className="hover:bg-muted/60 flex w-full items-center gap-3 px-3 py-2 text-left transition-colors"
                >
                  <Plus className="text-muted-foreground size-4 shrink-0" />
                  <span className="min-w-0 flex-1">
                    <span className="font-mono text-sm font-semibold">{course.courseCode}</span>
                    {course.courseName && (
                      <span className="text-muted-foreground mt-0.5 block text-xs leading-snug">
                        {course.courseName}
                      </span>
                    )}
                  </span>
                  {course.sittings > 1 && (
                    <Badge variant="secondary">{course.sittings} sittings</Badge>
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
