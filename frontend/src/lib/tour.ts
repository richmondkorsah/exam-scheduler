import { useCallback, useEffect, useRef, useState } from 'react'

/**
 * Bumped when the steps change enough that someone who has already seen the
 * tour should be shown it again. Stored as the version rather than a boolean
 * so that is possible at all.
 */
const TOUR_VERSION = '1'
const SEEN_KEY = 'exam-scheduler.tour-seen'

/**
 * Whether the tour is open, and how to open it.
 *
 * Auto-starts once per version, and only when `ready` — the panels it points
 * at do not exist until the course list has loaded, and a tour that starts
 * before them is a tour with half its steps missing.
 */
export function useTour(ready: boolean) {
  const [open, setOpen] = useState(false)
  const considered = useRef(false)

  useEffect(() => {
    if (!ready || considered.current) return
    considered.current = true
    let seen: string | null = null
    try {
      seen = localStorage.getItem(SEEN_KEY)
    } catch {
      // A browser refusing storage is a reason to show the tour, not to break.
    }
    if (seen === TOUR_VERSION) return
    // One frame, so the panels are laid out before the tour measures them.
    const frame = requestAnimationFrame(() => setOpen(true))
    return () => cancelAnimationFrame(frame)
  }, [ready])

  const start = useCallback(() => setOpen(true), [])

  const close = useCallback(() => {
    setOpen(false)
    try {
      localStorage.setItem(SEEN_KEY, TOUR_VERSION)
    } catch {
      // Then it shows again next time, which is the harmless way to fail.
    }
  }, [])

  return { open, start, close }
}
