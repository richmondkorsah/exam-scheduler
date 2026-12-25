import { AlertTriangle, CircleHelp, Moon, Sun } from 'lucide-react'
import { useCallback, useEffect, useEffectEvent, useMemo, useState } from 'react'

import { CoursePicker } from '@/components/CoursePicker'
import { PdfStep } from '@/components/PdfStep'
import { SchedulePanel } from '@/components/SchedulePanel'
import { Step, type StepState } from '@/components/Step'
import { Tour } from '@/components/Tour'
import { UploadPanel } from '@/components/UploadPanel'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import {
  downloadFile,
  fetchCourses,
  fetchPreview,
  fetchTimetableInfo,
  generateSchedule,
  openSchedulePreview,
  uploadRegistration,
} from '@/api'
import { findIssues, issueCount } from '@/lib/paper'
import { codeKey, exampleCourse, formatDateRange, periodLine } from '@/lib/schedule'
import { useTour } from '@/lib/tour'
import { cn } from '@/lib/utils'
import type {
  CourseOption,
  RegistrationSchedule,
  ScheduleHeader,
  SchedulePreview,
  ScheduledExam,
  SittingOverride,
  TimetableInfo,
} from '@/types'

/** Selections survive a refresh -- nobody wants to re-tick eight courses. */
const SELECTION_KEY = 'exam-scheduler.selected-courses'
const SITTINGS_KEY = 'exam-scheduler.chosen-sittings'
const OVERRIDES_KEY = 'exam-scheduler.moved-sittings'
/**
 * The heading printed on the PDF, as three separate lines the student can see
 * and change in step 3.
 */
const SCHOOL_KEY = 'exam-scheduler.school'
const PROGRAMME_KEY = 'exam-scheduler.programme'
const LEVEL_KEY = 'exam-scheduler.level'
/**
 * Where older versions kept the last registration's heading, out of sight. It
 * put that registration's level and programme on every PDF afterwards, so it
 * is thrown away rather than carried over.
 */
const OLD_HEADER_KEY = 'exam-scheduler.letterhead'
const THEME_KEY = 'exam-scheduler.theme'

/** Ticking six courses in a row should cost one preview request, not six. */
const PREVIEW_DEBOUNCE_MS = 250

function loadSelection(): Set<string> {
  try {
    const stored = localStorage.getItem(SELECTION_KEY)
    // Normalised on the way in: older versions of the page stored selections in
    // whatever spelling the timetable used.
    return new Set<string>((stored ? JSON.parse(stored) : []).map(codeKey))
  } catch {
    return new Set<string>()
  }
}

/**
 * Which sitting the student is down for, per course.
 *
 * Keyed by course rather than held as a set of ids so that choosing again
 * replaces the previous answer instead of adding a second one.
 */
function loadSittings(): Record<string, number> {
  try {
    const stored = localStorage.getItem(SITTINGS_KEY)
    return stored ? JSON.parse(stored) : {}
  } catch {
    return {}
  }
}

/** The student's own corrections to when they sit a paper, by sitting id. */
function loadOverrides(): Record<number, SittingOverride> {
  try {
    const stored = localStorage.getItem(OVERRIDES_KEY)
    return stored ? JSON.parse(stored) : {}
  } catch {
    return {}
  }
}

function loadLevel(): number {
  const stored = Number(localStorage.getItem(LEVEL_KEY))
  return Number.isInteger(stored) && stored > 0 ? stored : 0
}

function loadTheme(): 'light' | 'dark' {
  const stored = localStorage.getItem(THEME_KEY)
  if (stored === 'light' || stored === 'dark') return stored
  return window.matchMedia('(prefers-color-scheme: dark)').matches ? 'dark' : 'light'
}

function App() {
  const [courses, setCourses] = useState<CourseOption[]>([])
  // Which timetable this is and the days it covers. Only the heading and the
  // upload limit depend on it, so a failure here costs those and nothing else.
  const [info, setInfo] = useState<TimetableInfo | null>(null)
  const [loading, setLoading] = useState(true)
  const [loadError, setLoadError] = useState<string | null>(null)

  // The heading printed on the PDF. Filled in from a registration when one is
  // read, and always on screen in step 3 to be checked or changed. The programme
  // in particular: the portal cuts it to its column width ("BACHELOR OF SCIENCE
  // (MATHEMATICAL SCI"), and only the student knows how it finishes.
  const [school, setSchool] = useState(() => localStorage.getItem(SCHOOL_KEY) ?? '')
  const [programme, setProgramme] = useState(() => localStorage.getItem(PROGRAMME_KEY) ?? '')
  const [level, setLevel] = useState(loadLevel)
  // On a phone, the course list folds away once there are courses, so the
  // timetable is near the top. This opens it again.
  const [editingCourses, setEditingCourses] = useState(false)

  const [selected, setSelected] = useState<Set<string>>(loadSelection)
  const [sittings, setSittings] = useState<Record<string, number>>(loadSittings)
  const [overrides, setOverrides] = useState<Record<number, SittingOverride>>(loadOverrides)
  const [query, setQuery] = useState('')

  const [generating, setGenerating] = useState(false)
  const [previewing, setPreviewing] = useState(false)
  const [generateError, setGenerateError] = useState<string | null>(null)

  const [preview, setPreview] = useState<SchedulePreview | null>(null)
  const [previewLoading, setPreviewLoading] = useState(false)
  const [previewError, setPreviewError] = useState<string | null>(null)
  // Bumped on every (re)load of the course list: the same ticks against a new
  // timetable are a different schedule, so the preview has to be rebuilt.
  const [timetableVersion, setTimetableVersion] = useState(0)

  const [theme, setTheme] = useState<'light' | 'dark'>(loadTheme)

  useEffect(() => {
    document.documentElement.classList.toggle('dark', theme === 'dark')
    localStorage.setItem(THEME_KEY, theme)
  }, [theme])

  const applyCourses = useCallback((loaded: CourseOption[]) => {
    setCourses(loaded)
    setLoadError(null)
    // Drop selections the timetable no longer contains, e.g. after a reissue.
    const available = new Set(loaded.map((course) => codeKey(course.courseCode)))
    setSelected((current) => new Set([...current].filter((code) => available.has(code))))
    // Chosen sittings and corrections are kept. A sitting's id comes from its
    // course, date and time, not from its row, so a stored id still names the
    // same sitting after a reload or a re-exported timetable. When a reissue
    // moves a paper, the old id matches nothing and the server ignores it, so
    // the course shows all its sittings again and nothing lands on the wrong one.
  }, [])

  const failLoad = useCallback((e: unknown) => {
    setLoadError(e instanceof Error ? e.message : 'Could not reach the server.')
  }, [])

  /** Re-reads the course list, for the retry button. */
  const loadCourses = useCallback(async () => {
    fetchTimetableInfo().then(setInfo, () => setInfo(null))
    try {
      applyCourses(await fetchCourses())
      setTimetableVersion((version) => version + 1)
    } catch (e) {
      failLoad(e)
    } finally {
      setLoading(false)
    }
  }, [applyCourses, failLoad])

  // The first load lives in the effect itself so state only ever moves inside
  // the promise callbacks, never synchronously as the component mounts.
  useEffect(() => {
    let active = true
    fetchTimetableInfo()
      .then((loaded) => {
        if (active) setInfo(loaded)
      })
      .catch(() => {
        // The page works without it: the heading loses its dates and the
        // upload is checked by the server alone.
      })
    fetchCourses()
      .then((loaded) => {
        if (active) applyCourses(loaded)
      })
      .catch((e: unknown) => {
        if (active) failLoad(e)
      })
      .finally(() => {
        if (active) setLoading(false)
      })
    return () => {
      active = false
    }
  }, [applyCourses, failLoad])

  useEffect(() => {
    localStorage.setItem(SELECTION_KEY, JSON.stringify([...selected]))
  }, [selected])

  useEffect(() => {
    localStorage.setItem(SITTINGS_KEY, JSON.stringify(sittings))
  }, [sittings])

  useEffect(() => {
    localStorage.setItem(OVERRIDES_KEY, JSON.stringify(overrides))
  }, [overrides])

  useEffect(() => {
    localStorage.setItem(SCHOOL_KEY, school)
    localStorage.setItem(PROGRAMME_KEY, programme)
    localStorage.setItem(LEVEL_KEY, String(level))
    localStorage.removeItem(OLD_HEADER_KEY)
  }, [school, programme, level])

  // A sorted string, not the Set itself: re-running the effect should depend on
  // which courses are ticked, not on the Set being rebuilt.
  const selectionKey = useMemo(() => [...selected].sort().join(','), [selected])

  // Only the chosen sittings of courses still selected: unticking a course must
  // not keep narrowing it if it comes back.
  const chosenSittings = useMemo(
    () =>
      Object.entries(sittings)
        .filter(([code]) => selected.has(code))
        .map(([, id]) => id)
        .sort((a, b) => a - b),
    [sittings, selected],
  )
  const sittingsKey = chosenSittings.join(',')

  const movedSittings = useMemo(() => Object.values(overrides), [overrides])
  const overridesKey = JSON.stringify(movedSittings)

  useEffect(() => {
    if (!selectionKey) {
      return
    }

    const controller = new AbortController()
    // The wait, and the loading flag with it, is inside the timer: ticking a
    // second course before it fires should not flash a loading state.
    const timer = setTimeout(() => {
      setPreviewLoading(true)
      fetchPreview(selectionKey.split(','), chosenSittings, movedSittings, controller.signal)
        .then((result) => {
          setPreview(result)
          setPreviewError(null)
        })
        .catch((e: unknown) => {
          if (controller.signal.aborted) return
          setPreview(null)
          setPreviewError(e instanceof Error ? e.message : 'Could not preview your schedule.')
        })
        .finally(() => {
          if (!controller.signal.aborted) setPreviewLoading(false)
        })
    }, PREVIEW_DEBOUNCE_MS)

    return () => {
      clearTimeout(timer)
      controller.abort()
    }
    // Both lists are rebuilt each render; their contents are what matter.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [selectionKey, sittingsKey, overridesKey, timetableVersion])

  // With nothing ticked there is nothing to preview. Derived rather than
  // written back into state, so clearing the selection cannot leave the last
  // schedule on screen for a frame.
  const hasSelection = selectionKey !== ''

  const hasTimetable = courses.length > 0
  // Held back until there is something to point at. The course list has to
  // have arrived, and where a selection was restored from a previous visit the
  // first preview does too: the timetable, its editable rows and its download
  // buttons are three of the tour's steps, and it drops the steps it cannot see.
  const tour = useTour(
    !loading &&
      !loadError &&
      hasTimetable &&
      (!hasSelection || preview !== null || previewError !== null),
  )

  const toggle = useCallback(
    (courseCode: string) => {
      const next = new Set(selected)
      const key = codeKey(courseCode)
      if (!next.delete(key)) {
        next.add(key)
      }
      setSelected(next)
    },
    [selected],
  )

  /**
   * Takes the courses a registration lists, and its school, programme and level.
   *
   * All of it replaces what was there rather than adding to it: a new
   * registration is a new student, or the same one a year on. Keeping a
   * programme typed for an earlier one is how one student's heading ended up on
   * another's PDF.
   */
  const applyRegistration = useCallback((result: RegistrationSchedule) => {
    const { college, school: schoolName, programme: printed, level: read } = result.header
    setSchool([college, schoolName].filter((line) => line && line.trim() !== '').join(', '))
    setProgramme(printed ?? '')
    setLevel(read > 0 ? read : 0)
    // Empty keys are dropped rather than selected: a course the document listed
    // without a readable code is not a course anyone can be shown a date for.
    setSelected(
      new Set(result.courses.map((course) => codeKey(course.code)).filter((code) => code !== '')),
    )
    setSittings({})
    setOverrides({})
  }, [])

  const addCourse = useCallback(
    (courseCode: string) => setSelected(new Set(selected).add(codeKey(courseCode))),
    [selected],
  )

  /** Puts a course's sittings back to undecided. */
  const clearSitting = useCallback((courseCode: string) => {
    setSittings((current) => {
      const next = { ...current }
      delete next[codeKey(courseCode)]
      return next
    })
  }, [])

  const removeCourse = useCallback(
    (courseCode: string) => {
      const next = new Set(selected)
      next.delete(codeKey(courseCode))
      setSelected(next)
      clearSitting(courseCode)
    },
    [selected, clearSitting],
  )

  /** Settles a twice-examined course on the sitting the student pointed at. */
  const chooseSitting = useCallback((exam: ScheduledExam) => {
    setSittings((current) => ({ ...current, [codeKey(exam.courseCode)]: exam.id }))
  }, [])

  /**
   * Moves a sitting to when the student says they sit it.
   *
   * Merged into any correction already on that sitting, so setting the date and
   * then the time gives both rather than the second replacing the first.
   */
  const moveSitting = useCallback((override: SittingOverride) => {
    setOverrides((current) => ({
      ...current,
      [override.sittingId]: { ...current[override.sittingId], ...override },
    }))
  }, [])

  const restoreSitting = useCallback((sittingId: number) => {
    setOverrides((current) => {
      const next = { ...current }
      delete next[sittingId]
      return next
    })
  }, [])

  async function generate() {
    setGenerating(true)
    setGenerateError(null)
    try {
      downloadFile(await generateSchedule([...selected], chosenSittings, movedSittings, letterhead))
    } catch (e) {
      setGenerateError(e instanceof Error ? e.message : 'Could not build your schedule.')
    } finally {
      setGenerating(false)
    }
  }

  // The semester comes from the timetable, never from a registration, which
  // may be last year's.
  const period = info ? periodLine(info.title, info.provisional) : ''

  /**
   * The heading exactly as step 3 shows it. The university is left blank for
   * the server to fill in, since it's the server's name for whose timetable
   * this is.
   */
  const letterhead: ScheduleHeader = {
    university: '',
    college: '',
    school: school.trim(),
    programme: programme.trim(),
    period,
    level,
  }

  // A real course from this timetable for the "e.g." in search boxes and the
  // tour, so the examples can't name a course that isn't on it.
  const example = useMemo(() => exampleCourse(courses, selected), [courses, selected])

  /**
   * Opens the PDF in a new tab, where the browser's viewer shows it as it will
   * print, with its own print and save buttons.
   */
  async function showPreview() {
    setPreviewing(true)
    setGenerateError(null)
    try {
      await openSchedulePreview(() =>
        generateSchedule([...selected], chosenSittings, movedSittings, letterhead),
      )
    } catch (e) {
      setGenerateError(e instanceof Error ? e.message : 'Could not build your schedule.')
    } finally {
      setPreviewing(false)
    }
  }

  const canPreview = hasSelection && !previewError && (preview?.exams.length ?? 0) > 0

  // Ctrl+P (Cmd+P on a Mac) opens the PDF rather than printing this page,
  // because the PDF is the copy worth printing. With nothing to put in it,
  // the browser prints the page as usual.
  const onPrintShortcut = useEffectEvent((event: KeyboardEvent) => {
    if (!(event.ctrlKey || event.metaKey) || event.shiftKey || event.altKey) return
    if (event.key.toLowerCase() !== 'p' || !canPreview) return
    event.preventDefault()
    if (!previewing) void showPreview()
  })

  useEffect(() => {
    const listener = (event: KeyboardEvent) => onPrintShortcut(event)
    window.addEventListener('keydown', listener)
    return () => window.removeEventListener('keydown', listener)
  }, [])

  const ready = !loading && !loadError && hasTimetable

  const coursesFolded = hasSelection && !editingCourses
  const issues = hasSelection && preview ? issueCount(findIssues(preview.exams)) : 0
  const pdfState: StepState = canPreview && issues === 0 ? 'current' : 'waiting'

  return (
    <div className="min-h-svh">
      {/*
        The first Tab on the page. Without it a keyboard reaches the timetable
        only after the header and the whole of step 1.
      */}
      <a
        href="#schedule-heading"
        onClick={(event) => {
          event.preventDefault()
          const heading = document.getElementById('schedule-heading')
          heading?.focus()
          heading?.scrollIntoView({ block: 'start' })
        }}
        className="bg-primary text-primary-foreground sr-only z-30 rounded-md px-4 py-2 font-medium focus:not-sr-only focus:fixed focus:top-2 focus:left-2"
      >
        Skip to your timetable
      </a>
      <header className="bg-card sticky top-0 z-20 border-b print:hidden">
        <div className="mx-auto flex min-h-14 max-w-[84rem] items-center gap-3 px-4 py-2 sm:px-6">
          <div className="flex min-w-0 flex-1 flex-col sm:flex-row sm:items-baseline sm:gap-3">
            <h1 className="text-[1.0625rem] font-semibold">Exam Scheduler</h1>
            {info && (
              <p className="text-muted-foreground text-note figures">
                {info.title}
                {/* The dates are on the timetable too; a phone header has no room for both. */}
                {info.firstDate && info.lastDate && (
                  <span className="hidden sm:inline">
                    , {formatDateRange(info.firstDate, info.lastDate)}
                  </span>
                )}
              </p>
            )}
          </div>
          {info?.provisional && (
            <Badge variant="warning" title="This timetable is provisional, so dates can still change.">
              {/* One flex item, or the badge's gap opens up before the comma. */}
              <span>
                Provisional<span className="hidden sm:inline">, dates may change</span>
              </span>
            </Badge>
          )}
          <div className="-mr-2 flex">
            <Button
              variant="ghost"
              size="icon"
              aria-label="Show me around"
              title="Show me around"
              onClick={tour.start}
            >
              <CircleHelp className="size-5" />
            </Button>
            <Button
              variant="ghost"
              size="icon"
              aria-label={theme === 'dark' ? 'Switch to light theme' : 'Switch to dark theme'}
              title={theme === 'dark' ? 'Light theme' : 'Dark theme'}
              onClick={() => setTheme(theme === 'dark' ? 'light' : 'dark')}
            >
              {theme === 'dark' ? <Sun className="size-5" /> : <Moon className="size-5" />}
            </Button>
          </div>
        </div>
      </header>

      {!ready ? (
        <main className="mx-auto max-w-[84rem] px-4 py-8 sm:px-6">
          {loading && <p className="text-muted-foreground">Loading the timetable…</p>}

          {loadError && (
            <p className="text-destructive flex flex-wrap items-center gap-x-2" role="alert">
              <AlertTriangle className="size-4 shrink-0" />
              {loadError}
              <Button
                variant="link"
                size="sm"
                className="px-1"
                onClick={() => {
                  setLoading(true)
                  void loadCourses()
                }}
              >
                Try again
              </Button>
            </p>
          )}

          {/*
            Nothing to pick from now means the server started without its
            timetable, which is an operator's problem and not something a
            student can fix by uploading anything. Say so plainly instead of
            showing an empty page.
          */}
          {!loading && !loadError && !hasTimetable && (
            <p className="text-muted-foreground flex items-center gap-2" role="status">
              <AlertTriangle className="size-4 shrink-0" />
              No timetable is loaded on the server. Nothing can be scheduled until there is one.
            </p>
          )}
        </main>
      ) : (
        <main className="mx-auto max-w-[84rem] px-4 pt-4 pb-16 sm:px-6 sm:pt-5">
          <p className="text-muted-foreground mb-4 max-w-[72ch] print:hidden">
            Pick out your papers from the exam timetable, check them, then download them as a PDF
            you can print.
          </p>

          <div className="grid gap-4 lg:grid-cols-[23rem_minmax(0,1fr)] lg:items-start lg:gap-5">
            <Step
              number={1}
              title="Add your courses"
              id="courses-heading"
              state={hasSelection ? 'done' : 'current'}
              status={hasSelection ? `${selected.size} added` : undefined}
              className={cn(
                'flex flex-col print:hidden',
                'lg:sticky lg:top-[4.5rem] lg:max-h-[calc(100svh-5.5rem)]',
              )}
            >
              {/*
                On a phone, once there are courses, the way to add them folds
                away to a line saying which, so the timetable is the next thing
                on screen rather than a long list of every course.
              */}
              {coursesFolded && (
                <div className="flex flex-col items-start gap-3 px-4 pb-4 sm:px-5 lg:hidden">
                  <p className="code text-muted-foreground text-[0.9375rem] leading-relaxed">
                    {[...selected].sort().join(', ')}
                  </p>
                  <Button variant="outline" size="sm" onClick={() => setEditingCourses(true)}>
                    Add or remove courses
                  </Button>
                </div>
              )}
              <div
                className={cn(
                  'flex min-h-0 flex-col gap-5 px-4 pb-4 sm:px-5 lg:flex-1',
                  coursesFolded && 'hidden lg:flex',
                )}
              >
                <UploadPanel
                  title="Upload your registration"
                  hint="Your Proof of Registration from the student portal, as a PDF. Every course on it is added for you."
                  busyLabel="Reading your registration…"
                  upload={(file) => uploadRegistration(file, info?.uploadLimitBytes)}
                  anchor="registration"
                  onUploaded={applyRegistration}
                  summarise={(result) => registrationSummary(result)}
                />

                <CoursePicker
                  courses={courses}
                  selected={selected}
                  query={query}
                  onQueryChange={setQuery}
                  onToggle={toggle}
                  onClear={() => setSelected(new Set())}
                  example={example}
                />
              </div>
            </Step>

            <div className="flex min-w-0 flex-col gap-4 lg:gap-5">
              <SchedulePanel
                empty={!hasSelection}
                preview={preview}
                loading={previewLoading}
                error={previewError}
                example={example}
                courses={courses}
                onAddCourse={addCourse}
                onRemoveCourse={removeCourse}
                onChooseSitting={chooseSitting}
                onClearSitting={clearSitting}
                onMoveSitting={moveSitting}
                onRestoreSitting={restoreSitting}
              />

              <PdfStep
                state={pdfState}
                info={info}
                exams={hasSelection && !previewError ? (preview?.exams ?? []) : []}
                issues={issues}
                school={school}
                onSchoolChange={setSchool}
                programme={programme}
                onProgrammeChange={setProgramme}
                level={level}
                onLevelChange={setLevel}
                period={period}
                generating={generating}
                previewing={previewing}
                generateError={generateError}
                onGenerate={() => void generate()}
                onPreview={() => void showPreview()}
              />
            </div>
          </div>
        </main>
      )}

      <Tour open={tour.open} onClose={tour.close} example={example} />
    </div>
  )
}

/**
 * What was read from a registration, as a sentence: "Read 6 courses from your
 * registration for level 300, first semester, 2025/2026."
 */
function registrationSummary(result: RegistrationSchedule) {
  const count = result.courses.length
  const { level, period } = result.header
  return (
    <>
      Read <strong>{count}</strong> course{count === 1 ? '' : 's'} from your registration
      {level > 0 && <> for level {level}</>}
      {period && <>, {period.toLowerCase()}</>}.
    </>
  )
}

export default App
