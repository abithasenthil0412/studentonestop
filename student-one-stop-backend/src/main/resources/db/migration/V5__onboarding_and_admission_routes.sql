-- Step-by-step onboarding, exam ranks, and each college's real admission route.
-- Additive migration: run after V4. It is safe to run more than once, and no data is deleted.

-- ---------- Onboarding answers ----------

CREATE TABLE IF NOT EXISTS public.student_onboarding (
    student_id UUID PRIMARY KEY REFERENCES public.students(id) ON DELETE CASCADE,
    twelfth_published BOOLEAN,
    predicted_answered BOOLEAN NOT NULL DEFAULT FALSE,
    stream TEXT,
    subjects JSONB NOT NULL DEFAULT '[]'::jsonb,
    exams_answered BOOLEAN NOT NULL DEFAULT FALSE,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
ALTER TABLE public.student_onboarding ENABLE ROW LEVEL SECURITY;

-- ---------- Marks typed in by hand, and predicted 12th marks ----------

ALTER TABLE public.documents DROP CONSTRAINT IF EXISTS documents_document_type_check;
ALTER TABLE public.documents ADD CONSTRAINT documents_document_type_check
    CHECK (document_type IS NULL OR document_type IN ('10th Marksheet','12th Marksheet','Predicted 12th Marks','Certificate'));
ALTER TABLE public.documents DROP CONSTRAINT IF EXISTS documents_extraction_status_check;
ALTER TABLE public.documents ADD CONSTRAINT documents_extraction_status_check
    CHECK (extraction_status IS NULL OR extraction_status IN ('Extracted','Entered by student'));
CREATE UNIQUE INDEX IF NOT EXISTS uq_documents_student_predicted ON public.documents(student_id) WHERE document_type = 'Predicted 12th Marks';
ALTER TABLE public.academic_records DROP CONSTRAINT IF EXISTS academic_records_exam_type_check;
ALTER TABLE public.academic_records ADD CONSTRAINT academic_records_exam_type_check
    CHECK (exam_type IN ('10th Board','12th Board','12th Predicted'));

-- ---------- Exams: planned as well as taken, and ranks as well as scores ----------

ALTER TABLE public.student_exams ADD COLUMN IF NOT EXISTS exam_rank INTEGER CHECK (exam_rank IS NULL OR exam_rank > 0);
ALTER TABLE public.student_exams ALTER COLUMN maximum_score DROP NOT NULL;
ALTER TABLE public.student_exams DROP CONSTRAINT IF EXISTS student_exams_result_status_check;
ALTER TABLE public.student_exams ADD CONSTRAINT student_exams_result_status_check CHECK (result_status IN ('Planned','Awaited','Declared'));
ALTER TABLE public.student_exams DROP CONSTRAINT IF EXISTS student_exams_check;
ALTER TABLE public.student_exams ADD CONSTRAINT student_exams_check CHECK (result_status <> 'Declared' OR score IS NOT NULL OR exam_rank IS NOT NULL);

-- ---------- How each college really admits students ----------

ALTER TABLE public.college_list_items ADD COLUMN IF NOT EXISTS admission_route JSONB;
ALTER TABLE public.college_list_items ADD COLUMN IF NOT EXISTS exam_closing_rank INTEGER;
