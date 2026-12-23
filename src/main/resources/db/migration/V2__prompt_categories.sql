CREATE TABLE prompt_categories (
    id UUID PRIMARY KEY,
    category_key VARCHAR(100) NOT NULL UNIQUE,
    title VARCHAR(150) NOT NULL,
    selection_mode VARCHAR(20) NOT NULL CHECK (selection_mode IN ('MULTI', 'SINGLE')),
    hint_label VARCHAR(100) NOT NULL,
    prompt_label VARCHAR(100) NOT NULL,
    sort_order INT NOT NULL DEFAULT 0,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_prompt_categories_active_sort
    ON prompt_categories(is_active, sort_order, category_key);

CREATE TABLE prompt_category_options (
    id UUID PRIMARY KEY,
    category_id UUID NOT NULL REFERENCES prompt_categories(id) ON DELETE CASCADE,
    option_key VARCHAR(100) NOT NULL,
    label VARCHAR(150) NOT NULL,
    prompt_value VARCHAR(250) NOT NULL,
    is_default BOOLEAN NOT NULL DEFAULT FALSE,
    sort_order INT NOT NULL DEFAULT 0,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    CONSTRAINT uq_prompt_category_option UNIQUE (category_id, option_key)
);

CREATE INDEX idx_prompt_options_category_active_sort
    ON prompt_category_options(category_id, is_active, sort_order, option_key);

-- Seed initial BYO-AI prompt categories matching client MVP defaults 1:1
INSERT INTO prompt_categories (
    id, category_key, title, selection_mode, hint_label, prompt_label, sort_order, is_active, updated_at
) VALUES
    (
        '11111111-1111-4111-8111-000000000001',
        'interests',
        'INTERESTS & VIBES',
        'MULTI',
        'MULTI-SELECT',
        'Interests',
        1,
        TRUE,
        NOW()
    ),
    (
        '11111111-1111-4111-8111-000000000002',
        'budget',
        'BUDGET',
        'SINGLE',
        'SINGLE CHOICE',
        'Budget',
        2,
        TRUE,
        NOW()
    );

INSERT INTO prompt_category_options (
    id, category_id, option_key, label, prompt_value, is_default, sort_order, is_active
) VALUES
    -- Interests options
    (
        '22222222-2222-4222-8222-000000000001',
        '11111111-1111-4111-8111-000000000001',
        'food',
        'Food',
        'Food',
        TRUE,
        1,
        TRUE
    ),
    (
        '22222222-2222-4222-8222-000000000002',
        '11111111-1111-4111-8111-000000000001',
        'temples',
        'Temples',
        'Temples',
        TRUE,
        2,
        TRUE
    ),
    (
        '22222222-2222-4222-8222-000000000003',
        '11111111-1111-4111-8111-000000000001',
        'museums',
        'Museums',
        'Museums',
        FALSE,
        3,
        TRUE
    ),
    (
        '22222222-2222-4222-8222-000000000004',
        '11111111-1111-4111-8111-000000000001',
        'nature',
        'Nature',
        'Nature',
        FALSE,
        4,
        TRUE
    ),
    (
        '22222222-2222-4222-8222-000000000005',
        '11111111-1111-4111-8111-000000000001',
        'hidden_cafes',
        'Hidden Cafes',
        'Hidden Cafes',
        FALSE,
        5,
        TRUE
    ),
    -- Budget options
    (
        '22222222-2222-4222-8222-000000000101',
        '11111111-1111-4111-8111-000000000002',
        'budget',
        'Budget $',
        'budget-friendly',
        FALSE,
        1,
        TRUE
    ),
    (
        '22222222-2222-4222-8222-000000000102',
        '11111111-1111-4111-8111-000000000002',
        'moderate',
        'Moderate $$',
        'moderate',
        TRUE,
        2,
        TRUE
    ),
    (
        '22222222-2222-4222-8222-000000000103',
        '11111111-1111-4111-8111-000000000002',
        'luxury',
        'Luxury $$$',
        'luxury',
        FALSE,
        3,
        TRUE
    );
