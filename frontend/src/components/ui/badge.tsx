import { cva, type VariantProps } from 'class-variance-authority'
import type * as React from 'react'

import { cn } from '@/lib/utils'

/*
 * A short label beside a code or a date: "2 sittings", "Next", "Clash". The
 * colour says what kind of thing it is, so only `warning` and `destructive`
 * are ever loud.
 */
const badgeVariants = cva(
  'inline-flex items-center rounded-sm px-1.5 py-px text-note font-medium leading-snug w-fit whitespace-nowrap shrink-0 gap-1',
  {
    variants: {
      variant: {
        secondary: 'bg-secondary text-muted-foreground',
        selected: 'bg-selected text-selected-foreground',
        warning: 'bg-warning-soft text-warning border border-warning-line',
        destructive: 'bg-destructive-soft text-destructive border border-destructive-line',
      },
    },
    defaultVariants: { variant: 'secondary' },
  },
)

function Badge({
  className,
  variant,
  ...props
}: React.ComponentProps<'span'> & VariantProps<typeof badgeVariants>) {
  return <span className={cn(badgeVariants({ variant }), className)} {...props} />
}

export { Badge, badgeVariants }
