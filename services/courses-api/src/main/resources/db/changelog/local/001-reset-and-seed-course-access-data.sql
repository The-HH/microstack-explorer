--liquibase formatted sql

--changeset microstack-lab:courses-local-reset-and-seed-course-access-001 context:local runAlways:true
DELETE FROM person_course_access;

-- Local demo users demo1 and demo2 have the courses feature in access-api.
INSERT INTO person_course_access (person_id, course_id, valid_from, valid_until) VALUES
    ('b7f2d9e3-7d5a-4d0e-8a1b-000000000002', 'COURSE-DEMO-001', TIMESTAMP WITH TIME ZONE '2020-01-01 00:00:00+00:00', NULL),
    ('b7f2d9e3-7d5a-4d0e-8a1b-000000000002', 'COURSE-DEMO-002', TIMESTAMP WITH TIME ZONE '2020-01-01 00:00:00+00:00', NULL),
    ('b7f2d9e3-7d5a-4d0e-8a1b-000000000003', 'COURSE-DEMO-001', TIMESTAMP WITH TIME ZONE '2020-01-01 00:00:00+00:00', NULL),
    ('b7f2d9e3-7d5a-4d0e-8a1b-000000000003', 'COURSE-DEMO-002', TIMESTAMP WITH TIME ZONE '2020-01-01 00:00:00+00:00', NULL);
