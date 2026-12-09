ALTER TABLE transactions ADD COLUMN reference VARCHAR(100);

UPDATE transactions SET reference = 'LEGACY-' || id;

ALTER TABLE transactions
    ALTER COLUMN reference SET NOT NULL,
    ADD CONSTRAINT uq_transactions_reference UNIQUE (reference);
