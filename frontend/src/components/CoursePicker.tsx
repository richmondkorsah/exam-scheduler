import { Search, X } from 'lucide-react'
import { useMemo } from 'react'

import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card'
import { Checkbox } from '@/components/ui/checkbox'
import { Input } from '@/components/ui/input'
import { codeKey } from '@/lib/schedule'
import { cn } from '@/lib/utils'
import type { CourseOption } from '@/types'

type Props = {
  courses: CourseOption[]
  selected: Set<string>
  query: string
  onQueryChange: (query: string) => void
  onToggle: (courseCode: string) => void
  onClear: () => void
}

/**
 * How many matches to put in the DOM at once.
 *
 * The real master timetable carries about 1,150 courses. Rendering them all
 * makes every keystroke janky, and nobody scrolls a list that long anyway —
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

  return (
    <Card
      className="flex max-h-[26rem] flex-col lg:max-h-[calc(100vh-8rem)]"
      data-tour="courses"
    >
      <CardHeader className="flex-row items-start justify-between gap-3">
        <div>
          <CardTitle>Your courses</CardTitle>
          <CardDescription>
            {selected.size === 0
              ? `${courses.length.toLocaleString()} on the timetable`
              : `${selected.size} selected`}
          </CardDescription>
        </div>
        {selected.size > 0 && (
          <Button variant="ghost" size="sm" onClick={onClear}>
            <X />
            Clear
          </Button>
        )}
      </CardHeader>

      <CardContent className="flex min-h-0 flex-1 flex-col gap-3 pt-3">
        <div className="relative">
          <Search className="text-muted-foreground pointer-events-none absolute top-1/2 left-3 size-4 -translate-y-1/2" />
          <Input
            type="search"
            className="pl-9"
            placeholder="Search code or title, e.g. DCIT204"
            value={query}
            onChange={(event) => onQueryChange(event.target.value)}
            aria-label="Search courses"
          />
        </div>

        {matches.length === 0 ? (
          <p className="text-muted-foreground py-8 text-center text-sm">
            No course matches “{query}”.
          </p>
        ) : (
          <div className="scroll-slim min-h-0 flex-1 overflow-y-auto rounded-lg border">
            <ul>
              {shown.map((course) => {
                const checked = selected.has(codeKey(course.courseCode))
                return (
                  <li key={course.courseCode} className="border-b last:border-b-0">
                    <label
                      className={cn(
                        'flex cursor-pointer items-start gap-3 px-3 py-2.5 transition-colors',
                        checked ? 'bg-accent/60' : 'hover:bg-muted/50',
                      )}
                    >
                      <Checkbox
                        className="mt-0.5"
                        checked={checked}
                        onCheckedChange={() => onToggle(course.courseCode)}
                      />
                      <span className="min-w-0 flex-1">
                        <span className="flex items-center gap-2">
                          <span className="font-mono text-sm font-semibold">
                            {course.courseCode}
                          </span>
                          {course.sittings > 1 && (
                            <Badge variant="secondary">{course.sittings} sittings</Badge>
                          )}
                        </span>
                        {course.courseName && (
                          <span className="text-muted-foreground mt-0.5 block text-xs leading-snug">
                            {course.courseName}
                          </span>
                        )}
                      </span>
                    </label>
                  </li>
                )
              })}
            </ul>
            {hidden > 0 && (
              <p className="text-muted-foreground bg-muted/30 border-t px-3 py-2.5 text-center text-xs">
                {hidden.toLocaleString()} more match. Keep typing to narrow it down.
              </p>
            )}
          </div>
        )}
      </CardContent>
    </Card>
  )
}
