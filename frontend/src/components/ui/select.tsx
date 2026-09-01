import type * as React from 'react'

import { cn } from '@/lib/utils'

/**
 * A native select, styled to match {@link Input}.
 *
 * Native rather than a listbox built out of divs: these hold a few dozen
 * programme names, and the platform's own picker is better at that on a phone
 * than anything reimplemented — it scrolls, it type-aheads, it does not need a
 * portal.
 */
function Select({ className, ...props }: React.ComponentProps<'select'>) {
  return (
    <select
      className={cn(
        'border-input bg-background flex h-10 w-full min-w-0 rounded-md border px-3 py-2 text-sm shadow-xs transition-[color,box-shadow] outline-none',
        'focus-visible:border-ring focus-visible:ring-ring/40 focus-visible:ring-[3px]',
        'disabled:cursor-not-allowed disabled:opacity-50',
        className,
      )}
      {...props}
    />
  )
}

export { Select }
