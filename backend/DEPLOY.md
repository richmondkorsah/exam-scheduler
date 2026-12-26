# Deploying

Two Vercel projects from this one repository: the frontend is static files, and
the backend is a container that Vercel runs as a function. The backend was on
Railway until its free trial ended in December 2026; `railway.json` is only read
there.

## Backend on Vercel, as a container

Vercel's Container Runtime (in beta, on every plan) builds `backend/Dockerfile`
and runs the image as a Vercel Function, sending every request to it.
`backend/vercel.json` sets `"framework": "container"` so Vercel does not try to
guess a framework from the folder. Create a second project from this repository
with these settings:

| Setting | Value | Why |
| --- | --- | --- |
| Root Directory | `backend` | This is a monorepo. The Dockerfile and `vercel.json` the backend needs are in `backend/`. |
| `PORT` | `8080` | Vercel sends requests to port 80 unless `PORT` names another. The image runs as a non-root user, which cannot open a port below 1024, so the app listens on `PORT` and 8080 is what it gets. Without this every request fails while the build looks fine. |
| `CORS_ALLOWED_ORIGINS` | every address the frontend is served from, comma-separated, e.g. `https://exam-scheduler-ten.vercel.app` | The rewrite makes calls same-origin to the browser, but it still sends `Origin` on every POST, and Spring rejects an unlisted one with a bare 403. Uploads and downloads fail while the page itself loads fine. See `WebConfig`. |

### What the free plan means for it

- **It stops when nobody is using it.** After five minutes without a request
  the container is shut down, and the next request starts it again. That start
  is the wait the first student after a quiet spell sees, and it is CPU time,
  which the Hobby plan includes four hours of a month. The Dockerfile's JVM
  flags and class-data archive bring a start to about 3.5 seconds of one core,
  from 15 with the defaults, so four hours is roughly 4,000 starts before any
  request is counted. Vercel can pause a Hobby team that goes over its limits
  for 30 days, so look at the project's Usage page in the first week of an exam
  period.
- **Request bodies stop at 4.5 MB.** The upload limit is 4 MB to fit, set in
  `application.yaml`; a Proof of Registration is a few hundred KB.
- **Hobby is for non-commercial use**, which this is.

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
starting. The image starts the app once while it is built, for its class-data
archive, so on Vercel that fails the build and the previous deployment keeps
serving; a reissue replaces the file it supersedes in the same change. No variable needs
setting; `TIMETABLE_CSV` (`timetable.csv`) still forces one by hand.

### On another host

The same `Dockerfile` runs anywhere that runs containers (Render, Railway,
Cloud Run): root directory `backend`, `PORT` as the host sets it, and
`CORS_ALLOWED_ORIGINS` as above. Point `frontend/vercel.json` at the new
address.

## Frontend on Vercel

Root directory `frontend`. Vercel detects Vite; the build is `npm run build` and
the output is `dist`.

`vercel.json` rewrites `/timetable/*` and `/registration/*` to the backend
project, which keeps every API call same-origin. That is deliberate: same-origin
means no CORS preflight, no allowed-origin list to keep in step with deploy URLs,
and no class of failure that only shows up on POST.

The backend's address is written into `vercel.json` literally, and it has to
be the backend project's production domain (`<project>.vercel.app`), not the
address of one deployment: those sit behind Vercel Authentication and answer
the rewrite with a login page. Vercel does not expand
environment variables in a rewrite's `destination` -- `$BACKEND_URL` there is
sent as those twelve characters -- so the alternative is the lower-level `routes`
block with an `env` array, which cannot be combined with `rewrites`. The URL is
public and belongs in the repository; change it in one place if the backend
moves.

### If you would rather call the backend directly

Set `VITE_API_URL` to the backend's address at build time and drop the rewrites. The
frontend will then use absolute URLs, and the backend needs the frontend's origin
in `CORS_ALLOWED_ORIGINS`. It is one fewer hop and one more thing to keep in
sync; the rewrite is the better default.

## Order

The backend first: the frontend's rewrite needs its address.

1. Create the backend project with the three settings above and deploy it. The
   build log shows the training run starting the app: `Loaded N sittings of M
   courses from <file>, exams <first> to <last>`. A CSV that is missing, does
   not parse or overlaps another fails the build here.
2. Open `https://<backend>.vercel.app/timetable/info`. It should say
   `"title": "2026/27 first semester"`, `"provisional": true` and about 1,215
   courses, after a few seconds if the container was asleep.
3. Put the backend's production domain in `frontend/vercel.json` and deploy the
   frontend.
