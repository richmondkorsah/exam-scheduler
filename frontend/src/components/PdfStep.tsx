import { Download, Eye, Loader2, TriangleAlert } from 'lucide-react'

import { Step, type StepState } from '@/components/Step'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { isMac } from '@/lib/paper'
import { codeKey, formatDateShort, parseIsoDate } from '@/lib/schedule'
import { cn } from '@/lib/utils'
import type { ScheduledExam, TimetableInfo } from '@/types'

/** Levels UG prints on a registration. Medicine and a few others run past 400. */
const LEVELS = [100, 200, 300, 400, 500, 600]

const MONTHS = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec']

type Props = {
  state: StepState
  info: TimetableInfo | null
  /** The schedule's papers; empty until a course is added. */
  exams: ScheduledExam[]
  /** Things still to sort out in step 2. Downloading is allowed anyway. */
  issues: number
  school: string
  onSchoolChange: (school: string) => void
  programme: string
  onProgrammeChange: (programme: string) => void
  /** 0 for none. */
  level: number
  onLevelChange: (level: number) => void
  /** The semester line, as the PDF will print it. */
  period: string
  generating: boolean
  previewing: boolean
  generateError: string | null
  onGenerate: () => void
  onPreview: () => void
}

/**
 * Step 3: the top of the PDF as it will print, and the buttons to get it.
 *
 * Everything the PDF says about the student is on screen here and can be
 * changed here. It used to be carried silently from the last registration this
 * browser read, so a level and programme read once ended up on every PDF
 * afterwards, whoever's courses were ticked.
 */
export function PdfStep({
  state,
  info,
  exams,
  issues,
  school,
  onSchoolChange,
  programme,
  onProgrammeChange,
  level,
  onLevelChange,
  period,
  generating,
  previewing,
  generateError,
  onGenerate,
  onPreview,
}: Props) {
  const ready = exams.length > 0
  const busy = generating || previewing
  const shortcut = isMac() ? '⌘P' : 'Ctrl+P'

  return (
    <Step number={3} title="Download your PDF" id="pdf-heading" anchor="download" state={state}>
      <div className="flex flex-col gap-4 px-4 pb-5 sm:px-5 sm:pl-[3.75rem]">
        <p className="text-muted-foreground max-w-[64ch]">
          This is the top of your PDF. Your school, programme and level are printed under the
          university's name, so check they're yours.
        </p>

        {/*
          A strip of the page itself: the same lines, in the same order and
          weight, as PersonalSchedulePdfWriter prints them. The parts the
          student can change are fields in place.
        */}
        <div
          data-tour="programme"
          className="bg-card max-w-2xl rounded-sm border px-4 py-4 shadow-[0_1px_3px_rgb(0_0_0/0.08)] sm:px-6 sm:py-5"
        >
          {info?.institution && <p className="text-[1.0625rem] font-bold">{info.institution}</p>}

          <label className="mt-1 block">
            <span className="sr-only">College and school, printed under the university's name</span>
            <Input
              value={school}
              onChange={(event) => onSchoolChange(event.target.value)}
              placeholder="College and school (optional)"
              className="text-muted-foreground h-9 text-[0.9375rem]"
            />
          </label>

          <div className="mt-2 flex flex-wrap gap-2">
            <label className="min-w-[12rem] flex-1">
              <span className="sr-only">Programme, printed on your PDF</span>
              <Input
                value={programme}
                onChange={(event) => onProgrammeChange(event.target.value)}
                placeholder="Your programme"
                className="h-9 font-semibold"
              />
            </label>
            <label>
              <span className="sr-only">Level, printed after your programme</span>
              <select
                value={level}
                onChange={(event) => onLevelChange(Number(event.target.value))}
                className={cn(
                  'border-input bg-card h-9 rounded-md border px-2 text-base font-semibold',
                  level === 0 && 'text-muted-foreground font-normal',
                )}
              >
                <option value={0}>No level</option>
                {LEVELS.map((value) => (
                  <option key={value} value={value}>
                    Level {value}
                  </option>
                ))}
              </select>
            </label>
          </div>

          <hr className="my-4 border-t" />

          <p className="text-xl leading-tight font-bold">Examination Schedule</p>
          <p className="mt-1 font-bold">{ready ? summary(exams) : 'Your papers go here'}</p>
          {period && <p className="text-muted-foreground text-note">{period}</p>}
        </div>

        {generateError && (
          <p className="text-destructive flex items-start gap-2" role="alert">
            <TriangleAlert className="mt-0.5 size-4 shrink-0" />
            {generateError}
          </p>
        )}

        <div className="flex flex-col gap-2">
          <div className="flex flex-wrap gap-2">
            <Button className="w-full sm:w-auto" onClick={onGenerate} disabled={!ready || busy}>
              {generating ? <Loader2 className="animate-spin" /> : <Download />}
              {generating ? 'Making your PDF…' : 'Download PDF'}
            </Button>
            {/*
              Not offered on a phone. Phone browsers don't show a PDF in a tab;
              they download it, which is what the other button already does.
            */}
            <Button
              variant="outline"
              className="hidden md:inline-flex"
              onClick={onPreview}
              disabled={!ready || busy}
              title={`Open the PDF in a new tab (${shortcut})`}
              aria-keyshortcuts={isMac() ? 'Meta+P' : 'Control+P'}
            >
              {previewing ? <Loader2 className="animate-spin" /> : <Eye />}
              {previewing ? 'Opening…' : 'Open in a new tab'}
            </Button>
          </div>
          <p className="text-muted-foreground text-note">
            {!ready
              ? 'Add a course in step 1 first.'
              : issues > 0
                ? `Step 2 still has ${issues === 1 ? 'something' : `${issues} things`} to sort out. You can download now, but the PDF will show ${issues === 1 ? 'it' : 'them'} as ${issues === 1 ? 'it is' : 'they are'}.`
                : 'Landscape A4, with the date, time, course code, title and exam mode of each paper.'}
          </p>
        </div>
      </div>
    </Step>
  )
}

/** "7 papers, 25 Jan to 9 Feb 2027", worded as the PDF words it. */
function summary(exams: ScheduledExam[]): string {
  const papers = new Set(exams.map((exam) => codeKey(exam.courseCode))).size
  const dates = exams.map((exam) => exam.examDate).sort()
  const first = dates[0]
  const last = dates[dates.length - 1]
  const start = parseIsoDate(first)
  const span =
    first === last
      ? `on ${formatDateShort(first)}`
      : `${start.getDate()} ${MONTHS[start.getMonth()]} to ${formatDateShort(last)}`
  return `${papers} paper${papers === 1 ? '' : 's'}, ${span}`
}
