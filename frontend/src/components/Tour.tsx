import { X } from 'lucide-react'
import { useCallback, useEffect, useLayoutEffect, useRef, useState, type ReactNode } from 'react'

import { Button } from '@/components/ui/button'
import { exampleTitleWord } from '@/lib/schedule'
import { cn } from '@/lib/utils'
import type { CourseOption } from '@/types'

type Step = {
  id: string
  /**
   * The `data-tour` name of the element to spotlight.
   *
   * A step with no target is a plain modal in the middle of the screen. A step
   * whose target is not on the page when the tour starts is dropped -- half of
   * this app only exists once some courses are ticked, and pointing at an
   * empty patch of screen explains nothing.
   */
  target?: string
  title: string
  body: ReactNode
}

/**
 * A step's list of cases. Bulleted rather than run together in a paragraph:
 * every line here is a different problem a student might have, and a reader
 * with one of them should be able to find their line without reading the
 * other three.
 */
function Cases({ children }: { children: ReactNode }) {
  return <ul className="marker:text-muted-foreground list-disc space-y-1.5 pl-4">{children}</ul>
}

/** What a Mac calls the print shortcut, and what everything else does. */
function printShortcut(): string {
  return /Mac|iPhone|iPad/.test(navigator.userAgent) ? '⌘P' : 'Ctrl+P'
}

/**
 * How to search, said with a course that is on the timetable now.
 *
 * The example used to be typed in here, and the course typed in stopped being
 * examined the semester after. With no timetable loaded there is no honest
 * example to give, so the sentence goes without one.
 */
function searchHint(example: CourseOption | null): ReactNode {
  if (!example) {
    return <>Type a course code or part of a course title.</>
  }
  const word = exampleTitleWord(example)
  return (
    <>
      Type a course code like <strong>{example.courseCode}</strong>
      {word && (
        <>
          , or part of a title like <strong>{word}</strong>
        </>
      )}
      .
    </>
  )
}

function stepsFor(example: CourseOption | null): Step[] {
  return [
    {
      id: 'welcome',
      title: 'Make your exam timetable',
      body: (
        <>
          <p>There are three steps:</p>
          <Cases>
            <li>Add the courses you're sitting.</li>
            <li>Check the date and time of each paper.</li>
            <li>Download them as a PDF to print.</li>
          </Cases>
          <p className="text-muted-foreground text-note">
            This tour takes about a minute. Press Esc to leave it.
          </p>
        </>
      ),
    },
    {
      id: 'registration',
      target: 'registration',
      title: 'Upload your registration',
      body: (
        <>
          <p>
            Download your <strong>Proof of Registration</strong> from the student portal. It's a
            PDF.
          </p>
          <p>
            Drop it on this box, or click the box to choose the file. Every course listed on it
            gets ticked for you.
          </p>
        </>
      ),
    },
    {
      id: 'courses',
      target: 'courses',
      title: 'No registration? Find your courses here',
      body: (
        <>
          <p>{searchHint(example)} Then tick every course you're sitting.</p>
          <p className="text-muted-foreground text-note">
            Each course you tick moves to the top of the list. They're still ticked if you close
            the page and come back.
          </p>
        </>
      ),
    },
    {
      id: 'schedule',
      target: 'schedule',
      title: 'Your exam timetable',
      body: (
        <>
          <p>Every paper you're sitting, soonest first, with its date, time and exam mode.</p>
          <p>
            Anything you need to sort out, like a clash or a course that's examined twice, is
            listed above the papers.
          </p>
        </>
      ),
    },
    {
      id: 'corrections',
      target: 'corrections',
      title: "Fix anything that's wrong",
      body: (
        <>
          <p>The timetable isn't always right for you. Fix it here:</p>
          <Cases>
            <li>
              <strong>Course you're not sitting?</strong> Click the X on its row.
            </li>
            <li>
              <strong>Course missing?</strong> Tick it in the course list.
            </li>
            <li>
              <strong>Paper was moved?</strong> Click the pencil on its row to change the date and
              time.
            </li>
            <li>
              <strong>Two dates on one course?</strong> It's examined twice. Pick the sitting
              you're going to.
            </li>
          </Cases>
          <p className="text-muted-foreground text-note">
            Anything you change prints in italic and is marked on the PDF, so it can't be mistaken
            for the official time.
          </p>
        </>
      ),
    },
    {
      id: 'programme',
      target: 'programme',
      title: 'Check the top of your PDF',
      body: (
        <>
          <p>
            Your school, programme and level are printed here. Uploading a registration fills them
            in, and you can change any of them.
          </p>
          <p>The portal cuts long programme names short, so you might see:</p>
          <p className="text-muted-foreground">Bachelor of Science</p>
          <p>
            Finish it yourself: <strong>Bachelor of Science (Mathematical Science)</strong>.
          </p>
        </>
      ),
    },
    {
      id: 'download',
      target: 'download',
      title: 'Download your PDF',
      body: (
        <>
          <p>
            <strong>Open in a new tab</strong> shows it in your browser, where you can check it and
            print it. {printShortcut()} does the same. It's only on a computer.
          </p>
          <p>
            <strong>Download PDF</strong> saves it. It's landscape A4, with the date, time, course
            code, title and exam mode of each paper.
          </p>
        </>
      ),
    },
    {
      id: 'done',
      title: "That's it",
      body: (
        <>
          <p>
            Open this tour again with the <strong>?</strong> button at the top of the page.
          </p>
          <p className="text-muted-foreground text-note">
            Your registration is read and thrown away, never stored. Your ticks and edits stay in
            this browser.
          </p>
        </>
      ),
    },
  ]
}

/** Room left for the sticky header when scrolling a step's target into view. */
const HEADER_INSET = 76
/** Between the spotlight and the card, and between the card and the edge. */
const GAP = 14
const MARGIN = 16
const PAD = 8
const CARD_WIDTH = 360
/** Below this the card is a sheet at the bottom; there is no room beside anything. */
const NARROW = 640

type Rect = { top: number; left: number; width: number; height: number }
type Size = { width: number; height: number }

function find(target: string | undefined): HTMLElement | null {
  if (!target) return null
  return document.querySelector<HTMLElement>(`[data-tour="${target}"]`)
}

/** On screen at all: a `hidden md:block` wrapper measures as a zero-sized box. */
function isVisible(el: HTMLElement | null): el is HTMLElement {
  if (!el) return false
  const rect = el.getBoundingClientRect()
  return rect.width > 0 && rect.height > 0
}

function rectOf(el: HTMLElement): Rect {
  const { top, left, width, height } = el.getBoundingClientRect()
  return { top, left, width, height }
}

/** Sub-pixel differences are not movement, and re-rendering on them is jitter. */
function sameRect(a: Rect | null, b: Rect | null): boolean {
  if (a === b) return true
  if (!a || !b) return false
  return (
    Math.abs(a.top - b.top) < 0.5 &&
    Math.abs(a.left - b.left) < 0.5 &&
    Math.abs(a.width - b.width) < 0.5 &&
    Math.abs(a.height - b.height) < 0.5
  )
}

function clamp(value: number, low: number, high: number): number {
  return Math.min(Math.max(value, low), Math.max(low, high))
}

/**
 * A full-screen rectangle with a rectangular bite taken out of it.
 *
 * The slit down the left edge is the standard way to express a hole as a
 * single ring-free path: it has zero width, so it does not show. Done with
 * `polygon(evenodd, …)` instead this would be two clean rectangles, but the
 * fill-rule argument is younger than the browsers students actually use.
 */
function keyhole(hole: { top: number; left: number; right: number; bottom: number }): string {
  const l = `${hole.left}px`
  const t = `${hole.top}px`
  const r = `${hole.right}px`
  const b = `${hole.bottom}px`
  return `polygon(0 0, 0 100%, ${l} 100%, ${l} ${t}, ${r} ${t}, ${r} ${b}, ${l} ${b}, ${l} 100%, 100% 100%, 100% 0)`
}

/**
 * Scrolls a step's target into the band between the sticky header and the card.
 *
 * `scrollIntoView({ block: 'center' })` would do most of this, but it centres
 * in the whole viewport -- which on a phone puts the target behind the sheet
 * the tour has just put at the bottom of the screen.
 */
function reveal(el: HTMLElement, bottomInset: number, smooth: boolean) {
  const rect = el.getBoundingClientRect()
  const viewport = window.innerHeight
  const space = viewport - bottomInset - HEADER_INSET
  const absoluteTop = rect.top + window.scrollY
  // A target taller than the space available cannot be centred in it; show its
  // top, which is where its heading is.
  const top =
    rect.height + 24 > space
      ? absoluteTop - HEADER_INSET - 12
      : absoluteTop - HEADER_INSET - (space - rect.height) / 2
  const furthest = document.documentElement.scrollHeight - viewport
  window.scrollTo({
    top: clamp(top, 0, furthest),
    behavior: smooth ? 'smooth' : 'auto',
  })
}

/** Where the card goes, and where its arrow points. */
function place(
  rect: Rect | null,
  card: Size,
  viewport: Size,
  narrow: boolean,
): { top: number; left: number; arrow: number | null; below: boolean } {
  const middle = {
    top: clamp((viewport.height - card.height) / 2, MARGIN, viewport.height - card.height - MARGIN),
    left: clamp((viewport.width - card.width) / 2, MARGIN, viewport.width - card.width - MARGIN),
    arrow: null,
    below: false,
  }

  // A sheet. Anything cleverer on a 380px screen is a card overlapping the
  // thing it is describing.
  if (narrow) {
    return { top: viewport.height - card.height - MARGIN, left: MARGIN, arrow: null, below: false }
  }
  if (!rect) return middle

  const acrossTarget = () =>
    clamp(rect.left + rect.width / 2 - card.width / 2, MARGIN, viewport.width - card.width - MARGIN)
  const pointAt = (left: number) => clamp(rect.left + rect.width / 2 - left, 22, card.width - 22)

  const under = rect.top + rect.height + PAD + GAP
  if (under + card.height <= viewport.height - MARGIN) {
    const left = acrossTarget()
    return { top: under, left, arrow: pointAt(left), below: true }
  }

  const over = rect.top - PAD - GAP - card.height
  if (over >= MARGIN) {
    const left = acrossTarget()
    return { top: over, left, arrow: pointAt(left), below: false }
  }

  // Beside it instead. A panel as tall as the viewport -- the course picker is
  // exactly that -- has room neither above nor below, and a card in the middle
  // of the screen would sit on top of the very thing it is describing.
  const beside = clamp(
    rect.top + rect.height / 2 - card.height / 2,
    MARGIN,
    viewport.height - card.height - MARGIN,
  )
  const toRight = rect.left + rect.width + PAD + GAP
  if (toRight + card.width <= viewport.width - MARGIN) {
    return { top: beside, left: toRight, arrow: null, below: false }
  }
  const toLeft = rect.left - PAD - GAP - card.width
  if (toLeft >= MARGIN) return { top: beside, left: toLeft, arrow: null, below: false }

  return middle
}

/**
 * The tour itself.
 *
 * Mounted only while it is open, so "which steps does this page have" can be
 * settled once, in a state initialiser, rather than resynchronised by an
 * effect that would renumber the steps under whoever is reading them.
 */
export function Tour({
  open,
  onClose,
  example,
}: {
  open: boolean
  onClose: () => void
  /** A course on the loaded timetable, for the search step's example. */
  example: CourseOption | null
}) {
  return open ? <Walkthrough onClose={onClose} example={example} /> : null
}

function Walkthrough({
  onClose,
  example,
}: {
  onClose: () => void
  example: CourseOption | null
}) {
  // Settled at mount. Ticking a course while the tour is open brings the
  // schedule steps into existence, and growing "3 of 6" into "3 of 9"
  // mid-sentence is worse than not mentioning them until the next run. The
  // example is settled with them, so the step does not change under the reader.
  const [steps] = useState(() =>
    stepsFor(example).filter((candidate) => !candidate.target || isVisible(find(candidate.target))),
  )
  const [index, setIndex] = useState(0)
  const [rect, setRect] = useState<Rect | null>(null)
  const [card, setCard] = useState<Size | null>(null)
  const [viewport, setViewport] = useState<Size>(() => ({
    width: window.innerWidth,
    height: window.innerHeight,
  }))

  const cardRef = useRef<HTMLDivElement>(null)

  const step: Step | undefined = steps[index]
  const narrow = viewport.width < NARROW

  useEffect(() => {
    const onResize = () => setViewport({ width: window.innerWidth, height: window.innerHeight })
    window.addEventListener('resize', onResize)
    return () => window.removeEventListener('resize', onResize)
  }, [])

  // Focus goes to the card and comes back to whatever opened the tour.
  useEffect(() => {
    const opener = document.activeElement as HTMLElement | null
    return () => opener?.focus?.()
  }, [])

  // Refocused per step so a screen reader reads the new one.
  useEffect(() => {
    cardRef.current?.focus({ preventScroll: true })
  }, [index])

  // The spotlight follows its target every frame rather than on scroll events:
  // one mechanism covers scrolling, resizing, the smooth-scroll animation and
  // a target that changes shape underneath it, instead of four.
  useEffect(() => {
    if (!step) return
    let frame = 0
    const tick = () => {
      frame = requestAnimationFrame(tick)
      const el = find(step.target)
      const next = el && isVisible(el) ? rectOf(el) : null
      setRect((current) => (sameRect(current, next) ? current : next))
    }
    frame = requestAnimationFrame(tick)
    return () => cancelAnimationFrame(frame)
  }, [step])

  // The card's own size decides where it can go, so it is measured rather than
  // assumed -- the steps are not all the same height, and one wrapped line
  // moves a bottom-placed card by a whole row.
  useLayoutEffect(() => {
    const el = cardRef.current
    if (!el) return
    const measure = () => {
      const { width, height } = el.getBoundingClientRect()
      setCard((current) =>
        current && Math.abs(current.width - width) < 0.5 && Math.abs(current.height - height) < 0.5
          ? current
          : { width, height },
      )
    }
    measure()
    const observer = new ResizeObserver(measure)
    observer.observe(el)
    return () => observer.disconnect()
  }, [step, narrow])

  // Bring the step's target into view, and open the panel it is folded inside:
  // the registration drop zone sits behind a <details> that is shut by
  // default, and spotlighting a closed panel shows a heading, not the thing.
  useEffect(() => {
    if (!step) return
    const el = find(step.target)
    if (!el) return
    const panel = el.closest('details') ?? el.querySelector('details')
    if (panel && !panel.open) panel.open = true
    const smooth = !window.matchMedia('(prefers-reduced-motion: reduce)').matches
    reveal(el, narrow ? (cardRef.current?.offsetHeight ?? 0) + MARGIN : 0, smooth)
  }, [step, narrow])

  const last = index >= steps.length - 1
  const next = useCallback(() => {
    if (last) onClose()
    else setIndex((current) => current + 1)
  }, [last, onClose])
  const back = useCallback(() => setIndex((current) => Math.max(0, current - 1)), [])

  useEffect(() => {
    const onKey = (event: KeyboardEvent) => {
      if (event.key === 'Escape') {
        event.preventDefault()
        onClose()
      } else if (event.key === 'ArrowRight') {
        event.preventDefault()
        next()
      } else if (event.key === 'ArrowLeft') {
        event.preventDefault()
        back()
      }
    }
    window.addEventListener('keydown', onKey)
    return () => window.removeEventListener('keydown', onKey)
  }, [next, back, onClose])

  if (!step) return null

  const position = place(rect, card ?? { width: CARD_WIDTH, height: 0 }, viewport, narrow)
  const hole = rect && {
    top: clamp(rect.top - PAD, 0, viewport.height),
    left: clamp(rect.left - PAD, 0, viewport.width),
    right: clamp(rect.left + rect.width + PAD, 0, viewport.width),
    bottom: clamp(rect.top + rect.height + PAD, 0, viewport.height),
  }

  return (
    <div className="pointer-events-none fixed inset-0 z-50" role="presentation">
      {hole ? (
        <>
          {/*
            Two layers, because one cannot do both jobs. This one is invisible
            and exists only to swallow clicks everywhere except the hole, so
            the thing being pointed at stays usable -- you can drop your
            registration on the drop zone while the step describing it is open.
          */}
          <div
            className="pointer-events-auto absolute inset-0"
            style={{ clipPath: keyhole(hole) }}
          />
          {/*
            And this one is the dimming, as a shadow cast outwards from a
            rounded rectangle. Rounded corners are the whole reason the clip
            path above is not doing the dimming as well.
          */}
          <div
            className="ring-primary pointer-events-none absolute rounded-lg ring-2"
            style={{
              top: hole.top,
              left: hole.left,
              width: Math.max(0, hole.right - hole.left),
              height: Math.max(0, hole.bottom - hole.top),
              boxShadow: '0 0 0 9999px var(--tour-scrim)',
            }}
          />
        </>
      ) : (
        <div
          className="pointer-events-auto absolute inset-0"
          style={{ background: 'var(--tour-scrim)' }}
        />
      )}

      <div
        ref={cardRef}
        role="dialog"
        aria-modal="false"
        aria-labelledby="tour-title"
        tabIndex={-1}
        className={cn(
          // A white card edged with the page's quiet rule. The scrim already
          // sets it apart, so it casts no shadow.
          'bg-popover text-popover-foreground border-rule animate-in fade-in-0 pointer-events-auto absolute flex flex-col gap-3 rounded-lg border p-5 outline-none duration-150',
          // Until the card has been measured its position is a guess, and a
          // guess that moves on the next frame reads as a flinch.
          card ? 'opacity-100' : 'opacity-0',
        )}
        style={{
          top: position.top,
          left: position.left,
          width: narrow ? viewport.width - MARGIN * 2 : CARD_WIDTH,
        }}
      >
        {position.arrow !== null && (
          <span
            aria-hidden
            className="bg-popover border-rule absolute size-3 border-t border-l"
            style={
              position.below
                ? { top: -7, left: position.arrow - 6, transform: 'rotate(45deg)' }
                : { bottom: -7, left: position.arrow - 6, transform: 'rotate(225deg)' }
            }
          />
        )}

        <div className="flex items-center justify-between gap-3">
          <div className="flex items-center gap-3">
            <p className="text-muted-foreground text-note figures">
              Step {index + 1} of {steps.length}
            </p>
            {/*
              Up here rather than in the footer, which now has three buttons in
              it: at 360px the dots and all three did not fit on one row.
            */}
            <div className="flex gap-1.5" aria-hidden>
              {steps.map((dot, at) => (
                <span
                  key={dot.id}
                  className={cn(
                    'size-1.5 rounded-full transition-colors',
                    at === index ? 'bg-primary' : at < index ? 'bg-primary/40' : 'bg-rule',
                  )}
                />
              ))}
            </div>
          </div>
          <button
            onClick={onClose}
            aria-label="Close the tour"
            className="text-muted-foreground hover:text-foreground -mt-1 -mr-1 rounded-sm p-1 transition-colors"
          >
            <X className="size-4" />
          </button>
        </div>

        <div className="flex flex-col gap-2">
          <h2 id="tour-title" className="text-lead font-bold">
            {step.title}
          </h2>
          <div className="flex flex-col gap-2 leading-normal">{step.body}</div>
        </div>

        <div className="mt-1 flex items-center justify-between gap-2">
          {/*
            On every step, not just the first. Someone who has decided they are
            done deciding that on step five is the common case, and the X in the
            corner is not a word anyone reads as "leave".
          */}
          {!last ? (
            <Button variant="ghost" size="sm" className="text-muted-foreground" onClick={onClose}>
              Skip tour
            </Button>
          ) : (
            <span />
          )}
          <div className="flex items-center gap-1.5">
            {index > 0 && (
              <Button variant="ghost" size="sm" onClick={back}>
                Back
              </Button>
            )}
            <Button size="sm" onClick={next}>
              {last ? 'Done' : 'Next'}
            </Button>
          </div>
        </div>
      </div>
    </div>
  )
}
