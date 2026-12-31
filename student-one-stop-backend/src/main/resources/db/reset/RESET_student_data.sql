-- DELETES EVERY STUDENT and everything that belongs to them. This cannot be undone.
-- It is not a migration: run it by hand in the Supabase SQL Editor, only when you want to start fresh.
--
-- Deleted: student profiles, marks, documents, certificates, exams, counselor chats, college lists and applications.
-- Kept:    the demo college, every other college with its courses, and the login accounts (emails and passwords).
--
-- If any line fails, nothing is deleted.

BEGIN;
DELETE FROM public.applications;
DELETE FROM public.marks;
DELETE FROM public.students; -- the rest of a student's data goes with the student
COMMIT;

-- What is left. students, marks and applications must be 0, and demo_college must be 1.
SELECT (SELECT COUNT(*) FROM public.students) AS students,
       (SELECT COUNT(*) FROM public.marks) AS marks,
       (SELECT COUNT(*) FROM public.documents) AS documents,
       (SELECT COUNT(*) FROM public.college_lists) AS college_lists,
       (SELECT COUNT(*) FROM public.applications) AS applications,
       (SELECT COUNT(*) FROM public.colleges WHERE id = 'de300000-0000-4000-8000-000000000001') AS demo_college;
