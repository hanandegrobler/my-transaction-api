-- A short narrative for the transaction, such as "Checkers Sandton" or "Netflix subscription".
-- Optional: existing rows have none, and not every source sends one.
ALTER TABLE transactions ADD COLUMN description VARCHAR(255);

-- The merchant's own reference for the transaction, such as an invoice, order or terminal number.
-- Optional: EFTs and debit orders don't always involve a merchant.
ALTER TABLE transactions ADD COLUMN merchant_reference VARCHAR(100);
