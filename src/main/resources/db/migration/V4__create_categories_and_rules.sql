-- Categories group transactions (Groceries, Transport, ...). Rules decide which category a transaction gets.
-- The app reads the rules once at startup, so a change to them takes effect when the app is next deployed.
-- Transactions that already exist are not re-categorised: they are set to UNCATEGORISED below.

CREATE TABLE categories (
    id   INTEGER GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    code VARCHAR(30) NOT NULL UNIQUE CHECK (code ~ '^[A-Z_]+$'),
    name VARCHAR(50) NOT NULL
);

-- An MCC rule covers one merchant category code, or a range of them (mcc_from = mcc_to for one code).
-- A description rule matches the start of, or any part of, the transaction description. Patterns are stored in
-- capitals because matching ignores case. When several rules match, the longest description pattern wins, then
-- the narrowest MCC range (see CategoryMatcher).
CREATE TABLE category_rules (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    category_id INTEGER     NOT NULL REFERENCES categories (id),
    match_type  VARCHAR(30) NOT NULL CHECK (match_type IN ('MCC', 'DESCRIPTION_STARTS_WITH', 'DESCRIPTION_CONTAINS')),
    mcc_from    INTEGER,
    mcc_to      INTEGER,
    pattern     VARCHAR(100),
    CONSTRAINT ck_category_rules_shape CHECK (
        (match_type = 'MCC'
            AND mcc_from BETWEEN 0 AND 9999 AND mcc_to BETWEEN mcc_from AND 9999
            AND pattern IS NULL)
        OR
        (match_type IN ('DESCRIPTION_STARTS_WITH', 'DESCRIPTION_CONTAINS')
            AND pattern IS NOT NULL AND length(pattern) >= 3 AND pattern = upper(pattern)
            AND mcc_from IS NULL AND mcc_to IS NULL))
);

CREATE UNIQUE INDEX uq_category_rules_mcc ON category_rules (mcc_from, mcc_to) WHERE match_type = 'MCC';
CREATE UNIQUE INDEX uq_category_rules_description ON category_rules (match_type, pattern)
    WHERE match_type <> 'MCC';
CREATE INDEX ix_category_rules_category ON category_rules (category_id);

INSERT INTO categories (code, name) VALUES
    ('GROCERIES', 'Groceries'),
    ('FUEL', 'Fuel'),
    ('TRANSPORT', 'Transport'),
    ('EATING_OUT', 'Eating out'),
    ('SHOPPING', 'Shopping'),
    ('UTILITIES', 'Utilities'),
    ('HEALTH', 'Health'),
    ('ENTERTAINMENT', 'Entertainment'),
    ('TRAVEL', 'Travel'),
    ('INSURANCE', 'Insurance'),
    ('INCOME', 'Income'),
    ('CASH_WITHDRAWALS', 'Cash withdrawals'),
    ('UNCATEGORISED', 'Uncategorised');

-- Starter MCC rules. Ranges and codes follow the card networks' merchant category codes (ISO 18245).
INSERT INTO category_rules (category_id, match_type, mcc_from, mcc_to)
SELECT c.id, 'MCC', v.mcc_from, v.mcc_to
FROM (VALUES
    ('GROCERIES', 5411, 5411),  -- grocery stores and supermarkets
    ('GROCERIES', 5422, 5422),  -- freezer and locker meat provisioners
    ('GROCERIES', 5441, 5441),  -- candy, nut and confectionery stores
    ('GROCERIES', 5451, 5451),  -- dairy products
    ('GROCERIES', 5462, 5462),  -- bakeries
    ('GROCERIES', 5499, 5499),  -- miscellaneous food stores, convenience stores
    ('FUEL', 5541, 5541),       -- service stations
    ('FUEL', 5542, 5542),       -- automated fuel dispensers
    ('FUEL', 5983, 5983),       -- fuel dealers
    ('TRANSPORT', 4111, 4111),  -- local and suburban commuter transport
    ('TRANSPORT', 4112, 4112),  -- passenger railways
    ('TRANSPORT', 4121, 4121),  -- taxis and limousines
    ('TRANSPORT', 4131, 4131),  -- bus lines
    ('TRANSPORT', 4784, 4784),  -- tolls and bridge fees
    ('TRANSPORT', 4789, 4789),  -- transportation services
    ('TRANSPORT', 7523, 7523),  -- parking lots and garages
    ('EATING_OUT', 5811, 5811), -- caterers
    ('EATING_OUT', 5812, 5812), -- restaurants
    ('EATING_OUT', 5813, 5813), -- bars and taverns
    ('EATING_OUT', 5814, 5814), -- fast food
    ('SHOPPING', 5200, 5200),   -- home supply warehouses
    ('SHOPPING', 5251, 5251),   -- hardware stores
    ('SHOPPING', 5310, 5310),   -- discount stores
    ('SHOPPING', 5311, 5311),   -- department stores
    ('SHOPPING', 5331, 5331),   -- variety stores
    ('SHOPPING', 5651, 5651),   -- family clothing
    ('SHOPPING', 5691, 5691),   -- clothing stores
    ('SHOPPING', 5699, 5699),   -- miscellaneous apparel
    ('SHOPPING', 5712, 5712),   -- furniture
    ('SHOPPING', 5732, 5732),   -- electronics
    ('SHOPPING', 5942, 5942),   -- book stores
    ('SHOPPING', 5945, 5945),   -- toys and hobbies
    ('SHOPPING', 5999, 5999),   -- miscellaneous retail
    ('UTILITIES', 4814, 4814),  -- telecommunication services
    ('UTILITIES', 4816, 4816),  -- computer network services
    ('UTILITIES', 4899, 4899),  -- cable, satellite and pay TV
    ('UTILITIES', 4900, 4900),  -- electric, gas, water and sanitary
    ('HEALTH', 5912, 5912),     -- pharmacies
    ('HEALTH', 8011, 8011),     -- doctors
    ('HEALTH', 8021, 8021),     -- dentists
    ('HEALTH', 8043, 8043),     -- opticians
    ('HEALTH', 8062, 8062),     -- hospitals
    ('HEALTH', 8071, 8071),     -- medical laboratories
    ('HEALTH', 8099, 8099),     -- medical services
    ('ENTERTAINMENT', 5815, 5818), -- digital goods: media, games, applications
    ('ENTERTAINMENT', 7832, 7832), -- cinemas
    ('ENTERTAINMENT', 7922, 7922), -- theatre and ticket agencies
    ('ENTERTAINMENT', 7941, 7941), -- sports clubs
    ('ENTERTAINMENT', 7991, 7991), -- tourist attractions
    ('ENTERTAINMENT', 7996, 7996), -- amusement parks
    ('ENTERTAINMENT', 7997, 7997), -- recreation and sports memberships
    ('TRAVEL', 3000, 3299),     -- airlines
    ('TRAVEL', 3351, 3441),     -- car rental companies
    ('TRAVEL', 3501, 3838),     -- hotel and lodging brands
    ('TRAVEL', 4511, 4511),     -- airlines and air carriers
    ('TRAVEL', 4722, 4722),     -- travel agencies
    ('TRAVEL', 7011, 7011),     -- hotels, motels and resorts
    ('INSURANCE', 6300, 6300),  -- insurance sales and underwriting
    ('INSURANCE', 6399, 6399),  -- insurance
    ('CASH_WITHDRAWALS', 6010, 6011) -- cash disbursements (bank counter and ATM)
) AS v (category_code, mcc_from, mcc_to)
JOIN categories c ON c.code = v.category_code;

-- Starter description rules for well-known South African merchants and payers. They are examples to change.
-- Leave ambiguous merchants (such as Woolworths) to the MCC rules above.
INSERT INTO category_rules (category_id, match_type, pattern)
SELECT c.id, v.match_type, v.pattern
FROM (VALUES
    ('GROCERIES', 'DESCRIPTION_STARTS_WITH', 'CHECKERS'),
    ('GROCERIES', 'DESCRIPTION_STARTS_WITH', 'SHOPRITE'),
    ('GROCERIES', 'DESCRIPTION_STARTS_WITH', 'PICK N PAY'),
    ('GROCERIES', 'DESCRIPTION_STARTS_WITH', 'FOOD LOVERS'),
    ('GROCERIES', 'DESCRIPTION_CONTAINS', 'WOOLWORTHS FOOD'),
    ('FUEL', 'DESCRIPTION_STARTS_WITH', 'ENGEN'),
    ('FUEL', 'DESCRIPTION_STARTS_WITH', 'SASOL'),
    ('FUEL', 'DESCRIPTION_STARTS_WITH', 'CALTEX'),
    ('FUEL', 'DESCRIPTION_STARTS_WITH', 'SHELL'),
    ('TRANSPORT', 'DESCRIPTION_STARTS_WITH', 'UBER'),
    ('TRANSPORT', 'DESCRIPTION_STARTS_WITH', 'BOLT.EU'),
    ('TRANSPORT', 'DESCRIPTION_CONTAINS', 'GAUTRAIN'),
    ('TRANSPORT', 'DESCRIPTION_CONTAINS', 'SANRAL'),
    ('EATING_OUT', 'DESCRIPTION_CONTAINS', 'UBER EATS'),
    ('EATING_OUT', 'DESCRIPTION_CONTAINS', 'MR D FOOD'),
    ('EATING_OUT', 'DESCRIPTION_STARTS_WITH', 'KFC'),
    ('EATING_OUT', 'DESCRIPTION_STARTS_WITH', 'NANDO'),
    ('EATING_OUT', 'DESCRIPTION_STARTS_WITH', 'MCDONALD'),
    ('EATING_OUT', 'DESCRIPTION_STARTS_WITH', 'STEERS'),
    ('EATING_OUT', 'DESCRIPTION_STARTS_WITH', 'WIMPY'),
    ('EATING_OUT', 'DESCRIPTION_STARTS_WITH', 'DOMINO'),
    ('SHOPPING', 'DESCRIPTION_CONTAINS', 'TAKEALOT'),
    ('SHOPPING', 'DESCRIPTION_STARTS_WITH', 'AMAZON'),
    ('SHOPPING', 'DESCRIPTION_STARTS_WITH', 'MR PRICE'),
    ('SHOPPING', 'DESCRIPTION_STARTS_WITH', 'TRUWORTHS'),
    ('UTILITIES', 'DESCRIPTION_CONTAINS', 'ESKOM'),
    ('UTILITIES', 'DESCRIPTION_STARTS_WITH', 'CITY OF'),
    ('UTILITIES', 'DESCRIPTION_STARTS_WITH', 'TELKOM'),
    ('UTILITIES', 'DESCRIPTION_STARTS_WITH', 'VODACOM'),
    ('UTILITIES', 'DESCRIPTION_STARTS_WITH', 'MTN'),
    ('UTILITIES', 'DESCRIPTION_STARTS_WITH', 'CELL C'),
    ('HEALTH', 'DESCRIPTION_STARTS_WITH', 'CLICKS'),
    ('HEALTH', 'DESCRIPTION_STARTS_WITH', 'DIS-CHEM'),
    ('ENTERTAINMENT', 'DESCRIPTION_CONTAINS', 'NETFLIX'),
    ('ENTERTAINMENT', 'DESCRIPTION_CONTAINS', 'SHOWMAX'),
    ('ENTERTAINMENT', 'DESCRIPTION_CONTAINS', 'SPOTIFY'),
    ('ENTERTAINMENT', 'DESCRIPTION_CONTAINS', 'DSTV'),
    ('INSURANCE', 'DESCRIPTION_STARTS_WITH', 'DISCOVERY'),
    ('INSURANCE', 'DESCRIPTION_STARTS_WITH', 'OLD MUTUAL'),
    ('INSURANCE', 'DESCRIPTION_STARTS_WITH', 'SANLAM'),
    ('INSURANCE', 'DESCRIPTION_STARTS_WITH', 'OUTSURANCE'),
    ('INSURANCE', 'DESCRIPTION_STARTS_WITH', 'MOMENTUM'),
    ('INSURANCE', 'DESCRIPTION_STARTS_WITH', 'HOLLARD'),
    ('INCOME', 'DESCRIPTION_CONTAINS', 'SALARY'),
    ('INCOME', 'DESCRIPTION_CONTAINS', 'PAYROLL'),
    ('INCOME', 'DESCRIPTION_CONTAINS', 'DIVIDEND')
) AS v (category_code, match_type, pattern)
JOIN categories c ON c.code = v.category_code;

-- Transactions: the MCC as sent, the category, and the rule that chose it (empty when nothing matched).
ALTER TABLE transactions ADD COLUMN mcc CHAR(4) CHECK (mcc ~ '^[0-9]{4}$');
ALTER TABLE transactions ADD COLUMN category_id INTEGER REFERENCES categories (id);
ALTER TABLE transactions ADD COLUMN category_rule_id BIGINT REFERENCES category_rules (id) ON DELETE SET NULL;

UPDATE transactions SET category_id = (SELECT id FROM categories WHERE code = 'UNCATEGORISED');
ALTER TABLE transactions ALTER COLUMN category_id SET NOT NULL;

CREATE INDEX ix_transactions_category ON transactions (category_id);
CREATE INDEX ix_transactions_category_rule ON transactions (category_rule_id);
