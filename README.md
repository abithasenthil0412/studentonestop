# Student One Stop

- `student-one-stop-backend`: Spring Boot, PostgreSQL/Supabase, Claude API
- `student-one-stop-frontend`: React (Vite), Supabase login

## First run

1. In Supabase, open SQL Editor and run `V3__ai_counsellor_tables.sql`, `V4__exams_and_applications.sql` and then `V5__onboarding_and_admission_routes.sql` from `student-one-stop-backend/src/main/resources/db/migration/`. A new database needs V1 and V2 first.
2. In IntelliJ, open Run, Edit Configurations, Environment variables. Add `DB_PASSWORD` and `ANTHROPIC_API_KEY`.
3. Run `StudentOneStopApplication`, then open http://localhost:8080/api/health.
4. In `student-one-stop-frontend`, copy `.env.example` to `.env.local` and put in your Supabase anon key (Supabase, Project Settings, API Keys).
5. In the same folder, run `npm install` and `npm run dev`, then open http://localhost:5173.
6. In Supabase, open Authentication, Sign In / Providers, Email, turn off "Confirm email" and save. Students can then log in with any email address straight after signing up. Nothing proves that the address is theirs.
7. The login page offers Student Login and College Login. The demo college's login is shown there; http://localhost:5173/college opens it directly. Set `DEMO_COLLEGE_LOGIN=false` on the backend before real students use the app.
