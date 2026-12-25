import { AlertTriangle, Check, FileUp, Loader2 } from 'lucide-react'
import { useRef, useState, type ReactNode } from 'react'

import { cn } from '@/lib/utils'

type Props<S> = {
  /** The section's heading, e.g. "Your registration". */
  title: string
  /** The line under it, saying which file and what happens to it. */
  hint: string
  busyLabel: string
  upload: (file: File) => Promise<S>
  /** The sentence to show once it has been read. */
  summarise: (summary: S) => ReactNode
  /** `data-tour` name, when the product tour has a step about this section. */
  anchor?: string
  onUploaded: (summary: S) => void
}

/**
 * A drop zone for a PDF, with its busy state, its error and a summary of what
 * was read. The summary is the caller's to render, since only the caller knows
 * what the parser gives back.
 */
export function UploadPanel<S>({
  title,
  hint,
  busyLabel,
  upload,
  summarise,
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

  return (
    <section data-tour={anchor} className="flex flex-col gap-2.5">
      <div>
        <h3 className="font-semibold">{title}</h3>
        <p className="text-muted-foreground text-note mt-0.5">{hint}</p>
      </div>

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
          'has-[:focus-visible]:outline-ring text-link flex cursor-pointer items-center justify-center gap-2 rounded-md border border-dashed px-3 py-3.5 text-[0.9375rem] font-medium transition-colors has-[:focus-visible]:outline-2 has-[:focus-visible]:outline-offset-2',
          dragging ? 'border-primary bg-selected' : 'border-input hover:bg-accent',
          busy && 'text-muted-foreground pointer-events-none',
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

      {error && (
        <p className="text-destructive text-note flex items-start gap-2" role="alert">
          <AlertTriangle className="mt-0.5 size-4 shrink-0" />
          {error}
        </p>
      )}

      {summary && (
        <p className="text-note flex items-start gap-2" role="status">
          <Check className="text-link mt-0.5 size-4 shrink-0" strokeWidth={2.5} />
          <span>{summarise(summary)}</span>
        </p>
      )}
    </section>
  )
}
