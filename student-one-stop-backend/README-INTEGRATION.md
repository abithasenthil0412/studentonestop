# Student One Stop – backend compatibility update

This backend is aligned to the existing Supabase PostgreSQL core schema:

- `students(id UUID, full_name, email, phone, address)`
- `colleges(id UUID, college_name, email, phone, location, website)`
- `courses(id BIGINT identity, college_id UUID, course_name, annual_fee, minimum_marks, created_at)`
- `applications(id BIGINT identity, student_id UUID, course_id BIGINT, status, created_at)`
- `marks(id BIGINT identity, student_id UUID, subject, exam_type, score, maximum_score, created_at)`

## Before starting the updated backend

1. Open Supabase → SQL Editor.
2. Paste and run the complete contents of `src/main/resources/db/migration/V2__complete_frontend_tables.sql`.
3. This is an additive migration. It creates the additional feature tables and indexes; it does not drop or recreate your existing tables or rows.
4. Keep your existing `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, and `SUPABASE_URL` backend environment variables.
5. Set `GOOGLE_API_KEY` in the backend environment. Optionally set `GEMINI_MODEL`; it defaults to `gemini-3.8-flash`.

Do not run the old V1 migration against an already populated project. V1 documents the original five-table schema; V2 is the migration intended for the current database.

Before using the counsellor, apply `V3__ai_counsellor_tables.sql`, `V4__exams_and_applications.sql`, and `V5__onboarding_and_admission_routes.sql` after V2, in order.
6. Open this extracted backend folder in IntelliJ and run `StudentOneStopApplication`.

## Main endpoints

Public GET: `/api/health`, `/api/colleges`, `/api/colleges/{collegeId}`, `/api/courses`, `/api/scholarships`.

Authenticated student: `/api/me`, `/api/students/profile` (POST/PUT), `/api/applications` (GET/POST), `/api/marks` (GET/POST), `/api/notifications`, `/api/documents`, `/api/saved-colleges`, `/api/career-recommendations`, `/api/applications/{applicationId}/stages`.

Authenticated college: `/api/colleges/profile`, `/api/college/courses` (POST), `/api/college/courses/{courseId}` (DELETE), `/api/college/applications` (GET), `/api/college/applications/{applicationId}/status` (PATCH), `/api/college/scholarships` (POST).

AI counsellor, document upload and college list: see `README.md`, section 4 (AI calls require the backend-only `GOOGLE_API_KEY`).

All authenticated endpoints require `Authorization: Bearer <Supabase access_token>`.

## Application request

`POST /api/applications`

```json
{ "course_id": 1 }
```

`course_id` is the numeric `courses.id`, not a UUID. The backend derives the college from the selected course; clients must not send a `college_id`.

## Course request

`POST /api/college/courses`

```json
{
  "course_name": "B.Tech Computer Science and Engineering",
  "annual_fee": 250000,
  "minimum_marks": 75
}
```

## Notes

- The React frontend is in the `student-one-stop-frontend` folder beside this one.
