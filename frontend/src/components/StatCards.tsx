import { CalendarDays, CalendarRange, Clock } from 'lucide-react'

import { Card } from '@/components/ui/card'
import { formatDateShort, formatTime, nextExam, relativeDay } from '@/lib/schedule'
import { cn } from '@/lib/utils'
import type { ScheduledExam } from '@/types'

type Props = { exams: ScheduledExam[] }

/**
 * The three things a student wants before they want the table: when the next
 * paper is, how many there are, and when it is all over.
 */
export function StatCards({ exams }: Props) {
  const next = nextExam(exams)
  const first = exams[0]
  const last = exams[exams.length - 1]

  return (
    <div className="grid gap-3 sm:grid-cols-3" data-tour="stats">
      <Stat
        icon={<Clock className="size-4" />}
        label="Next exam"
        value={next ? next.courseCode : '—'}
        mono
        detail={
          next
            ? `${formatDateShort(next.examDate)} · ${relativeDay(next.examDate)}`
            : 'Nothing upcoming'
        }
        highlight
      />
      <Stat
        icon={<CalendarDays className="size-4" />}
        label="Exams"
        value={String(exams.length)}
        detail={
          next && next.startTime
            ? `Next sitting at ${formatTime(next.startTime)}`
            : 'Across your selection'
        }
      />
      <Stat
        icon={<CalendarRange className="size-4" />}
        label="Exam period"
        value={first ? formatDateShort(first.examDate) : '—'}
        detail={last && last !== first ? `through ${formatDateShort(last.examDate)}` : 'Single day'}
      />
    </div>
  )
}

function Stat({
  icon,
  label,
  value,
  detail,
  mono = false,
  highlight = false,
}: {
  icon: React.ReactNode
  label: string
  value: string
  detail: string
  /** Course codes line up better in a monospaced face; dates do not. */
  mono?: boolean
  highlight?: boolean
}) {
  return (
    <Card className={highlight ? 'border-primary/30 bg-accent/40' : undefined}>
      <div className="flex flex-col gap-1 p-4">
        <div className="text-muted-foreground flex items-center gap-1.5 text-xs font-medium uppercase tracking-wider">
          {icon}
          {label}
        </div>
        <div
          className={cn(
            'text-2xl font-semibold tracking-tight tabular-nums',
            mono && 'font-mono',
          )}
        >
          {value}
        </div>
        <div className="text-muted-foreground text-sm">{detail}</div>
      </div>
    </Card>
  )
}
