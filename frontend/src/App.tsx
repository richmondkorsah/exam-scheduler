import { AlertTriangle, CircleHelp, GraduationCap, Moon, Sun } from 'lucide-react'
import { useCallback, useEffect, useMemo, useState } from 'react'

import { CoursePicker } from '@/components/CoursePicker'
import { SchedulePanel } from '@/components/SchedulePanel'
import { Tour } from '@/components/Tour'
import { UploadPanel } from '@/components/UploadPanel'
import { Button } from '@/components/ui/button'
import { Card } from '@/components/ui/card'
import { Input } from '@/components/ui/input'
import {
  downloadFile,
  fetchCourses,
  fetchPreview,
  generateSchedule,
  uploadRegistration,
} from '@/api'
import { codeKey } from '@/lib/schedule'
import { useTour } from '@/lib/tour'
import type {
  CourseOption,
  RegistrationSchedule,
  ScheduleHeader,
  SchedulePreview,
  ScheduledExam,
  SittingOverride,
} from '@/types'

/** Selections survive a refresh -- nobody wants to re-tick eight courses. */
const SELECTION_KEY = 'exam-scheduler.selected-courses'
const SITTINGS_KEY = 'exam-scheduler.chosen-sittings'
const OVERRIDES_KEY = 'exam-scheduler.moved-sittings'
const HEADER_KEY = 'exam-scheduler.letterhead'
const PROGRAMME_KEY = 'exam-scheduler.programme'
const THEME_KEY = 'exam-scheduler.theme'

/** Ticking six courses in a row should cost one preview request, not six. */
const PREVIEW_DEBOUNCE_MS = 250

function loadSelection(): Set<string> {
  try {
    const stored = localStorage.getItem(SELECTION_KEY)
    // Normalised on the way in: selections stored before the two pickers had to
    // agree were kept in whatever spelling the timetable used.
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

/**
 * The letterhead from the last registration read on this browser.
 *
 * Kept with the rest of the student's state rather than in memory alone: the
 * ticks survive a refresh, and a schedule that quietly lost its heading because
 * the page was reloaded is the sort of difference nobody notices until the PDF
 * is printed.
 */
function loadHeader(): ScheduleHeader | null {
  try {
    const stored = localStorage.getItem(HEADER_KEY)
    return stored ? (JSON.parse(stored) as ScheduleHeader) : null
  } catch {
    return null
  }
}

function loadTheme(): 'light' | 'dark' {
  const stored = localStorage.getItem(THEME_KEY)
  if (stored === 'light' || stored === 'dark') return stored
  return window.matchMedia('(prefers-color-scheme: dark)').matches ? 'dark' : 'light'
}

function App() {
  const [courses, setCourses] = useState<CourseOption[]>([])
  const [loading, setLoading] = useState(true)
  const [loadError, setLoadError] = useState<string | null>(null)

  // What the student's own registration said, once they have uploaded one. The
  // header rides along on the download so the PDF keeps its letterhead after
  // they choose a sitting or correct a date.
  const [header, setHeader] = useState<ScheduleHeader | null>(loadHeader)
  // The programme printed on the schedule. Typed rather than looked up: the
  // portal truncates it to its column width ("BACHELOR OF SCIENCE (MATHEMATICAL
  // SCI"), and only the student knows how it finishes.
  const [programme, setProgramme] = useState(() => localStorage.getItem(PROGRAMME_KEY) ?? '')

  const [selected, setSelected] = useState<Set<string>>(loadSelection)
  const [sittings, setSittings] = useState<Record<string, number>>(loadSittings)
  const [overrides, setOverrides] = useState<Record<number, SittingOverride>>(loadOverrides)
  const [query, setQuery] = useState('')

  const [generating, setGenerating] = useState(false)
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
    // Drop selections that a newly uploaded timetable no longer contains.
    const available = new Set(loaded.map((course) => codeKey(course.courseCode)))
    setSelected((current) => new Set([...current].filter((code) => available.has(code))))
    // Sitting ids belong to the rows of one upload, so a new timetable makes
    // every stored choice and correction meaningless rather than merely stale.
    setSittings({})
    setOverrides({})
  }, [])

  const failLoad = useCallback((e: unknown) => {
    setLoadError(e instanceof Error ? e.message : 'Could not reach the server.')
  }, [])

  /** Re-reads the course list, for the retry button. */
  const loadCourses = useCallback(async () => {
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
    localStorage.setItem(PROGRAMME_KEY, programme)
  }, [programme])

  useEffect(() => {
    if (header) {
      localStorage.setItem(HEADER_KEY, JSON.stringify(header))
    } else {
      localStorage.removeItem(HEADER_KEY)
    }
  }, [header])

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
  // first preview does too: the stat cards, the schedule and its editable rows
  // are three of the tour's steps, and it drops the steps it cannot see.
  const tour = useTour(
    !loading &&
      !loadError &&
      hasTimetable &&
      (!hasSelection || preview !== null || previewError !== null),
  )

  const toggle = useCallback((courseCode: string) => {
    setSelected((current) => {
      const next = new Set(current)
      const key = codeKey(courseCode)
      if (!next.delete(key)) {
        next.add(key)
      }
      return next
    })
  }, [])

  /**
   * Takes the courses a registration lists, and keeps its letterhead.
   *
   * The selection is replaced rather than added to: the registration is the
   * authority on what the student sits, so whatever was ticked before it is
   * not a second opinion worth merging.
   */
  const applyRegistration = useCallback((result: RegistrationSchedule) => {
    setHeader(result.header)
    // Offered as a starting point, not imposed: what the portal printed is
    // usually right and always cut short, so it is put in the box to be finished.
    setProgramme((current) => (current.trim() === '' ? result.header.programme : current))
    // Empty keys are dropped rather than selected: a course the document listed
    // without a readable code is not a course anyone can be shown a date for.
    setSelected(
      new Set(result.courses.map((course) => codeKey(course.code)).filter((code) => code !== '')),
    )
    setSittings({})
    setOverrides({})
  }, [])

  const addCourse = useCallback((courseCode: string) => {
    setSelected((current) => new Set(current).add(codeKey(courseCode)))
  }, [])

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
      const key = codeKey(courseCode)
      setSelected((current) => {
        const next = new Set(current)
        next.delete(key)
        return next
      })
      clearSitting(courseCode)
    },
    [clearSitting],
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

  /**
   * The letterhead as it will be printed: whatever the registration supplied,
   * with the typed programme over the top.
   *
   * Null only when there is neither, in which case the PDF is printed with no
   * institution block at all -- there is then nothing true to put in one.
   */
  const letterhead: ScheduleHeader | null = (() => {
    const typed = programme.trim()
    if (!header && typed === '') {
      return null
    }
    const base: ScheduleHeader = header ?? {
      university: '',
      college: '',
      school: '',
      programme: '',
      period: '',
      level: 0,
    }
    return typed === '' ? base : { ...base, programme: typed }
  })()

  return (
    <div className="min-h-svh">
      <header className="bg-background/80 sticky top-0 z-10 border-b backdrop-blur">
        <div className="mx-auto flex max-w-[1400px] items-center gap-3 px-4 py-3 sm:px-6">
          <div className="bg-primary text-primary-foreground flex size-9 items-center justify-center rounded-lg">
            <GraduationCap className="size-5" />
          </div>
          <div className="min-w-0 flex-1">
            <h1 className="text-base leading-tight font-semibold tracking-tight">Exam Scheduler</h1>
            <p className="text-muted-foreground text-xs leading-tight">
              Your exam dates and times, as a PDF you can print.
            </p>
          </div>
          <Button
            variant="ghost"
            size="icon"
            aria-label="Show me around"
            title="Show me around"
            onClick={tour.start}
          >
            <CircleHelp className="size-4" />
          </Button>
          <Button
            variant="ghost"
            size="icon"
            aria-label={theme === 'dark' ? 'Switch to light theme' : 'Switch to dark theme'}
            onClick={() => setTheme(theme === 'dark' ? 'light' : 'dark')}
          >
            {theme === 'dark' ? <Sun className="size-4" /> : <Moon className="size-4" />}
          </Button>
        </div>
      </header>

      <main className="mx-auto flex max-w-[1400px] flex-col gap-4 px-4 py-5 sm:px-6">
        <UploadPanel
          title="Your registration"
          hint="from the student portal"
          forceOpen={false}
          intro="Get your Proof of Registration from the student portal and drop it here."
          busyLabel="Reading your registration…"
          upload={uploadRegistration}
          anchor="registration"
          onUploaded={applyRegistration}
          summarise={(result) => (
            <>
              Read <strong>{result.courses.length}</strong> registered course
              {result.courses.length === 1 ? '' : 's'}
              {result.header.level > 0 && <> · Level {result.header.level}</>}
              {result.header.period && <> · {result.header.period}</>}.
            </>
          )}
        />


        <Card className="px-5 py-4" data-tour="programme">
          <label className="flex flex-col gap-1.5 sm:flex-row sm:items-center sm:gap-3">
            <span className="text-sm font-medium whitespace-nowrap">Programme</span>
            <Input
              value={programme}
              onChange={(event) => setProgramme(event.target.value)}
              placeholder="e.g. BSc Computer Science"
              aria-label="Programme name, printed on your schedule"
              className="sm:max-w-sm"
            />
            <span className="text-muted-foreground text-xs">
              Printed on your schedule. The portal cuts it short, so finish it here.
            </span>
          </label>
        </Card>

        {loading && <p className="text-muted-foreground py-10 text-center text-sm">Loading courses…</p>}

        {loadError && (
          <p className="text-destructive flex items-center gap-2 text-sm" role="alert">
            <AlertTriangle className="size-4 shrink-0" />
            {loadError}
            <Button
              variant="link"
              size="sm"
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
          timetable, which is an operator's problem and not something a student
          can fix by uploading anything. Say so plainly instead of showing an
          empty page.
        */}
        {!loading && !loadError && !hasTimetable && (
          <p className="text-muted-foreground flex items-center gap-2 text-sm" role="status">
            <AlertTriangle className="size-4 shrink-0" />
            No timetable is loaded on the server. Nothing can be scheduled until there is one.
          </p>
        )}

        {!loading && !loadError && hasTimetable && (
          <div className="grid items-start gap-4 lg:grid-cols-[minmax(18rem,22rem)_minmax(0,1fr)]">
            <div className="flex min-w-0 flex-col gap-3 lg:sticky lg:top-[4.5rem]">
              <CoursePicker
                courses={courses}
                selected={selected}
                query={query}
                onQueryChange={setQuery}
                onToggle={toggle}
                onClear={() => setSelected(new Set())}
              />
            </div>

            <SchedulePanel
              preview={hasSelection ? preview : null}
              loading={hasSelection && previewLoading}
              error={hasSelection ? previewError : null}
              generating={generating}
              generateError={generateError}
              onGenerate={() => void generate()}
              courses={courses}
              onAddCourse={addCourse}
              onRemoveCourse={removeCourse}
              onChooseSitting={chooseSitting}
              onClearSitting={clearSitting}
              onMoveSitting={moveSitting}
              onRestoreSitting={restoreSitting}
            />
          </div>
        )}
      </main>

      <Tour open={tour.open} onClose={tour.close} />
    </div>
  )
}

export default App
