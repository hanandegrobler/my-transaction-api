CREATE TABLE transactions (
    id               BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    client_id        INTEGER        NOT NULL CHECK (client_id BETWEEN 10000000 AND 99999999),
    source           VARCHAR(50)    NOT NULL,
    amount           NUMERIC(19, 4) NOT NULL CHECK (amount > 0),
    transaction_date TIMESTAMPTZ    NOT NULL,
    currency_code    CHAR(3)        NOT NULL CHECK (currency_code ~ '^[A-Z]{3}$'),
    transaction_type VARCHAR(6)     NOT NULL CHECK (transaction_type IN ('DEBIT', 'CREDIT'))
);
