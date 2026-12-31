-- Entrance exams, "How to Join", in-app applications and the demo college.
-- Additive migration: run after V3. It is safe to run more than once, and no data is deleted.

-- ---------- Entrance exams the student is taking or has taken ----------

CREATE TABLE IF NOT EXISTS public.student_exams (
    student_id UUID NOT NULL REFERENCES public.students(id) ON DELETE CASCADE,
    exam_name TEXT NOT NULL,
    result_status TEXT NOT NULL CHECK (result_status IN ('Declared','Awaited')),
    score NUMERIC(8,2) CHECK (score IS NULL OR score >= 0),
    maximum_score NUMERIC(8,2) NOT NULL CHECK (maximum_score > 0),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY(student_id, exam_name),
    CHECK (result_status = 'Awaited' OR score IS NOT NULL)
);

ALTER TABLE public.counsellor_sessions DROP CONSTRAINT IF EXISTS counsellor_sessions_stage_check;
ALTER TABLE public.counsellor_sessions ADD CONSTRAINT counsellor_sessions_stage_check
    CHECK (stage IN ('Interest','Skill','Details','Questions','Exams','Degrees','Feedback','Preferences','Change Reason','Completed'));

-- Past cutoffs, chances and next steps shown under a counsellor answer.
ALTER TABLE public.counsellor_messages ADD COLUMN IF NOT EXISTS details JSONB;

-- ---------- What each college in a list asks for ----------

ALTER TABLE public.college_list_items ADD COLUMN IF NOT EXISTS is_demo BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE public.college_list_items ADD COLUMN IF NOT EXISTS required_exam TEXT;
ALTER TABLE public.college_list_items ADD COLUMN IF NOT EXISTS exam_cutoff NUMERIC(8,2);
ALTER TABLE public.college_list_items ADD COLUMN IF NOT EXISTS exam_cutoff_maximum NUMERIC(8,2);
ALTER TABLE public.college_list_items ADD COLUMN IF NOT EXISTS exam_cutoff_note TEXT;
ALTER TABLE public.college_list_items ADD COLUMN IF NOT EXISTS minimum_percentage NUMERIC(5,2);
ALTER TABLE public.college_list_items ADD COLUMN IF NOT EXISTS admission_source_url TEXT;
ALTER TABLE public.college_list_items ADD COLUMN IF NOT EXISTS joining_steps JSONB;
CREATE UNIQUE INDEX IF NOT EXISTS uq_college_list_items_demo ON public.college_list_items(list_id) WHERE is_demo;

-- ---------- Applications made inside the app ----------

CREATE TABLE IF NOT EXISTS public.application_details (
    application_id BIGINT PRIMARY KEY REFERENCES public.applications(id) ON DELETE CASCADE,
    applicant_name TEXT NOT NULL,
    email TEXT NOT NULL,
    phone TEXT,
    city TEXT,
    interests TEXT NOT NULL,
    statement TEXT,
    academics JSONB NOT NULL, -- a copy of the marks and exam scores as they were when the student applied
    submitted_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- ---------- The demo college ----------

INSERT INTO public.colleges(id,college_name,email,location)
VALUES ('de300000-0000-4000-8000-000000000001','Greenfield Demo College','demo@college.test','Pune, Maharashtra')
ON CONFLICT DO NOTHING;

ALTER TABLE public.student_exams ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.application_details ENABLE ROW LEVEL SECURITY;
