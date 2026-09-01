import type {
  CourseOption,
  RegistrationSchedule,
  ScheduleHeader,
  SchedulePreview,
  SittingOverride,
  UploadSummary,
} from '@/types'

/**
 * Where the API lives.
 *
 * Empty in every normal deployment: the Vite dev server proxies to the backend,
 * and Vercel rewrites to it, so calls are same-origin either way and carry no
 * CORS preflight. Set `VITE_API_URL` only when the frontend has to call the
 * backend across origins, which then needs that origin in the backend's
 * `CORS_ALLOWED_ORIGINS`.
 */
const API = import.meta.env.VITE_API_URL ?? ''

/** A path on the API, wherever that is. */
function url(path: string): string {
  return `${API}${path}`
}

/**
 * Spring returns errors as RFC 9457 problem documents; the useful sentence is
 * in `detail`. Anything else gets a generic message rather than raw HTML.
 */
async function failureMessage(response: Response, fallback: string): Promise<string> {
  try {
    const problem = await response.json()
    if (problem && typeof problem.detail === 'string') {
      return problem.detail
    }
  } catch {
    // not a problem document -- fall through
  }
  return fallback
}

export async function fetchCourses(): Promise<CourseOption[]> {
  const response = await fetch(url('/timetable/courses'))
  if (!response.ok) {
    throw new Error(await failureMessage(response, 'Could not load the course list.'))
  }
  return response.json()
}

export async function uploadTimetable(file: File): Promise<UploadSummary> {
  const body = new FormData()
  body.append('file', file)

  const response = await fetch(url('/timetable/upload'), { method: 'POST', body })
  if (!response.ok) {
    throw new Error(await failureMessage(response, 'That timetable could not be read.'))
  }
  return response.json()
}

/**
 * The schedule as data, for showing on the page. Same rows, same order as the
 * PDF -- the server builds both from one query.
 */
export async function fetchPreview(
  courseCodes: string[],
  sittingIds: number[],
  overrides: SittingOverride[],
  signal?: AbortSignal,
): Promise<SchedulePreview> {
  const response = await fetch(url('/timetable/preview'), {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ courseCodes, sittingIds, overrides }),
    signal,
  })
  if (!response.ok) {
    throw new Error(await failureMessage(response, 'Could not preview your schedule.'))
  }
  return response.json()
}

/**
 * Reads a student's Proof of Registration and returns what it says alongside
 * the schedule for it.
 *
 * This is the short path: the registration already lists the courses, so
 * nothing has to be inferred from a programme or a level.
 */
export async function uploadRegistration(file: File): Promise<RegistrationSchedule> {
  const body = new FormData()
  body.append('file', file)
  const response = await fetch(url('/registration/upload'), { method: 'POST', body })
  if (!response.ok) {
    throw new Error(
      await failureMessage(response, 'Could not read that registration document.'),
    )
  }
  return response.json()
}

/** A generated PDF and the name the server wants it saved under. */
type GeneratedSchedule = {
  blob: Blob
  fileName: string
}

/**
 * Builds the downloadable schedule.
 *
 * @param header the letterhead from a registration, or null when the student
 *               ticked courses by hand -- there is then nobody to name, and the
 *               PDF is printed without an institution block
 */
export async function generateSchedule(
  courseCodes: string[],
  sittingIds: number[],
  overrides: SittingOverride[],
  header: ScheduleHeader | null = null,
): Promise<GeneratedSchedule> {
  const response = await fetch(url('/timetable/generate'), {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ courseCodes, sittingIds, overrides, header }),
  })
  if (!response.ok) {
    throw new Error(await failureMessage(response, 'Could not build your schedule.'))
  }
  return {
    blob: await response.blob(),
    fileName: fileNameFrom(response.headers.get('Content-Disposition')),
  }
}

function fileNameFrom(disposition: string | null): string {
  const match = disposition?.match(/filename="?([^"]+)"?/)
  return match ? match[1] : 'exam-schedule.pdf'
}

/** Hands the generated PDF to the browser as a download. */
export function downloadFile({ blob, fileName }: GeneratedSchedule): void {
  const url = URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.download = fileName
  document.body.appendChild(link)
  link.click()
  link.remove()
  URL.revokeObjectURL(url)
}
