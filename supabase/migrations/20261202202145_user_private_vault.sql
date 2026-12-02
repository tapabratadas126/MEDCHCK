CREATE TABLE IF NOT EXISTS public.user_private_vault (
    user_id uuid PRIMARY KEY REFERENCES auth.users(id) ON DELETE CASCADE,
    kdf_salt text NOT NULL,
    wrapped_data_key text NOT NULL,
    wrapped_data_key_nonce text NOT NULL,
    payload_ciphertext text NOT NULL,
    payload_nonce text NOT NULL,
    revision bigint NOT NULL DEFAULT 1 CHECK (revision > 0),
    legacy_migration_complete boolean NOT NULL DEFAULT false,
    updated_at timestamptz NOT NULL DEFAULT now()
);

ALTER TABLE public.user_private_vault ENABLE ROW LEVEL SECURITY;

CREATE POLICY "Users manage their private vault"
    ON public.user_private_vault
    FOR ALL
    TO authenticated
    USING ((SELECT auth.uid()) = user_id)
    WITH CHECK ((SELECT auth.uid()) = user_id);

GRANT SELECT, INSERT, UPDATE ON public.user_private_vault TO authenticated;

CREATE OR REPLACE FUNCTION public.save_private_vault_payload(
    p_payload_ciphertext text,
    p_payload_nonce text,
    p_expected_revision bigint
)
RETURNS bigint
LANGUAGE plpgsql
SECURITY INVOKER
SET search_path = ''
AS $$
DECLARE
    next_revision bigint;
BEGIN
    UPDATE public.user_private_vault
       SET payload_ciphertext = p_payload_ciphertext,
           payload_nonce = p_payload_nonce,
           revision = revision + 1,
           updated_at = now()
     WHERE user_id = (SELECT auth.uid())
       AND revision = p_expected_revision
    RETURNING revision INTO next_revision;

    IF next_revision IS NULL THEN
        RAISE EXCEPTION 'Private vault changed on another device'
            USING ERRCODE = '40001';
    END IF;

    RETURN next_revision;
END;
$$;

REVOKE ALL ON FUNCTION public.save_private_vault_payload(text, text, bigint) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.save_private_vault_payload(text, text, bigint) TO authenticated;
