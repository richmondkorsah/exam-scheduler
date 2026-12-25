# Exam Scheduler

Parses a university master exam timetable PDF and generates a personal exam
schedule PDF for the courses a student actually sits.

A student says which courses those are by uploading their **Proof of
Registration** from the student portal — it already lists exactly what they
registered for, so nothing has to be inferred. Ticking courses by hand still
works as a fallback.

The semester's timetable is not uploaded by students: it ships with the app as a
CSV, exported once from the published PDF (see *Refreshing the timetable*).

- **backend** — Java 21 / Spring Boot 4, PDFBox in, OpenPDF out, no database
- **frontend** — React 19 + TypeScript + Vite + Tailwind 4 + shadcn/ui

## Running it

```bash
# terminal 1
cd backend && ./mvnw spring-boot:run     # http://localhost:8080

# terminal 2
cd frontend && npm run dev               # http://localhost:5173
```

The Vite dev server proxies `/timetable` and `/registration` to the
backend, so the frontend talks to it same-origin — no CORS in the way. The
proxy target is `http://localhost:8080` unless `BACKEND_URL` says otherwise, so a
second backend on another port is `BACKEND_URL=http://localhost:18080 npm run dev`;
`npm run api:types` reads the same variable.

There is no database. The timetable is a CSV inside the jar
(`backend/src/main/resources/timetable/`), read into memory once at startup by
`TimetableCsv` and never changed after that. Which CSV, when there are several,
is decided by the calendar rather than by a setting — see *Which timetable is
served*. Everything a student chooses
travels in their own requests, so the server stores nothing and a restart loses
nothing.

It used to be SQLite on a volume. That cost an ORM, a dialect, a volume and a
startup step, all for about 1,200 read-only rows. And because the loader only seeded
an empty table, a new semester's CSV was ignored wherever the old database
survived the deploy.

A CSV that is missing or does not parse stops the app from starting, on purpose:
a failed health check keeps the previous deploy serving.

CORS allows any localhost port, not 5173 alone. The proxy makes GETs
same-origin, but a browser sends an `Origin` header on every POST regardless, so
uploading and generating do go through CORS — and Vite silently moves to 5174
whenever 5173 is taken, which would otherwise turn into a 403 with nothing on
the page to explain it.

## Using it

1. Open the app. The semester's timetable is already loaded; there is nothing
   to upload for it.
2. Upload your **Proof of Registration**. Its courses are ticked for you.
3. Adjust if you need to. The picker searches by code or title and renders at
   most 120 matches at a time: the real timetable has about 1,200 courses, and
   putting them all in the DOM makes every keystroke stutter. Ticked courses
   stay pinned to the top even when the search no longer matches them.

   Both write to the same selection, so you can start from your registration and
   then adjust by hand. The selection, the sittings you chose and the dates you
   corrected all survive a refresh.
4. Step 2 fills in as you tick: a line saying how many papers and which is
   next, then anything to sort out first — a clash, a course examined twice
   with no sitting picked — then one row per paper, the date written once per
   day. The rows are built from the same data as the PDF's, so it is a preview
   in the literal sense rather than a reconstruction — formatting included,
   down to the month abbreviation.
5. Correct the schedule where it is wrong. Every row can be removed, any course
   on the timetable can be added, and the date and time of a sitting can be
   changed — see below.
6. Step 3 shows the top of the PDF as it will print: the university, then
   the college and school, programme and level as fields. A registration fills
   them in and replaces whatever was there; otherwise they are typed. The
   semester line comes from the timetable, not the registration, which may be
   last year's. Nothing about the student reaches the PDF without being on
   screen here — the previous version kept the last registration's heading out
   of sight, and its level and programme ended up on every PDF after it.
7. **Open in a new tab** puts the generated PDF in the browser's own viewer,
   which shows it and prints it; `Ctrl+P` (`⌘P` on a Mac) does the same once
   there is a schedule, since the PDF is the copy worth printing. **Download
   PDF** saves it as a landscape A4 PDF. The tab is opened before the PDF is
   asked for, while the key press still counts as the student's own action —
   opened after the request it is a pop-up, and browsers block it — and where
   no tab can be opened the PDF is downloaded instead (`openSchedulePreview` in
   `api.ts`). Printing the page itself from the browser's menu prints the
   schedule and none of the page around it.

## The tour

A first visit opens a guided walkthrough of that sequence: the registration
upload, the picker, the timetable, the corrections, the top of the PDF and the
download. It spotlights each one in turn, and the `?` in
the header replays it at any point.

`frontend/src/components/Tour.tsx` holds both the steps and the mechanism;
`frontend/src/lib/tour.ts` holds only `useTour`, which decides whether to open
it. Three things about it are worth knowing before changing it.

**Steps whose target is missing are dropped, and the list is settled once.**
Most of the app does not exist until some courses are ticked — there is no
next paper, no table and no download button on a first visit — so the tour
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

**Its example is a course on the loaded timetable.** The search step names a
real code and a word from its title, picked by `exampleCourse` and
`exampleTitleWord` in `lib/schedule.ts` — the first ordinary course, one with a
title and a single sitting, that the student has not ticked. It used to be a
typed-in `DCIT204`, which stopped being examined the semester after; the
picker's and the add-course field's placeholders take theirs the same way.
With no timetable loaded the step gives no example rather than an invented one.

Whether it has been seen is `exam-scheduler.tour-seen` in `localStorage`,
holding `TOUR_VERSION` rather than a boolean — bump that constant and everyone
who has already seen the tour is shown the new one once.


Nobody uploads a timetable, students or anyone else: it ships with the build,
and a reissue is a new CSV and a deploy (see *Refreshing the timetable*). There
used to be a `POST /timetable/upload` for an operator. It was removed because a
service with no accounts cannot tell an operator from anyone else, and that
route let any visitor replace every student's timetable at once.

## How the page looks

Three numbered steps, because the order is real: **Add your courses**,
**Check your timetable**, **Download your PDF**. Each heading carries its
status ("7 added", "2 things to sort out"), and only the step you're on has
its number ringed in blue, so the page says how far along you are without a
separate progress bar. On a wide screen step 1 sits on the left and scrolls on its own;
on a phone it folds to a line of course codes once there are any, so the
timetable is the next thing on screen.

The page is a pale grey desk with each step a white sheet on it. One blue, the
blue of the biro an exam is written in (`#2D3ED4`), for anything pressable,
done or picked; red only for a clash or an error; amber only for a choice
still to make. Every text colour clears 4.5:1 and every field edge 3:1, in
both themes. No per-course colours and no
decorative motion.

One family, **IBM Plex Sans**, self-hosted from `@fontsource-variable`: drawn
for forms and tables, with figures that line up and a `1`, `l` and `I` that
can't be taken for each other in a code like `UGRC110`. The tokens are in
`frontend/src/index.css`, under the shadcn/ui names the primitives already
read.

The PDF is black text on white too, because it gets printed. It has the
student's institution and programme at the top, a one-line summary ("6 papers,
25 Jan to 6 Feb 2027"), the table, and boxed warnings. Course titles are
printed exactly as the master timetable prints them, so a row can be checked
word for word against the notice board.

## API

| Method   | Path                        | Purpose                                            |
| -------- | --------------------------- | -------------------------------------------------- |
| `GET`    | `/timetable/info`           | which timetable is loaded, the days it covers, the upload limit |
| `GET`    | `/timetable/courses`        | every course in the timetable, for the picker       |
| `POST`   | `/timetable/preview`        | `{"courseCodes": [...]}` — the schedule as JSON     |
| `POST`   | `/timetable/generate`       | `{"courseCodes": [...]}` — the same, as a PDF       |
| `POST`   | `/registration/upload`      | multipart `file` — a Proof of Registration; returns what it says, the letterhead, and the schedule |

`preview` and `generate` resolve a selection through the same code path, so the
page and the download cannot drift apart. `preview` returns `exams` (date
ordered), `notFound` (codes the timetable has no row for) and `alternatives`
(sittings a choice ruled out).

Both take `sittingIds` and `overrides` alongside `courseCodes` — see
[Correcting the schedule](#correcting-the-schedule).

Errors come back as RFC 9457 problem documents; the readable sentence is in
`detail`.

`/timetable/info` is everything the page says about the timetable before
anyone ticks a course: `title` and `provisional` (see *Which timetable is
served*), `firstDate` and `lastDate`, `courses`, `sittings`, and
`uploadLimitBytes`. Each was written into the frontend as well as the backend
until it went stale there — the upload limit, the example course, the
semester. The limit is `spring.servlet.multipart.max-file-size`, read on both
ends: the page refuses a larger file before sending it, and the 413 the server
sends names the same figure. Same caching as the course list below.

`/timetable/courses` is about 100 KB of JSON, 17 KB gzipped, and every visit
asks for it. It is sent with `Cache-Control: no-cache` and a weak ETag built from
the timetable's contents, so a returning browser revalidates and gets a 304
unless a deploy changed the timetable. The ETag has to be weak: Tomcat will not
compress a response with a strong one.

## How the master timetable is read

`PdfTimetableParser` does not parse anything itself. It asks each
`TimetableLayout` how much of the document it recognises and hands the work to
the winner. To support a new shape, add a layout; do not add branches.

### `SessionBlockLayout` — what UG actually publishes

The real document is a spreadsheet exported to PDF, 19 pages for the 2025/26
second semester and 37 for the 2026/27 first. Almost nothing about it is
obvious. This is the 2025/26 edition; the next section says what 2026/27
changed.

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
  code or a title, and reassembled in source order — a fragment broken on `/`, or
  on a `-` inside a word, rejoins without a space, because that is where the
  source broke it.

### What the 2026/27 first semester changed

The same session blocks, read by the same class with a different row ending
(`SessionBlockLayout.spelledModes()` beside `campusFigures()`). Each edition only
claims rows the other cannot, so the parser picks the right one by itself.

- **Rows end in a spelled-out mode**, with two enrolment columns (MAIN/CHS and
  ACC) that are nearly always empty. The mode is spelled a dozen ways —
  `Onsite/Phyiscal with Anwer Booklet`, `Onsite physical with answer booklets`,
  `Onsite/Online uisng Sakai`, sometimes letter-spaced — and is matched with
  spaces removed against the few modes there are (`TimetableTokens.MODE_SPELLINGS`).
  The CSV carries the clean wording. Only a *pair* of numbers before the mode is
  figures; one number is the end of a title (`FRENCH 1`, `AFRICA UP TO 1500`).
- **Cells sit on the bottom of the row**, so everything a row wraps is above
  it, the first half of a wrapped mode included (`Onsite/Physical using Answer`
  over `ENGL313 PRACTICE IN CRITICISM Booklet`).
- **Overflow is clipped, and plain extraction ignores clipping.** A wrapped
  title too tall for its row overflows onto the row above, invisibly, and comes
  out letter-interleaved with that row's text (`TINRTARUOM. TAO A ANFDR...` for
  TRAUMA AND EMERGENCY NURSING). `PdfTextExtractor.extractRows` follows the
  cell clips and drops text hidden above or below a cell. It keeps text hidden
  to the side, which stays in reading order and can matter: `CLAS101/111` shows
  only as `CLAS101/11` in its narrow cell.
- **Code cells abbreviate.** `HIST435/417` is HIST435 and HIST417. A code in
  brackets points at another row and is not taken as this one's.
- **The first day has three sittings under one heading.** Each time is centred
  on its own sitting, so a sitting reaches as far below its time as it started
  above it.
- **The source has mistakes, and two kinds are put right.** Twelve headings say
  2026 for days in 2027; the printed weekday is right for 2027, so the year
  either side that matches the weekday is used. One sitting is printed at
  11:30 PM, which is read as 11:30 AM, since no paper starts at night. Each
  correction is printed by the export and the dump under "read differently from
  the print". One thing is left as printed: the morning of 5 February says
  7:00 AM where every other morning says 7:30.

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

Against the current timetable, the 2026/27 first semester, that report reads:
**1,234 sittings, 1,215 courses, 0 missing times, 0 unplaced lines**, and 13
lines read differently from the print (the twelve years and the 11:30 PM).
The 2025/26 second semester still reads 1,158 sittings, 1,144 courses, 0
unplaced.

## Frontend types come from the backend

`frontend/src/api-types.ts` is generated, not written. The backend publishes an
OpenAPI document at `/v3/api-docs` (springdoc), and:

```bash
cd backend  && ./mvnw spring-boot:run    # the document comes from the running app
cd frontend && npm run api:types
```

rewrites it. `src/types.ts` then only gives those schemas the names the app uses.

The document is only served locally. `spring-boot:run` activates the `dev`
profile (`application-dev.yaml`), which switches it on; the deployed jar runs
without that profile and answers `/v3/api-docs` with a 404.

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
  -Dexec.args="/path/to/timetable.pdf src/main/resources/timetable/exams-2026-2027-sem1-provisional.csv"
```

Read the `unplaced` count it prints. Zero means every row was placed; anything
else means rows were dropped, and the CSV is checked in precisely so that shows
up as a diff, long before a student misses a paper. Then read each `corrected`
line: each is the parser reading something differently from how it was printed,
and each deserves a glance against the PDF.

`endTime` and `venue` are empty for every row. That is the source — the master
timetable carries neither.

Then commit and deploy; that is the whole change. Students keep the sittings
they chose and the dates they corrected, because a sitting's id comes from its
course, date and time rather than from its row (see `Timetable`). Only a paper
the reissue actually moved loses them.

### Which timetable is served

Every CSV in `timetable/` is a candidate, and `TimetableCsv.choose` takes the
one whose exams are still to come or under way — the soonest to finish, if
there are several — and once every exam period is over, the latest. So a new
semester is a new file dropped in beside the old one, and the switch happens on
the day after the old exams end, with no setting to change and no deploy on the
day. `timetable.csv` still picks one by hand
(`--timetable.csv=file:/path/to/exams.csv`).

Two CSVs whose exam periods overlap stop the app from starting, naming both
files: which of a provisional timetable and its reissue is meant is not
something to guess. Locally that check also catches a *renamed* CSV — the old
name lingers in `target/classes` until `./mvnw clean`, and the two overlap.

The file's name is also what the page calls the timetable. `TimetableEdition`
reads `exams-2026-2027-sem1-provisional.csv` as "2026/27 first semester",
provisional; any name that does not follow the pattern is shown as written.
The current file is the provisional 2026/27 first-semester timetable. When the
final one is published, export it to `exams-2026-2027-sem1.csv` and delete the
`-provisional` file in the same change — the overlap check refuses to start
with both.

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
{"courseCodes": ["DCIT 323"],
 "overrides": [{"sittingId": 6388772918771092, "examDate": "2027-02-05", "startTime": "11:30"}]}
```

Three things this does deliberately:

- **A null field is left alone.** Changing the date does not clear the time.
- **The schedule reorders.** A paper moved to a later date falls down the list —
  otherwise "next exam", read off the top, would name a date the student moved.
- **The row is marked as theirs**, on the page and in the PDF, which sets it in
  italic, flags it, and prints a line saying the time is not the published one.
  A hand-edited date must never pass for the university's.

Overrides are applied to the DTOs, never to the `ExamEntry` rows: those are the
one timetable every student shares, and they are immutable so that a student's
private correction cannot leak into it.

## Tests

```bash
cd backend && ./mvnw test
```

77 tests. Unit tests for the timetable layouts, on lines copied from both UG
editions — including the shapes that are easy to get wrong, like a merged
session time, a five-line wrapped combined paper, a row whose anchor line is
nothing but figures, three sittings under one heading, a mode that wrapped, a
misprinted year — and for the registration parser: the page chrome it must skip, the truncated titles it must
keep as printed, and where the course list ends.

`PdfTextExtractorTest` draws cells the way Excel does, clip first, and checks
that text hidden above a cell is dropped and text hidden beside it is kept.

`TimetableCsvTest` covers which timetable is served: the semester still to come
until the day its last paper is sat, the latest once all are over, and a start
refused, naming both files, when two overlap. `TimetableEditionTest` covers the
title read from a file name, and that a name off the pattern is shown as it is.

`TimetableTest` covers the in-memory timetable: schedule order, exact repeats
dropped, and sitting ids that belong to the sitting rather than its row, so a
re-export with a paper added elsewhere changes no other id, and a moved paper
gets a new one.

Then the end-to-end pass. It builds a real timetable PDF, parses it the way the
CSV export does, previews and generates schedules, and reads the resulting PDF
back to check its contents, columns, ordering, and that the page really is
landscape. It also covers the corrections: a twice-examined course keeps both
sittings until one is chosen, choosing narrows only that course, and a moved
sitting reorders, reaches the PDF and is flagged there as the student's own.
And it covers the edges: what `/timetable/info` reports, the course list's ETag
and 304, the request limits,
that there is no timetable upload, and that the OpenAPI document is not served.

`BackendApplicationTests` starts the app with the shipped CSVs, so a CSV that
does not load, or two that overlap, fails the build before it fails a deploy.

CI (`.github/workflows/ci.yml`) runs `./mvnw -B verify` and the frontend's lint
and build on every pull request and every push to `main`.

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

Reading UG's own student export as well. It carries the college, the advisory
check and the registration status, none of which the master timetable or the
Proof of Registration has, so they would have to come from that file.

Course *titles* on the Proof of Registration are truncated at source —
`DCIT 102  Computer Hardware Fundamentals and` loses its `Circuits`. Nothing
shows those titles: the schedule and the PDF take theirs from the timetable, so
nothing downstream is affected.
