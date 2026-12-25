import { Search, X } from 'lucide-react'
import { useEffect, useId, useMemo, useRef, useState, type KeyboardEvent } from 'react'

import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Checkbox } from '@/components/ui/checkbox'
import { Input } from '@/components/ui/input'
// The schedule's own casing, so a course reads the same in the list and on it.
import { displayTitle } from '@/lib/paper'
import { codeKey, exampleTitleWord } from '@/lib/schedule'
import { cn } from '@/lib/utils'
import type { CourseOption } from '@/types'

type Props = {
  courses: CourseOption[]
  selected: Set<string>
  query: string
  onQueryChange: (query: string) => void
  onToggle: (courseCode: string) => void
  onClear: () => void
  /** A real course on this timetable, to show what a search looks like. */
  example: CourseOption | null
}

/**
 * How many matches to put in the DOM at once.
 *
 * The real master timetable carries about 1,200 courses. Rendering them all
 * makes every keystroke janky, and nobody scrolls a list that long anyway;
 * past this many the honest answer is "search for it".
 */
const RENDER_LIMIT = 120

export function CoursePicker({
  courses,
  selected,
  query,
  onQueryChange,
  onToggle,
  onClear,
  example,
}: Props) {
  const matches = useMemo(() => {
    const needle = query.trim().toLowerCase().replace(/\s+/g, '')
    if (!needle) return courses
    return courses.filter((course) =>
      (course.courseCode + (course.courseName ?? ''))
        .toLowerCase()
        .replace(/\s+/g, '')
        .includes(needle),
    )
  }, [courses, query])

  // Ticked courses stay on screen even when the search no longer matches them,
  // so you can always see and undo what you have chosen.
  const shown = useMemo(() => {
    const picked = matches.filter((course) => selected.has(codeKey(course.courseCode)))
    const rest = matches.filter((course) => !selected.has(codeKey(course.courseCode)))
    return [...picked, ...rest.slice(0, Math.max(0, RENDER_LIMIT - picked.length))]
  }, [matches, selected])

  const hidden = matches.length - shown.length

  /*
   * The list is one stop on the Tab key, not 120. Only one tick in it can take
   * focus by Tab, the one last used, and the arrow keys move between them, as
   * in any list of options. Before, a keyboard reached the timetable only after
   * tabbing past every course on screen.
   */
  const list = useRef<HTMLUListElement>(null)
  const hintId = useId()
  const [active, setActive] = useState<string | null>(null)
  const firstKey = shown[0] ? codeKey(shown[0].courseCode) : null
  const activeKey =
    active && shown.some((course) => codeKey(course.courseCode) === active) ? active : firstKey

  /*
   * Unticking a course can take its row off the list: with no search typed,
   * a ticked course is only shown because it's ticked. The tick that had focus
   * goes with it, so focus moves to whichever row is now in its place.
   */
  const refocusAt = useRef<number | null>(null)
  useEffect(() => {
    const at = refocusAt.current
    refocusAt.current = null
    if (at === null || list.current?.contains(document.activeElement)) return
    const boxes = [...(list.current?.querySelectorAll<HTMLElement>('[role=checkbox]') ?? [])]
    boxes[Math.min(at, boxes.length - 1)]?.focus()
  }, [selected])

  function move(event: KeyboardEvent) {
    const boxes = [...(list.current?.querySelectorAll<HTMLElement>('[role=checkbox]') ?? [])]
    if (boxes.length === 0) return
    const at = boxes.indexOf(document.activeElement as HTMLElement)
    const next =
      event.key === 'ArrowDown' ? Math.min(at + 1, boxes.length - 1)
      : event.key === 'ArrowUp' ? Math.max(at - 1, 0)
      : event.key === 'Home' ? 0
      : event.key === 'End' ? boxes.length - 1
      : null
    if (next === null) return
    event.preventDefault()
    boxes[next].focus()
    boxes[next].scrollIntoView({ block: 'nearest' })
  }

  const word = exampleTitleWord(example)
  // Short enough not to be cut off in a 320px column; the field is labelled
  // "Search courses" for anyone who can't see the magnifier.
  const placeholder = example
    ? `e.g. ${example.courseCode}${word ? ` or ${word}` : ''}`
    : 'Course code or title'

  return (
    <section
      className="flex max-h-[32rem] min-h-0 flex-col gap-2.5 lg:max-h-none lg:min-h-[16rem] lg:flex-1"
      data-tour="courses"
    >
      <div className="flex items-start justify-between gap-3">
        <div>
          <h3 className="font-semibold">Or tick them yourself</h3>
          <p className="text-muted-foreground text-note figures mt-0.5">
            {selected.size === 0
              ? `Search ${courses.length.toLocaleString()} courses by code or title`
              : `${selected.size} ticked, shown first`}
          </p>
        </div>
        {selected.size > 0 && (
          <Button variant="ghost" size="sm" className="text-muted-foreground -mt-1 -mr-2" onClick={onClear}>
            <X />
            Clear
          </Button>
        )}
      </div>

      <div className="relative">
        <Search className="text-muted-foreground pointer-events-none absolute top-1/2 left-3 size-4 -translate-y-1/2" />
        <Input
          type="search"
          className="pl-9"
          placeholder={placeholder}
          value={query}
          onChange={(event) => onQueryChange(event.target.value)}
          onKeyDown={(event) => {
            // Down from the search goes into the list, to the tick last used.
            if (event.key !== 'ArrowDown') return
            const box = list.current?.querySelector<HTMLElement>('[role=checkbox][tabindex="0"]')
            if (!box) return
            event.preventDefault()
            box.focus()
          }}
          aria-label="Search courses"
        />
      </div>

      {matches.length === 0 ? (
        <p className="text-muted-foreground py-6">No course matches “{query}”.</p>
      ) : (
        <div className="scroll-slim -mx-1 min-h-0 flex-1 overflow-y-auto px-1">
          <p id={hintId} className="sr-only">
            Use the up and down arrow keys to move through the courses, and Space to tick one.
          </p>
          <ul
            ref={list}
            aria-label="Courses on the timetable"
            aria-describedby={hintId}
            onKeyDown={move}
            className="flex flex-col gap-0.5"
          >
            {shown.map((course) => {
              const key = codeKey(course.courseCode)
              const checked = selected.has(key)
              return (
                <li key={course.courseCode}>
                  <label
                    className={cn(
                      'relative flex cursor-pointer items-start gap-3 rounded-md px-2.5 py-2 transition-colors',
                      checked ? 'bg-selected' : 'hover:bg-accent',
                    )}
                  >
                    <Checkbox
                      className="mt-0.5"
                      checked={checked}
                      onCheckedChange={() => {
                        refocusAt.current = shown.indexOf(course)
                        onToggle(course.courseCode)
                      }}
                      tabIndex={key === activeKey ? 0 : -1}
                      onFocus={() => setActive(key)}
                    />
                    <span className="min-w-0 flex-1">
                      <span className="flex flex-wrap items-baseline gap-x-2">
                        <span className="code">{course.courseCode}</span>
                        {course.sittings > 1 && (
                          <Badge>{course.sittings} sittings</Badge>
                        )}
                      </span>
                      {course.courseName && (
                        <span className="text-muted-foreground text-note mt-0.5 block">
                          {displayTitle(course.courseName)}
                        </span>
                      )}
                    </span>
                  </label>
                </li>
              )
            })}
          </ul>
          {hidden > 0 && (
            <p className="text-muted-foreground text-note px-2.5 py-3">
              {hidden.toLocaleString()} more match. Keep typing to narrow it down.
            </p>
          )}
        </div>
      )}
    </section>
  )
}
