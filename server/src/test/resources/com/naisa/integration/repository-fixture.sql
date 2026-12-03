-- Negative IDs keep these rollback-only examples independent of the startup seeders.
INSERT INTO clients (id, api_key) VALUES
    (-1, '00000000-0000-0000-0000-000000000001'),
    (-2, '00000000-0000-0000-0000-000000000002');
INSERT INTO venues (id, name, address, latitude, longitude, timezone) VALUES
    (-1, 'North court', '1 Main St', 40, -74, 'America/New_York'),
    (-2, 'South court', '2 Main St', 40, -74, 'America/New_York'),
    (-3, 'New court', '3 Main St', 40, -74, 'America/New_York');
INSERT INTO sports (id, name) VALUES (-1, 'Tennis'), (-2, 'Squash'), (-3, 'Volleyball');
INSERT INTO venue_sports (id, venue_id, sport_id, price, is_indoor) VALUES
    (-11, -1, -1, 0.00, false), (-12, -1, -2, 15.00, true), (-21, -2, -1, 12.50, true);
INSERT INTO opening_intervals (id, venue_id, day_of_week, opens_at, closes_at) VALUES
    (-11, -1, 'MONDAY', '08:00', '12:00'), (-12, -1, 'MONDAY', '14:00', '20:00'),
    (-21, -2, 'TUESDAY', '09:00', '17:00');

INSERT INTO reviews (id, client_id, external_user_id, venue_id, sport_id, rating,
                     created_at, updated_at) VALUES
    (-1, -1, 'alice', -1, NULL, 1, '2020-01-01T00:00:00Z', '2020-01-01T00:00:00Z'),
    (-2, -1, 'alice', -1, -1,   2, '2020-01-01T00:00:00Z', '2020-01-01T00:00:00Z'),
    (-3, -2, 'alice', -1, NULL, 3, '2020-01-01T00:00:00Z', '2020-01-01T00:00:00Z'),
    (-4, -1, 'bob',   -1, NULL, 4, '2020-01-01T00:00:00Z', '2020-01-01T00:00:00Z'),
    (-5, -1, 'alice', -2, NULL, 5, '2020-01-01T00:00:00Z', '2020-01-01T00:00:00Z');

-- Two clients use "alice". Rows -7 and -6 tie for one reporter. Row -5 ties
-- with them across reporters. The newest reports belong to other venues or sports.
INSERT INTO crowd_reports (id, client_id, external_user_id, venue_id, sport_id,
                           crowd_level, created_at) VALUES
    (-10, -1, 'expired', -1, NULL, 'LIGHT',    '2024-12-31T23:59:59Z'),
    (-9,  -1, 'bob',     -1, NULL, 'LIGHT',    '2025-01-01T00:00:00Z'),
    (-8,  -1, 'alice',   -1, NULL, 'MODERATE', '2025-01-01T00:01:00Z'),
    (-7,  -1, 'alice',   -1, -1,   'BUSY',     '2025-01-01T00:02:00Z'),
    (-6,  -1, 'alice',   -1, -1,   'PACKED',   '2025-01-01T00:02:00Z'),
    (-5,  -2, 'alice',   -1, NULL, 'EMPTY',    '2025-01-01T00:02:00Z'),
    (-4,  -1, 'alice',   -1, -2,   'LIGHT',    '2025-01-01T00:03:00Z'),
    (-3,  -1, 'bob',     -2, NULL, 'PACKED',   '2025-01-01T00:04:00Z');
