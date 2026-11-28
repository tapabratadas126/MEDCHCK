-- Profile data is split across these user-owned tables in the deployed schema.
-- Keep IDs database-generated; clients must not send IDs on insert.

CREATE TABLE IF NOT EXISTS public.patient_profiles (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id uuid NOT NULL UNIQUE REFERENCES auth.users(id) ON DELETE CASCADE,
    full_name text,
    phone text,
    date_of_birth date,
    city text,
    created_at timestamptz DEFAULT now(),
    updated_at timestamptz DEFAULT now(),
    allow_data_use boolean DEFAULT false,
    allow_sharing boolean DEFAULT false
);

CREATE TABLE IF NOT EXISTS public.patient_allergies (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id uuid NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
    allergen_name text NOT NULL,
    reaction text,
    severity text DEFAULT 'Not specified',
    created_at timestamptz DEFAULT now(),
    updated_at timestamptz DEFAULT now()
);

CREATE TABLE IF NOT EXISTS public.patient_conditions (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id uuid NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
    category text NOT NULL CHECK (category IN ('medical', 'kidney', 'liver')),
    condition_name text NOT NULL,
    created_at timestamptz DEFAULT now()
);

CREATE TABLE IF NOT EXISTS public.patient_other_medicines (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id uuid NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
    medicine_name text NOT NULL,
    created_at timestamptz DEFAULT now()
);

ALTER TABLE public.patient_profiles ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.patient_allergies ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.patient_conditions ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.patient_other_medicines ENABLE ROW LEVEL SECURITY;

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_policies WHERE schemaname = 'public' AND tablename = 'patient_profiles' AND policyname = 'Users manage own profile') THEN
        CREATE POLICY "Users manage own profile" ON public.patient_profiles FOR ALL TO authenticated
            USING ((SELECT auth.uid()) = user_id) WITH CHECK ((SELECT auth.uid()) = user_id);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_policies WHERE schemaname = 'public' AND tablename = 'patient_allergies' AND policyname = 'Users manage own allergies') THEN
        CREATE POLICY "Users manage own allergies" ON public.patient_allergies FOR ALL TO authenticated
            USING ((SELECT auth.uid()) = user_id) WITH CHECK ((SELECT auth.uid()) = user_id);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_policies WHERE schemaname = 'public' AND tablename = 'patient_conditions' AND policyname = 'Users manage own conditions') THEN
        CREATE POLICY "Users manage own conditions" ON public.patient_conditions FOR ALL TO authenticated
            USING ((SELECT auth.uid()) = user_id) WITH CHECK ((SELECT auth.uid()) = user_id);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_policies WHERE schemaname = 'public' AND tablename = 'patient_other_medicines' AND policyname = 'Users manage own other medicines') THEN
        CREATE POLICY "Users manage own other medicines" ON public.patient_other_medicines FOR ALL TO authenticated
            USING ((SELECT auth.uid()) = user_id) WITH CHECK ((SELECT auth.uid()) = user_id);
    END IF;
END $$;

GRANT SELECT, INSERT, UPDATE, DELETE ON public.patient_profiles, public.patient_allergies,
    public.patient_conditions, public.patient_other_medicines TO authenticated;
GRANT USAGE, SELECT ON SEQUENCE public.patient_profiles_id_seq, public.patient_allergies_id_seq,
    public.patient_conditions_id_seq, public.patient_other_medicines_id_seq TO authenticated;
