--liquibase formatted sql

--changeset microstack-lab:access-test-seed-001
INSERT INTO app_user (subject, username, password_hash, role) VALUES
    ('test-user-1', 'demo1', '$2a$10$zXxfeX4ecV.2R9FslxdWBe.OHySabJI9tAmF5PIjeISsV1w70nFe.', 'USER');
