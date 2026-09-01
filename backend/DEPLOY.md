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
| `EXAM_SCHEDULER_DB` | `/app/data/exam-scheduler.db` | Where the volume is mounted; see below. |

Nixpacks starts the app with `java -Dserver.port=$PORT -jar target/*jar`, and
`application.yaml` also reads `${PORT:8080}`, so the port is handled either way.

### The volume

Add a volume to the service and mount it at **`/app/data`**. Without one the
database lives in the container's own filesystem and every deploy wipes the
uploads.

Two Railway details make this fiddly, and both bite silently:

- Volumes mount when the container **starts**, not during the build. Nothing
  written at build time survives.
- Volumes mount owned by **root**. The app runs as root, so this is fine as-is.
  If you ever run it as a non-root user, set `RAILWAY_RUN_UID=0` on the service
  or the app will fail to open its own database.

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

1. Deploy the backend, add the volume, confirm `/actuator/health` returns `UP`.
2. Confirm the timetable loaded: `GET /timetable/courses` should return about
   1,144 courses, read from the CSV in the image at startup.
3. Deploy the frontend with `BACKEND_URL` pointing at it.
