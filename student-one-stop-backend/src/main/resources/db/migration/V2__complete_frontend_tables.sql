-- Additive compatibility migration for the Student One Stop API.
-- Safe for the existing five-table schema: no existing rows or tables are dropped.

CREATE UNIQUE INDEX IF NOT EXISTS uq_applications_student_course
    ON public.applications(student_id, course_id);

CREATE TABLE IF NOT EXISTS public.scholarships (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    college_id UUID NOT NULL REFERENCES public.colleges(id) ON DELETE CASCADE,
    scholarship_name TEXT NOT NULL,
    description TEXT,
    amount NUMERIC(12,2) CHECK (amount IS NULL OR amount >= 0),
    eligibility TEXT,
    application_deadline DATE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS public.notifications (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    student_id UUID NOT NULL REFERENCES public.students(id) ON DELETE CASCADE,
    message TEXT NOT NULL,
    is_read BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS public.documents (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    student_id UUID NOT NULL REFERENCES public.students(id) ON DELETE CASCADE,
    application_id BIGINT REFERENCES public.applications(id) ON DELETE SET NULL,
    document_name TEXT NOT NULL,
    storage_path TEXT NOT NULL,
    verification_status TEXT NOT NULL DEFAULT 'Pending'
        CHECK (verification_status IN ('Pending','Verified','Rejected')),
    uploaded_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS public.saved_colleges (
    student_id UUID NOT NULL REFERENCES public.students(id) ON DELETE CASCADE,
    college_id UUID NOT NULL REFERENCES public.colleges(id) ON DELETE CASCADE,
    saved_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY(student_id, college_id)
);

CREATE TABLE IF NOT EXISTS public.student_skills (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    student_id UUID NOT NULL REFERENCES public.students(id) ON DELETE CASCADE,
    skill_name TEXT NOT NULL,
    proficiency_level TEXT CHECK (proficiency_level IS NULL OR proficiency_level IN ('Beginner','Intermediate','Advanced')),
    added_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE(student_id, skill_name)
);

CREATE TABLE IF NOT EXISTS public.skill_assessments (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    student_id UUID NOT NULL REFERENCES public.students(id) ON DELETE CASCADE,
    assessment_name TEXT NOT NULL,
    score NUMERIC(5,2) CHECK (score IS NULL OR (score >= 0 AND score <= 100)),
    result_summary TEXT,
    assessed_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS public.career_recommendations (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    student_id UUID NOT NULL REFERENCES public.students(id) ON DELETE CASCADE,
    career_name TEXT NOT NULL,
    explanation TEXT,
    recommended_course TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS public.admission_stages (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    application_id BIGINT NOT NULL REFERENCES public.applications(id) ON DELETE CASCADE,
    stage_name TEXT NOT NULL,
    stage_status TEXT NOT NULL DEFAULT 'Pending'
        CHECK (stage_status IN ('Pending','In Progress','Completed','Rejected')),
    notes TEXT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE(application_id, stage_name)
);

CREATE INDEX IF NOT EXISTS idx_scholarships_college_id ON public.scholarships(college_id);
CREATE INDEX IF NOT EXISTS idx_notifications_student_id ON public.notifications(student_id);
CREATE INDEX IF NOT EXISTS idx_documents_student_id ON public.documents(student_id);
CREATE INDEX IF NOT EXISTS idx_skills_student_id ON public.student_skills(student_id);
CREATE INDEX IF NOT EXISTS idx_assessments_student_id ON public.skill_assessments(student_id);
CREATE INDEX IF NOT EXISTS idx_recommendations_student_id ON public.career_recommendations(student_id);
CREATE INDEX IF NOT EXISTS idx_admission_stages_application_id ON public.admission_stages(application_id);
