INSERT INTO cp_bank_partners (id, partner_code, partner_name, country_code, active)
VALUES
    ('11111111-1111-1111-1111-111111111111', 'CHASE_US', 'JPMorgan Chase Bank', 'US', TRUE),
    ('22222222-2222-2222-2222-222222222222', 'BOFA_US', 'Bank of America', 'US', TRUE)
ON CONFLICT (partner_code) DO NOTHING;

INSERT INTO cp_bin_rules (id, bank_partner_id, bin_prefix, bin_length, card_network, active, priority)
VALUES
    ('aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaa1', '11111111-1111-1111-1111-111111111111', '424242', 6, 'VISA', TRUE, 10),
    ('aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaa2', '11111111-1111-1111-1111-111111111111', '42424242', 8, 'VISA', TRUE, 5),
    ('bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbb1', '22222222-2222-2222-2222-222222222222', '555555', 6, 'MASTERCARD', TRUE, 10)
ON CONFLICT DO NOTHING;
