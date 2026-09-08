# Exam Scheduler

Parses a university master exam timetable PDF and generates a personal exam
schedule PDF for the courses a student actually sits.

A student says which courses those are by uploading their **Proof of
Registration** from the student portal — it already lists exactly what they
registered for, so nothing has to be inferred. Ticking courses by hand still
works as a fallback.

The semester's timetable is not uploaded by students: it ships with the app as a
CSV, exported once from the published PDF (see *Refreshing the timetable*).

- **backend** — Java 21 / Spring Boot 4, PDFBox in, OpenPDF out, SQLite for storage
- **frontend** — React 19 + TypeScript + Vite + Tailwind 4 + shadcn/ui

## Running it

```bash
# terminal 1
cd backend && ./mvnw spring-boot:run     # http://localhost:8080

# terminal 2
cd frontend && npm run dev               # http://localhost:5173
```

The Vite dev server proxies `/timetable`, `/registration` and `/api` to the
backend, so the frontend talks to it same-origin — no CORS in the way.

Storage is a single SQLite file at `backend/data/exam-scheduler.db` — uploads
survive a restart, so a timetable is read once and then only queried.
Point `EXAM_SCHEDULER_DB` somewhere else to move it, and delete the file to
start clean.

Two things worth knowing about that choice. The directory is created at startup
by `SqliteDirectoryPreparer`, because the SQLite driver does not create it
itself and refuses to open a database in a directory that does not exist. And
SQLite cannot `ALTER` most columns, so `ddl-auto: update` will add a table or a
column but will not change one — when an entity changes shape, delete the file
and re-upload; there is no migration path.

The tests keep their own in-memory H2 (`src/test/resources/application.yaml`):
none of them is about storage, and pointing them at the real file would leave a
database behind on every run.

CORS allows any localhost port, not 5173 alone. The proxy makes GETs
same-origin, but a browser sends an `Origin` header on every POST regardless, so
uploading and generating do go through CORS — and Vite silently moves to 5174
whenever 5173 is taken, which would otherwise turn into a 403 with nothing on
the page to explain it.

## Using it

1. Open the app. With no timetable loaded, the **Master timetable** panel is
   already open — upload the semester's master PDF.
2. The upload reports what it parsed: entries, distinct courses, date range,
   and any lines it could not place.
3. Upload your **Proof of Registration**. Its courses are ticked for you.
4. Adjust if you need to. The picker searches by code or title and renders at
   most 120 matches at a time: the real timetable has about 1,150 courses, and
   putting them all in the DOM makes every keystroke stutter. Ticked courses
   stay pinned to the top even when the search no longer matches them.

   Both write to the same selection, so you can start from your registration and
   then adjust by hand. The selection survives a refresh.
5. The dashboard fills in as you tick: when your next exam is, how many you
   have, when the period ends, and the schedule itself. It is built from the
   same rows as the PDF, so it is a preview in the literal sense rather than a
   reconstruction — formatting included, down to the month abbreviation.
6. Correct the schedule where it is wrong. Every row can be removed, any course
   on the timetable can be added, and the date and time of a sitting can be
   changed — see below.
7. **Download PDF** saves that table as a landscape A4 PDF.

Re-uploading replaces the previous timetable entirely.

## The tour

A first visit opens a guided walkthrough of that sequence: the registration
upload, the programme field, the picker, the stat cards, the schedule, the
corrections and the download. It spotlights each one in turn, and the `?` in
the header replays it at any point.

`frontend/src/components/Tour.tsx` holds both the steps and the mechanism;
`frontend/src/lib/tour.ts` holds only `useTour`, which decides whether to open
it. Three things about it are worth knowing before changing it.

**Steps whose target is missing are dropped, and the list is settled once.**
Most of the app does not exist until some courses are ticked — there are no
stat cards, no table and no download button on a first visit — so the tour
resolves `data-tour` anchors when it opens and shows the six steps a fresh page
has, or all nine once there is a schedule. Resolving per step instead would
grow "3 of 6" into "3 of 9" under whoever is reading it, which is why the list
is a `useState` initialiser in a component mounted only while the tour is open,
rather than an effect that resynchronises.

That is also why `useTour` waits for the first preview when a selection was
restored from a previous visit: the tour would otherwise resolve its steps in
the gap before the schedule renders and silently drop three of them.

**The dimming and the click-blocking are two different layers.** One is
transparent and carries a `clip-path` with a rectangular hole in it, so it
swallows clicks everywhere except the target — you can drop your registration
on the drop zone while the step describing it is open. The other is a rounded
rectangle over the hole casting a 9999px shadow outwards, which is what
actually dims the page, and is how the hole gets rounded corners that
`clip-path` alone will not give it. The container above both is
`pointer-events-none`: a transparent `<div>` still takes the click otherwise,
and the interactive hole was not interactive at all.

**The spotlight re-measures every frame** rather than listening for scroll.
One `requestAnimationFrame` loop covers scrolling, resizing, the smooth-scroll
animation between steps, and a target that changes shape underneath it; state
only updates when the rectangle actually moves.

Whether it has been seen is `exam-scheduler.tour-seen` in `localStorage`,
holding `TOUR_VERSION` rather than a boolean — bump that constant and everyone
who has already seen the tour is shown the new one once.


Students never upload a timetable; it ships with the build. `POST
/timetable/upload` still exists as the operator's route for a mid-semester
reissue, and what it stores survives a restart, so re-exporting the CSV is not a
prerequisite for using a new timetable. It is deliberately not in the UI: it is
the same file for everyone, and asking each student to supply it was work done
repeatedly to reach an answer already known.

## API

| Method   | Path                        | Purpose                                            |
| -------- | --------------------------- | -------------------------------------------------- |
| `POST`   | `/timetable/upload`         | multipart `file` — parse and store the master PDF   |
| `GET`    | `/timetable/courses`        | every course in the timetable, for the picker       |
| `POST`   | `/timetable/preview`        | `{"courseCodes": [...]}` — the schedule as JSON     |
| `POST`   | `/timetable/generate`       | `{"courseCodes": [...]}` — the same, as a PDF       |
| `POST`   | `/registration/upload`      | multipart `file` — a Proof of Registration; returns what it says, the letterhead, and the schedule |
| `POST`   | `/registration/generate`    | the same, straight to a PDF                         |

`preview` and `generate` resolve a selection through the same code path, so the
page and the download cannot drift apart. `preview` returns `exams` (date
ordered), `notFound` (codes the timetable has no row for) and `alternatives`
(sittings a choice ruled out).

Both take `sittingIds` and `overrides` alongside `courseCodes` — see
[Correcting the schedule](#correcting-the-schedule).

Errors come back as RFC 9457 problem documents; the readable sentence is in
`detail`.

## How the master timetable is read

`PdfTimetableParser` does not parse anything itself. It asks each
`TimetableLayout` how much of the document it recognises and hands the work to
the winner. To support a new shape, add a layout; do not add branches.

### `SessionBlockLayout` — what UG actually publishes

The real document is 19 pages of spreadsheet export, and almost nothing about it
is obvious:

- **A repeated date heading delimits the sessions.** `SATURDAY, AUGUST 29, 2026`
  appears three times for that day, once per sitting time. It is a block
  separator, not just a date.
- **The sitting time is a merged cell.** Text extraction drops it wherever it
  happened to align vertically — sometimes alone on a line, sometimes glued to
  the front of whichever course row sat level with it. Neither position means
  anything, so each block is read twice: once to find its one time, then again
  for the rows.
- **Rows are recognised by their tail**, not their head: per-campus enrolment
  figures followed by the mode of examination.

  ```
  DCIT204 DATA STRUCTURES & ALGORITHM I 0 0 251 0 ONLINE/ONSITE USING SAKAI
  └ code ┘└──────── title ────────────┘└ counts ┘└──────── mode ─────────┘
  ```

  `ENROLMENT_COLUMNS` is exactly 4 rather than "one or more" on purpose. A title
  ending in a number — `MACHINE LEARNING 1` — would otherwise have that number
  swallowed as the first figure, silently truncating the title.
- **There is no venue.** Those four numeric columns are headcounts per campus.
  UG allocates rooms separately, which is why its own student export shows most
  of them as pending.
- **Titles and code cells wrap**, and the line carrying the figures can be the
  middle of five. Fragments are folded back into whichever row is still missing a
  code or a title, and reassembled in source order — a fragment broken on `-` or
  `/` rejoins without a space, because that is where the source broke it.

### Tuning it against a new timetable

Run the standalone dump tool first — no server, no UI:

```bash
cd backend
./mvnw -q compile exec:java \
  -Dexec.mainClass=com.richmond.examscheduler.parser.TimetableTextDump \
  -Dexec.args="/path/to/master-timetable.pdf"
```

Note that `-Dexec.args` splits on spaces, so a path containing them needs
copying somewhere without.

It prints the raw extracted text with column gaps shown as `··`, the parsed
entries, every line it could not place, and a summary. Work `COULD NOT PLACE`
down to zero by editing patterns in one file:

`backend/src/main/java/com/richmond/examscheduler/parser/TimetableTokens.java`

Against the current timetable that report reads: **1,158 sittings, 1,144
courses, 0 missing times, 0 unplaced lines.**

## Frontend types come from the backend

`frontend/src/api-types.ts` is generated, not written. The backend publishes an
OpenAPI document at `/v3/api-docs` (springdoc), and:

```bash
cd backend  && ./mvnw spring-boot:run    # the document comes from the running app
cd frontend && npm run api:types
```

rewrites it. `src/types.ts` then only gives those schemas the names the app uses.

This exists because the types were hand-written until a server-side field rename
went unnoticed: `RegisteredCourse.code` was `courseCode` in the frontend, and the
mismatch surfaced in the browser as *"can't access property toUpperCase of
undefined"*. A hand-written type that claims a field the JSON does not have is a
statement TypeScript cannot check. Generated, the same rename is a build error.

Regenerate after changing any controller or DTO. `--properties-required-by-default`
is set deliberately: Jackson serialises every component of a Java record, so the
fields are always present and optional types would only add noise.

## Refreshing the timetable

The timetable is data the build carries, not something a student uploads. Once a
semester, when DAMS publishes:

```bash
cd backend
./mvnw -q compile exec:java \
  -Dexec.mainClass=com.richmond.examscheduler.parser.TimetableCsvExport \
  -Dexec.args="/path/to/timetable.pdf src/main/resources/timetable/exams-2025-2026-sem2.csv"
```

Read the `unplaced` count it prints. Zero means every row was placed; anything
else means rows were dropped, and the CSV is checked in precisely so that shows
up as a diff, long before a student misses a paper.

`endTime` and `venue` are empty for every row. That is the source — the master
timetable carries neither.

## Correcting the schedule

The timetable is not the last word on what a student sits, so the schedule is
editable in three ways. All three are expressed in the request rather than
stored server-side: there are no accounts, and the browser keeps them.

### One course, two sittings

Twelve courses on UG's timetable are examined more than once — Academic Writing
runs on two days, Critical Thinking on four — and a student sits one of them.
Left alone, all of them land on the PDF.

Passing `sittingIds` narrows a course to the sitting the student named. The
rules that matter:

- **Silence is not a choice.** A course with none of its sittings named keeps
  all of them. Guessing would put a date on a PDF nobody picked, and the extra
  rows are what prompt the student to choose.
- **A choice narrows only its own course.** Naming one sitting of UGRC 229 says
  nothing about DCIT 204.
- The sittings a choice ruled out come back as `alternatives`, so the page can
  offer the choice again rather than making it final.

### Adding and removing courses

A registration is the authority on what a student sits, but it can still go
stale: a resit, a late add, a course dropped after registration. The schedule takes any course code the timetable has, and
drops any row, without going back to a picker.

### Changing a date or time

Departments move papers, and the move reaches a noticeboard long before it
reaches a reissued timetable PDF. `overrides` moves a sitting to when the student
says they sit it:

```json
{"courseCodes": ["UGRC 229"],
 "overrides": [{"sittingId": 2555, "examDate": "2026-09-25", "startTime": "14:00"}]}
```

Three things this does deliberately:

- **A null field is left alone.** Changing the date does not clear the time.
- **The schedule reorders.** A paper moved to a later date falls down the list —
  otherwise "next exam", read off the top, would name a date the student moved.
- **The row is marked as theirs**, on the page and in the PDF, which sets it in
  italic, flags it, and prints a line saying the time is not the published one.
  A hand-edited date must never pass for the university's.

Overrides are applied to the DTOs, never to the `ExamEntry` rows: those are
managed JPA instances, and editing one would write a student's private
correction into the timetable everybody else reads.

## Tests

```bash
cd backend && ./mvnw test
```

65 tests. Unit tests for both timetable layouts — including the UG shapes that
are easy to get wrong, like a merged session time, a five-line wrapped combined
paper, and a row whose anchor line is nothing but figures — and
parser, on samples copied from the real document: a course description that must
not become a row, a staff credential that must not become a programme, a wrapped
code range, and a table repeated across a page break.

Then two end-to-end passes. One builds a real timetable PDF, uploads it,
previews and generates a schedule, and reads the resulting PDF back to check its
contents, columns, ordering, and that the page really is landscape — plus the
corrections: that a twice-examined course keeps both sittings until one is
chosen, that choosing narrows only that course, and that a moved sitting
reorders, reaches the PDF and is flagged there as the student's own. The other
asks for a schedule, checking the
semester inference, the second subject, the courses a note prescribes, and that
a supplement fills gaps without overriding.

Note that PDFBox reconstructs text from glyph positions, so reading a generated
PDF back yields stray spaces (`P ersonal`). The assertions ignore whitespace for
that reason — the artefact is in the reader, not the document.

## The generated PDF

Landscape A4, six columns: course code, course title, exam date (weekday and
date together), time, session, exam mode — the derivable half of UG's own
student export.

A row the student moved is set in italic, flagged with an asterisk in both the
date and the time, and explained in a line under the table. An edited date must
be impossible to mistake for the published one, including on a printout with no
app beside it.

There is no venue column. The master timetable does not carry one, so it would
say the same thing on every row.

Landscape is not cosmetic — course titles and the mode column do not fit beside
the date and slot in portrait without wrapping. Note that the page is built from
an explicit landscape rectangle rather than `PageSize.A4.rotate()`: `rotate()`
leaves the media box portrait and hangs a `/Rotate 90` on the page, which
displays landscape but is still a portrait page to anything reading the box,
printers included.

## Not built yet

Uploading a personal registration file, which would settle the electives the
registration cannot settle on its own. UG's student export carries academic year, semester,
college, advisory check and registration status; none of those are in either the
master timetable or the registration, so they would have to come from that file.

Course *titles* are truncated at source —
`DCIT 102  Computer Hardware Fundamentals and` loses its `Circuits`. Only the
picker shows those titles; the schedule and the PDF take theirs from the
timetable, so nothing downstream is affected.
