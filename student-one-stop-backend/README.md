# Student One Stop backend: AI academic and college counsellor

## Stack
Java 21, Spring Boot 3.4.5, PostgreSQL/Supabase, Supabase Auth JWT, Claude API through the official Java SDK (with web search for colleges), Apache PDFBox.

## 1. Database
Open YOUR Supabase project → SQL Editor → New query. Paste and run:
`src/main/resources/db/migration/V1__create_project_tables.sql`

This migration recreates the five tables in the exports: students, colleges, courses, applications, marks. It includes the exported PKs, unique email constraints, FKs, identity columns, indexes, and six exported profile policies. It does not copy teammate data. It does not create policies for courses/applications/marks because none were in the export.

The SQL is safe to run on a fresh project. If tables already exist, `CREATE TABLE IF NOT EXISTS` will not alter them; inspect existing definitions before rerunning if they are partial or different.

Then run `V2__complete_frontend_tables.sql`, `V3__ai_counsellor_tables.sql`, `V4__exams_and_applications.sql` and `V5__onboarding_and_admission_routes.sql` from the same folder, in that order. If your database already has some of them, run only the later ones. V3 to V5 delete no data. V4 also creates the demo college.

To delete every student and start fresh, run `src/main/resources/db/reset/RESET_student_data.sql` by hand. It cannot be undone. It keeps the demo college, the other colleges and the login accounts.

V3 also turns on row level security for `documents`, so browsers can reach it only through this backend.

## 2. Environment variables
Set these in the backend process environment or in an ignored `student-one-stop-backend/.env.local` file (do not commit secrets). The local file uses `KEY=value` lines:
- `DB_URL`: `jdbc:postgresql://aws-1-eu-west-1.pooler.supabase.com:5432/postgres?sslmode=require`
- `DB_USERNAME`: `postgres.iefpmveafvmknfdatomi`
- `DB_PASSWORD`: your database password
- `SUPABASE_URL`: `https://iefpmveafvmknfdatomi.supabase.co`
- `ANTHROPIC_API_KEY`: your Claude API key from https://platform.claude.com. (On your own machine `ant auth login` also works: https://platform.claude.com/docs/en/cli-sdks-libraries/cli/quickstart)
- `ANTHROPIC_MODEL` (optional): `claude-opus-5-6` by default. `claude-sonnet-5-6` costs about half as much per token.
- `DEMO_COLLEGE_LOGIN` (optional): `false` turns off the demo college's login. **Set this before real students use the app.** The login is printed on the login page, and it shows the name, email, marks and application of everyone who applied to the demo college.
- `CORS_ALLOWED_ORIGINS`: frontend URL(s), e.g. `http://localhost:5173`

For local development, create `.env.local` beside this backend's `pom.xml` and add the correct `DB_PASSWORD`. The application loads this file when started from the backend folder.

Do not put the Claude key in React `.env` variables prefixed with `VITE_` or `REACT_APP_`. Browser code must call this backend instead.

## 3. Run
`./mvnw spring-boot:run` (or run `StudentOneStopApplication` from IntelliJ).
Check `GET http://localhost:8080/api/health`.

## 4. API routes
All routes except `/api/health` and `/api/demo/college-login` require `Authorization: Bearer <Supabase access_token>`.
- `GET /api/me`
- `POST /api/students/profile` body: `{ "full_name":"...", "email":"...", "phone":"...", "address":"..." }`
- `POST /api/colleges/profile` body: `{ "college_name":"...", "email":"...", "phone":"...", "location":"...", "website":"..." }`
- `GET /api/colleges?search=`
- `GET /api/colleges/{uuid}`
- `GET /api/courses?collegeId={uuid}&search=`
- `POST /api/college/courses` body: `{ "course_name":"...", "annual_fee":100000, "minimum_marks":60 }`
- `DELETE /api/college/courses/{id}`
- `POST /api/applications` body: `{ "course_id": 1 }`
- `GET /api/applications`
- `GET /api/college/applications`
- `PATCH /api/college/applications/{id}/status` body: `{ "status":"Under Review" }`
- `GET /api/marks`
- `POST /api/marks` body: `{ "subject":"Mathematics", "exam_type":"12th Board", "score":90, "maximum_score":100 }`

### Documents
- `GET /api/onboarding`: what has been read so far, and `next_step`.
- `PUT /api/onboarding/published` body: `{ "published": true }`: whether the 12th result is out.
- `PUT /api/onboarding/marks` body: `{ "document_type":"10th Marksheet", "subjects":[{ "subject":"Science", "score":90, "maximum_score":100 }] }`, for marks typed in by hand. `document_type` can also be `12th Marksheet` or `Predicted 12th Marks`. Predicted marks can be an `overall_percentage` alone, or nothing at all to skip them.
- `PUT /api/onboarding/stream` body: `{ "stream":"PCM", "extra_subjects":[] }`
- `POST /api/documents/upload`: multipart `document_type` (`10th Marksheet`, `12th Marksheet` or `Certificate`) and `file`. Reads the file, stores the marks or achievements and returns the same body as `/api/onboarding`.
- `DELETE /api/documents/{id}`: certificates only. A marksheet is replaced by uploading it again.

### Counsellor
Each of these returns the whole session: `stage`, `input` (which control to show), `messages`, `degrees`, `regenerations_left`, `next_step`.
- `POST /api/ai/counsellor/session`: start, or resume.
- `GET /api/ai/counsellor/session`
- `POST /api/ai/counsellor/messages` body: `{ "message":"..." }`
- `POST /api/ai/counsellor/degrees/select` body: `{ "degree_ids":["...","...","..."] }`
- `POST /api/ai/counsellor/preferences` body: `{ "maximum_annual_fee":150000, "minimum_annual_fee":null, "home_city":"Pune", "home_state":"Maharashtra", "relocation":"Within my state", "maximum_distance_km":null, "gender_preference":"No preference" }`
- `GET /api/ai/counsellor/degrees/{id}`: the detail view of one degree.

- `POST /api/ai/counsellor/ask` body: `{ "message":"..." }`: questions after the list is ready. The answer's `details` hold the chance, the cutoffs with their pages, and next steps.

### Entrance exams and the demo college
- `GET /api/exams`, `PUT /api/exams` body: `{ "exams":[{ "exam_name":"JEE Main", "result_status":"Declared", "score":92.5, "exam_rank":70000 }] }`; `result_status` is `Planned`, `Awaited` or `Declared`, and an empty list means none.
- `GET /api/demo-college/application`, `POST /api/demo-college/application`
- `POST /api/demo/college-login` body: `{ "email":"...", "password":"..." }`: returns a token for the demo college. A backend restart ends it.
- `GET /api/college/applicants`: every application to the signed-in college, with details.

### College list
- `GET /api/college-list`, `GET /api/college-list/{itemId}`
- `POST /api/college-list/change`: opens a Change List session. Returns 423 during the cooldown.

## Rules enforced by the backend
- **Stream:** `StreamRules` checks every AI suggestion against the 12th subjects, and again on selection. Edit the rules there.
- **Limits:** 4 new degree lists, 2 list changes, then a 5-day cooldown, after which 2 more changes are allowed. Set in `application.properties`. A failed AI call never uses up a change.
- **Admission route:** `AdmissionRoutes` holds the routes of well-known institutes (IITs, NITs, IIITs, BITS, VIT, SRM, TNEA colleges, AIIMS, IISERs, NLUs) and overrides the AI. Other routes come from the AI's search. Rules change, so check the class every year.
- **Exam filter:** `AdmissionRules` hides a college when the student's declared rank or score misses the past General category cutoff and no other accepted exam is picked. This is checked at every reading. Planned or awaited exams, and cutoffs on another scale, never hide a college. An exam the college does not take is flagged "Additional/Different Entrance Required". The demo college is never hidden.
- **Chances:** a rating is shown only with at least one cutoff from a page that was really opened.
- **Sources:** a ranking or student review is shown only if the web search really visited the page it is credited to. Fees without such a page are marked as estimates.
- **Documents:** the AI checks the document type. The name on a document is stored but not compared with the name the student entered. This does not prove that a document is genuine; `verification_status` stays `Pending` for a person to decide.
- **Privacy:** uploaded files go to the Claude API to be read. The default model keeps API data for 30 days. Later calls send marks, achievements, answers and filters (including home city and state), but not the name, email, phone or address on the profile.

## 5. Frontend integration
Set `VITE_API_BASE_URL=http://localhost:8080` (Vite) or equivalent. After Supabase login, send the access token in every API request:
`Authorization: Bearer ${session.access_token}`.
Never expose the database password or Claude key in frontend code.

## AI cost and errors
Each call logs its token and web search counts, so real cost can be worked out from the backend log. A list search is limited to 12 web searches ($10 per 1,000).
When the API credit runs out, students see that the counsellor is paused and their progress is saved, and the log says where to check billing. Web search must be on in the Claude Console (Settings, Capabilities); it is on by default.
If Claude's safety filter declines a request, another Claude model answers it (server-side fallback, a beta feature).

## Removed
The Know Your Skill API (`/api/skills`, `/api/assessments`) is gone. Its tables, `student_skills` and `skill_assessments`, are left in the database so no data is lost.
