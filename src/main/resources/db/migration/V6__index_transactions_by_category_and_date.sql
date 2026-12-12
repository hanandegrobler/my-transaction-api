-- GET /api/insights/uncategorised reads one category's transactions in a date range, across all clients. Replacing the
-- category index with a (category, date) index lets it read only that range. Still one index, so inserts cost the
-- same, and category_id still comes first, so it still serves the foreign key.
CREATE INDEX ix_transactions_category_date ON transactions (category_id, transaction_date);
DROP INDEX ix_transactions_category;
