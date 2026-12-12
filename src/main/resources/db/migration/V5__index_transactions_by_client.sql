-- Every client endpoint filters on client_id and a date range, so it needs this index. Without it, each request reads
-- the whole table. Newest first, because that is the order the API returns.
CREATE INDEX ix_transactions_client_date ON transactions (client_id, transaction_date DESC);
