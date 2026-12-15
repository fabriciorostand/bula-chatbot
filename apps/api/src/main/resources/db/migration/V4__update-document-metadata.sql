UPDATE vector_store
SET metadata = (
    metadata::jsonb || jsonb_build_object(
        'documento', CASE
            WHEN metadata->>'source' = 'L14133.pdf' THEN '14.133/2021'
            ELSE '67/2021'
        END,
        'norma', CASE
            WHEN metadata->>'source' = 'L14133.pdf' THEN 'Lei'
            ELSE 'Instrução Normativa'
        END,
        'esfera', 'Federal',
        'status', 'Vigente'
    )
)::json
WHERE metadata->>'source' IN (
    'L14133.pdf',
    'instrucao-normativa-seges-no-67-2021.pdf'
);
