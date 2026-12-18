--liquibase formatted sql

--changeset microstack-lab:electricity-local-reset-and-seed-eic-access-001 runAlways:true
DELETE FROM person_eic_access;

-- demo1 keeps the original EIC; demo2 receives access to the additional local test EIC.
-- SUPER_ADMIN (demo admin) bypasses per-EIC rights in the API.
INSERT INTO person_eic_access (person_id, eic, valid_from, valid_until) VALUES
    ('b7f2d9e3-7d5a-4d0e-8a1b-000000000002', '38ZEE-8472916K-Z', TIMESTAMP WITH TIME ZONE '2020-01-01 00:00:00+00:00', NULL),
    ('b7f2d9e3-7d5a-4d0e-8a1b-000000000003', '38ZEE-5926408M-X', TIMESTAMP WITH TIME ZONE '2020-01-01 00:00:00+00:00', NULL);
