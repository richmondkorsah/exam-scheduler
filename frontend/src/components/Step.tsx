import { Check } from 'lucide-react'
import type { ReactNode } from 'react'

import { cn } from '@/lib/utils'

export type StepState = 'done' | 'current' | 'waiting'

/**
 * One of the page's three steps: add your courses, check them, download.
 *
 * The number is there because the order is real: there is nothing to check
 * until courses are in, and nothing worth downloading until it has been
 * checked. A finished step swaps its number for a tick, so the page says how
 * far along you are without a separate progress bar.
 */
export function Step({
  number,
  title,
  state,
  status,
  statusTone = 'quiet',
  id,
  anchor,
  className,
  children,
}: {
  number: number
  title: string
  state: StepState
  /** A few words on the right of the heading: "7 added", "2 to sort out". */
  status?: ReactNode
  statusTone?: 'quiet' | 'warning'
  id: string
  /** `data-tour` name, when the tour has a step about this one. */
  anchor?: string
  className?: string
  children: ReactNode
}) {
  return (
    <section aria-labelledby={id} data-tour={anchor} className={cn('panel min-w-0', className)}>
      <header className="flex items-center gap-3 px-4 pt-4 pb-3 sm:px-5">
        <span
          aria-hidden
          className={cn(
            'figures flex size-7 shrink-0 items-center justify-center rounded-full text-sm font-semibold',
            state === 'done' && 'bg-primary text-primary-foreground',
            state === 'current' && 'border-primary text-link border-2',
            state === 'waiting' && 'border-input text-muted-foreground border',
          )}
        >
          {state === 'done' ? <Check className="size-4" strokeWidth={3} /> : number}
        </span>
        {/*
          Focusable from script only, for the skip link and for when the row
          that had focus is removed. The scroll margin keeps it out from under
          the sticky top bar.
        */}
        <h2
          id={id}
          tabIndex={-1}
          className="min-w-0 flex-1 scroll-mt-20 text-lg leading-tight font-semibold"
        >
          <span className="sr-only">
            Step {number}
            {state === 'done' ? ', done' : ''}:{' '}
          </span>
          {title}
        </h2>
        {status && (
          <span
            className={cn(
              'text-note shrink-0 text-right',
              statusTone === 'warning' ? 'text-warning font-semibold' : 'text-muted-foreground',
            )}
          >
            {status}
          </span>
        )}
      </header>
      {children}
    </section>
  )
}
