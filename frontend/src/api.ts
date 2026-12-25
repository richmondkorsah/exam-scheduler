import type {
  CourseOption,
  RegistrationSchedule,
  ScheduleHeader,
  SchedulePreview,
  SittingOverride,
  TimetableInfo,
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

/**
 * Which timetable the server has loaded, the days it covers and the largest
 * registration it will read. Everything the page says about the timetable
 * comes from here, so a new semester is a new deploy and nothing else.
 */
export async function fetchTimetableInfo(): Promise<TimetableInfo> {
  const response = await fetch(url('/timetable/info'))
  if (!response.ok) {
    throw new Error(await failureMessage(response, 'Could not reach the server.'))
  }
  return response.json()
}

export async function fetchCourses(): Promise<CourseOption[]> {
  const response = await fetch(url('/timetable/courses'))
  if (!response.ok) {
    throw new Error(await failureMessage(response, 'Could not load the course list.'))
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
export async function uploadRegistration(
  file: File,
  limitBytes?: number,
): Promise<RegistrationSchedule> {
  // The server refuses these too, and names its own limit when it does;
  // checking here saves sending 50 MB to hear it.
  if (limitBytes && file.size > limitBytes) {
    const megabytes = Math.max(1, Math.round(limitBytes / (1024 * 1024)))
    throw new Error(
      `That PDF is over ${megabytes} MB. A Proof of Registration is much smaller, so check it's the right file.`,
    )
  }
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

/**
 * Hands the generated PDF to the browser as a download.
 *
 * The object URL is released a minute later rather than straight after the
 * click. Some browsers, mobile Safari among them, start reading the URL after
 * `click()` returns, and revoking it at once can cancel the download. The PDF
 * is a few KB, so holding it for a minute costs nothing.
 */
export function downloadFile({ blob, fileName }: GeneratedSchedule): void {
  const url = URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.download = fileName
  document.body.appendChild(link)
  link.click()
  link.remove()
  setTimeout(() => URL.revokeObjectURL(url), 60_000)
}

/**
 * Shows the generated PDF in a new tab, where the browser's own viewer can
 * print it, before anything is saved.
 *
 * The tab is opened before the PDF is asked for, while the click or key press
 * still counts as the student's own action. Opened after the request, it is a
 * pop-up, and browsers block those. A browser with no PDF viewer of its own
 * (`navigator.pdfViewerEnabled` false: Chrome on Android, or anyone who told
 * their browser to download PDFs) would only download it from the new tab and
 * leave that tab blank, so there it is downloaded from this page instead, as
 * it is when a tab cannot be opened at all.
 */
export async function openSchedulePreview(build: () => Promise<GeneratedSchedule>): Promise<void> {
  const tab = navigator.pdfViewerEnabled === false ? null : window.open('', '_blank')
  if (tab) {
    tab.document.title = 'Your exam schedule'
    tab.document.body.style.font = '16px system-ui, sans-serif'
    tab.document.body.style.margin = '2rem'
    tab.document.body.textContent = 'Building your schedule…'
  }
  let schedule: GeneratedSchedule
  try {
    schedule = await build()
  } catch (e) {
    tab?.close()
    throw e
  }
  if (!tab || tab.closed) {
    downloadFile(schedule)
    return
  }
  const pdf = URL.createObjectURL(schedule.blob)
  // Replaced by the PDF wherever the browser can show one; left on screen if
  // it decides to save the file after all.
  tab.document.body.textContent =
    "Your schedule is ready. If it didn't open here, it's in your downloads."
  tab.location.href = pdf
  // Held for longer than a download's: the viewer reads the file again to
  // print it or to save it from its own toolbar.
  setTimeout(() => URL.revokeObjectURL(pdf), 10 * 60_000)
}
