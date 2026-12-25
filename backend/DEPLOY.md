# Deploying

Two pieces, two hosts: the frontend is static and goes to Vercel, the backend is
a JVM service and goes to Railway. Vercel has no Java runtime, so it cannot host
the backend at all.

## Backend on Railway, without Docker

Railway's Nixpacks builder detects `pom.xml`, builds with Maven and runs the jar.
Nothing needs to be added to the repository beyond `railway.json`, which is
already here. Three settings are not optional:

| Setting | Value | Why |
| --- | --- | --- |
| Root directory | `backend` | This is a monorepo. Pointed at the repository root, Railway finds the frontend's `package.json` first and builds the wrong thing. |
| `NIXPACKS_JDK_VERSION` | `21` | Nixpacks defaults to JDK 17. This project sets `<java.version>21</java.version>` and will not compile on 17. |
| `CORS_ALLOWED_ORIGINS` | the Vercel URL, e.g. `https://exam-scheduler.vercel.app` | The rewrite makes calls same-origin to the browser, but it still sends `Origin` on every POST, and Spring rejects an unlisted one with a bare 403. Uploads and downloads fail while the page itself loads fine. See `WebConfig`. |

Nixpacks starts the app with `java -Dserver.port=$PORT -jar target/*jar`, and
`application.yaml` also reads `${PORT:8080}`, so the port is handled either way.

### No volume, no database

The backend stores nothing. The timetable is a CSV inside the jar, read into
memory at startup, and everything a student chooses travels in their requests.
So the service needs no volume, and a deploy is the whole of a timetable change.

A new semester is a new CSV beside the old one in
`src/main/resources/timetable/`, named for it
(`exams-2026-2027-sem1-provisional.csv`); nothing else changes. The app serves
whichever CSV's exams are still to come, so it can ship weeks early and takes
over the day after the previous semester's last paper. Two CSVs for overlapping
dates, such as a provisional timetable and its reissue, stop the app from
starting — the health check fails and the previous deploy keeps serving — so a
reissue replaces the file it supersedes in the same change. No variable needs
setting; `TIMETABLE_CSV` (`timetable.csv`) still forces one by hand.

Earlier versions kept the timetable in SQLite on a volume at `/app/data`. If the
service still has that volume and an `EXAM_SCHEDULER_DB` variable, both are now
unused and can be removed. The old database's "load the CSV only into an empty
table" rule was why a redeployed CSV used not to take effect.

### With Docker instead

A `Dockerfile` is included if you would rather pin the runtime yourself. Set the
service's root directory to `backend` and Railway uses it in preference to
Nixpacks. Everything above still applies except the JDK variable, which the
image fixes at 21.

## Frontend on Vercel

Root directory `frontend`. Vercel detects Vite; the build is `npm run build` and
the output is `dist`.

`vercel.json` rewrites `/timetable/*` and `/registration/*` to the Railway
service, which keeps every API call same-origin. That is deliberate: same-origin
means no CORS preflight, no allowed-origin list to keep in step with deploy URLs,
and no class of failure that only shows up on POST.

The Railway URL is written into `vercel.json` literally. Vercel does not expand
environment variables in a rewrite's `destination` -- `$BACKEND_URL` there is
sent as those twelve characters -- so the alternative is the lower-level `routes`
block with an `env` array, which cannot be combined with `rewrites`. The URL is
public and belongs in the repository; change it in one place if the backend
moves.

### If you would rather call Railway directly

Set `VITE_API_URL` to the Railway URL at build time and drop the rewrites. The
frontend will then use absolute URLs, and the backend needs the frontend's origin
in `CORS_ALLOWED_ORIGINS`. It is one fewer hop and one more thing to keep in
sync; the rewrite is the better default.

## Order

The backend first: the frontend's rewrite needs its URL.

1. Deploy the backend and confirm `/actuator/health` returns `UP`. A CSV that
   is missing or does not parse stops the app from starting, so a bad one fails
   the health check and Railway keeps the previous deploy serving.
2. Confirm the timetable loaded: `GET /timetable/info` should say
   `"title": "2026/27 first semester"`, `"provisional": true` and about 1,215
   courses. The deploy log says `Loaded N sittings of M courses from <file>,
   exams <first> to <last>`, and how many timetables it chose from.
3. Put the Railway URL in `frontend/vercel.json` if it changed, then deploy the
   frontend.
