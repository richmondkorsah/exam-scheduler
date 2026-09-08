import { AlertTriangle, CheckCircle2, ChevronDown, FileUp, Loader2 } from 'lucide-react'
import { useRef, useState, type ReactNode } from 'react'

import { Card } from '@/components/ui/card'
import { cn } from '@/lib/utils'

type Props<S> = {
  /** The panel's heading, e.g. "Master timetable". */
  title: string
  /** The grey note beside it, e.g. "upload once per semester". */
  hint: string
  /** Forced open when the app cannot work without this document. */
  forceOpen: boolean
  /** Shown above the drop zone while the panel is forced open. */
  intro?: string
  busyLabel: string
  upload: (file: File) => Promise<S>
  /** The sentence to show once it has been read. */
  summarise: (summary: S) => ReactNode
  /** The lines the parser could not place, when the document has any. */
  unplaced?: (summary: S) => { count: number; sample: string[] }
  /** Anything the caller wants under the drop zone, e.g. what is already loaded. */
  footer?: ReactNode
  /** `data-tour` name, when the product tour has a step about this panel. */
  anchor?: string
  onUploaded: (summary: S) => void
}

/**
 * Admin corner: read one of the two source documents in.
 *
 * The same panel serves both. They differ only in what the parser gives back,
 * which is why the summary is the caller's to render — the drag-and-drop, the
 * busy state and the unplaced-lines report are identical either way, and having
 * one of each was how they drifted apart the last time.
 */
export function UploadPanel<S>({
  title,
  hint,
  forceOpen,
  intro,
  busyLabel,
  upload,
  summarise,
  unplaced,
  footer,
  anchor,
  onUploaded,
}: Props<S>) {
  const inputRef = useRef<HTMLInputElement>(null)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [summary, setSummary] = useState<S | null>(null)
  const [dragging, setDragging] = useState(false)

  async function handleFile(file: File | undefined) {
    if (!file) return
    setBusy(true)
    setError(null)
    try {
      const result = await upload(file)
      setSummary(result)
      onUploaded(result)
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Upload failed.')
      setSummary(null)
    } finally {
      setBusy(false)
      if (inputRef.current) inputRef.current.value = ''
    }
  }

  const skipped = summary && unplaced ? unplaced(summary) : null

  return (
    <Card className="overflow-hidden" data-tour={anchor}>
      <details open={forceOpen} className="group">
        <summary className="hover:bg-muted/40 flex cursor-pointer list-none items-center gap-3 px-4 py-3.5 transition-colors sm:px-5 [&::-webkit-details-marker]:hidden">
          <span className="bg-muted text-muted-foreground flex size-9 shrink-0 items-center justify-center rounded-lg">
            <FileUp className="size-4" />
          </span>
          {/*
            Title over hint, not beside it. Side by side they were two competing
            wrapping blocks on a phone: "Your registration" broke across two
            lines while "from the student portal" broke across two more.
          */}
          <span className="min-w-0 flex-1">
            <span className="block leading-tight font-medium">{title}</span>
            <span className="text-muted-foreground block text-sm leading-tight">{hint}</span>
          </span>
          <ChevronDown className="text-muted-foreground size-5 shrink-0 transition-transform group-open:rotate-180" />
        </summary>

        <div className="flex flex-col gap-3 border-t px-5 py-4">
          {forceOpen && intro && <p className="text-sm">{intro}</p>}

          <label
            onDragOver={(event) => {
              event.preventDefault()
              setDragging(true)
            }}
            onDragLeave={() => setDragging(false)}
            onDrop={(event) => {
              event.preventDefault()
              setDragging(false)
              void handleFile(event.dataTransfer.files?.[0])
            }}
            className={cn(
              'flex cursor-pointer items-center justify-center gap-2.5 rounded-lg border border-dashed px-4 py-8 text-sm transition-colors',
              dragging ? 'border-primary bg-accent' : 'hover:border-primary/50 hover:bg-accent/40',
              busy && 'pointer-events-none opacity-60',
            )}
          >
            <input
              ref={inputRef}
              type="file"
              accept="application/pdf,.pdf"
              disabled={busy}
              className="sr-only"
              onChange={(event) => void handleFile(event.target.files?.[0])}
            />
            {busy ? (
              <>
                <Loader2 className="size-4 animate-spin" />
                {busyLabel}
              </>
            ) : (
              <>
                <FileUp className="size-4" />
                Choose a PDF, or drop one here
              </>
            )}
          </label>

          {footer}

          {error && (
            <p className="text-destructive flex items-center gap-2 text-sm" role="alert">
              <AlertTriangle className="size-4 shrink-0" />
              {error}
            </p>
          )}

          {summary && (
            <div className="text-sm" role="status">
              <p className="flex items-start gap-2">
                <CheckCircle2 className="text-online mt-0.5 size-4 shrink-0" />
                <span>{summarise(summary)}</span>
              </p>
              {skipped && skipped.count > 0 && (
                <details className="mt-2">
                  <summary className="text-muted-foreground cursor-pointer text-xs">
                    {skipped.count} line{skipped.count === 1 ? '' : 's'} could not be placed
                  </summary>
                  <ul className="scroll-slim bg-muted/40 mt-2 max-h-52 overflow-y-auto rounded-md p-2 font-mono text-[11px] leading-relaxed">
                    {skipped.sample.map((line) => (
                      <li key={line}>{line}</li>
                    ))}
                  </ul>
                </details>
              )}
            </div>
          )}
        </div>
      </details>
    </Card>
  )
}
