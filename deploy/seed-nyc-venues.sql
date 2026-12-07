-- NYC sports venue demo data. Run with psql after Flyway creates the schema.
-- NYC Parks sources, retrieved 2026-11-30:
-- Basketball courts and map points https://data.cityofnewyork.us/d/b937-zdky
-- Tennis courts and map points https://data.cityofnewyork.us/d/dies-sqgi
-- Active sports and field lighting https://data.cityofnewyork.us/d/qnem-b8re
-- Pool locations and facility types https://data.cityofnewyork.us/d/y5rm-wagw
-- Other facilities come from these NYC Parks pages:
-- https://nycgovparks.org/parks/crotonapark
-- https://nycgovparks.org/parks/VanCortlandtPark
-- https://nycgovparks.org/parks/central-park
-- https://nycgovparks.org/parks/riversidepark
-- https://nycgovparks.org/parks/fmcp
-- https://nycgovparks.org/facilities/recreationcenters/Q099
-- https://nycgovparks.org/parks/CloveLakesPark
-- https://nycgovparks.org/parks/faber-pool-and-park
-- https://nycgovparks.org/parks/wolfespondpark
-- Seasonal pickleball at Wollman Rink https://www.city-pickle.com/locations/wollman-rink
-- The seed includes 21 park properties per borough and three tennis centers.
-- The map point shows a listed court or entrance. Other facilities can be
-- elsewhere on the same property.
-- Park prices of $0 and all daily hours of 09:00 to 20:00 are demo values.
-- Check each venue for actual fees, permits, hours, seasons, and closures.

\set ON_ERROR_STOP on
BEGIN;

CREATE TEMP TABLE nyc_seed_venues (
    property_id text PRIMARY KEY,
    name text NOT NULL,
    address text NOT NULL,
    latitude double precision NOT NULL,
    longitude double precision NOT NULL,
    venue_id bigint,
    UNIQUE (name, address)
) ON COMMIT DROP;

INSERT INTO nyc_seed_venues (property_id, name, address, latitude, longitude)
VALUES
    -- Bronx
    ('X010', 'Crotona Park', 'E. 173d St. and Crotona Ave., Bronx, NY', 40.8394, -73.8951),
    ('X219', 'Arcilla Playground', 'E 164 St. & Teller Ave., Bronx, NY', 40.8271, -73.9145),
    ('X108', 'Belmont Playground', 'Crotona Ave. & E 181 St., Bronx, NY', 40.8497, -73.8875),
    ('X194', 'Capt. Rivera Playground', 'Forest Ave. & E 156 St., Bronx, NY', 40.8179, -73.9070),
    ('X111', 'Cedar Playground', 'W 179 St. & Sedgwick Ave., Bronx, NY', 40.8548, -73.9177),
    ('X008', 'Claremont Park', 'E 170 St. & Teller Ave., Bronx, NY', 40.8378, -73.9082),
    ('X013', 'Devoe Park', 'Sedgwick Ave. & Fordham Ave., Bronx, NY', 40.8635, -73.9058),
    ('X247', 'Fox Playground', 'S/E Corner Fox St. & E 156 St., Bronx, NY', 40.8147, -73.8987),
    ('X161', 'Gun Hill Playground', 'Holland Ave. & Magenta St., Bronx, NY', 40.8747, -73.8656),
    ('X080', 'Henry Hudson Park', 'Independence & W 227 St., Bronx, NY', 40.8813, -73.9202),
    ('X228', 'I Am Park', '147 St. & Jackson Ave., Bronx, NY', 40.8110, -73.9101),
    ('X182', 'Millbrook Playground', 'E 135 St. & Cypress Ave., Bronx, NY', 40.8042, -73.9162),
    ('X168', 'Nelson Playground', 'W 166 St. & Nelson Ave., Bronx, NY', 40.8347, -73.9269),
    ('X151', 'P.O. Hillario Serrano Playground', 'Olmstead & Castle Hill Aves., Bronx, NY', 40.8237, -73.8505),
    ('X177', 'Parker Playground', 'Castle Hill Ave. & Parker St., Bronx, NY', 40.8392, -73.8530),
    ('X162', 'Parkside Playground', 'Arnow Ave. & Olinville Ave., Bronx, NY', 40.8682, -73.8680),
    ('X034', 'Rev. T. Wendell Foster Park', 'E 164 St. & River Ave., Bronx, NY', 40.8317, -73.9250),
    ('X158', 'Sedgwick Playground', 'Undercliff Ave. & Cross Bronx Expwy., Bronx, NY', 40.8455, -73.9230),
    ('X221', 'Space-Time Playground', 'Lafayette & Bolton Aves., Bronx, NY', 40.8225, -73.8598),
    ('X092', 'Van Cortlandt Park Basketball Court', 'Broadway between Van Cortlandt Park South and West 242nd Street (next to the stadium), Bronx, NY', 40.8853, -73.8910),
    ('X188', 'Wakefield Playground', 'Carpenter Ave. & E 239 St., Bronx, NY', 40.9018, -73.8543),
    -- Brooklyn
    ('B057', 'Marine Park', 'Fillmore Ave. & Stuart St., Brooklyn, NY', 40.6079, -73.935),
    ('B253', 'Albert J. Parham Playground', 'Franklin Ave. between Willoughby and DeKalb Aves., Brooklyn, NY', 40.6905, -73.9709),
    ('B193', 'Alex Hamilton-Metz Memorial Field', 'Albany, East New York and Lefferts Aves., Brooklyn, NY', 40.6626, -73.9405),
    ('B001', 'American Playground', 'Noble, Franklin & Milton Sts., Brooklyn, NY', 40.7290, -73.9578),
    ('B286', 'Bartlett Playground', 'Bartlett St. & Throop Ave., Brooklyn, NY', 40.7012, -73.9460),
    ('B100', 'Bealin Square & Seth Low Playground', 'Ave. P., Bay Pkwy. and W 12 St., Brooklyn, NY', 40.6079, -73.9859),
    ('B017', 'Bushwick Playground', 'Knickerbocker Avenue & Putnam Avenue, Brooklyn, NY', 40.6957, -73.9118),
    ('B018', 'Canarsie Park', 'Paedergat Basin and Seaview Ave., Brooklyn, NY', 40.6308, -73.8933),
    ('B215', 'Decatur Playground', 'Decatur and MacDonough Sts., between Sumner and Lewis Aves., Brooklyn, NY', 40.6815, -73.9369),
    ('B325', 'Fish Playground', 'Saratoga Ave. between Herkimer and Fulton Sts., Brooklyn, NY', 40.6781, -73.9147),
    ('B301', 'Greene Playground/PS 11 Playground', 'Greene Ave. between Waverly and Washington Aves., Brooklyn, NY', 40.6865, -73.9661),
    ('B309', 'Louis H. Pink Houses Playground', 'Stanley Ave. & Eldert Lane, Brooklyn, NY', 40.6663, -73.8630),
    ('B098', 'Martin Luther Playground', '55 to 56 Sts., 2 Ave., Brooklyn, NY', 40.6461, -74.0197),
    ('B268', 'Nautilus Playground', 'Public Beach, West 29 and West 32 street, Brooklyn, NY', 40.5717, -73.9968),
    ('B250', 'Nostrand Playground', 'Nostrand & Foster Aves., Brooklyn, NY', 40.6383, -73.9469),
    ('B343', 'Osborn Playground', 'Linden Blvd., Osborne St. and Thatford Ave., Brooklyn, NY', 40.6559, -73.9059),
    ('B150', 'Paul W. Kolbert Playground', 'Ave. L and E 17 to E 18 Sts., Brooklyn, NY', 40.6198, -73.9581),
    ('B126', 'Red Hook Recreation Area', 'Lorraine, Clinton and Henry Sts., Brooklyn, NY', 40.6738, -74.0039),
    ('B106A', 'Scarangella Park', 'Ave. V, Stillwell Ave., Ave. U and W 13 St., Brooklyn, NY', 40.5947, -73.9843),
    ('B311', 'Ten Eyck Playground/PS 196 Playground', 'Bushwick Ave., Scholes St. and Messerole St., Brooklyn, NY', 40.7090, -73.9390),
    ('B275', 'William Grady HS Playground', 'Shore Pkwy., Brighton 3 St. and 4 Rd., Brooklyn, NY', 40.5825, -73.9647),
    -- Manhattan
    ('M071', 'Riverside Park', 'W. 76 St. & Riverside Drive, Manhattan, NY', 40.7832, -73.985),
    ('M193', 'Abraham Lincoln Playground', '135 St. & Madison Ave., Manhattan, NY', 40.8122, -73.9376),
    ('M238', 'Bloomingdale Playground', 'W. 104 St. & Amsterdam Ave., Manhattan, NY', 40.7990, -73.9660),
    ('M200', 'Booker T. Washington Playground', 'W. 108 St. & Columbus Ave., Manhattan, NY', 40.8011, -73.9641),
    ('M010', 'Central Park', 'North Meadow (mid-park at 97th Street), Manhattan, NY', 40.7911, -73.9598),
    ('M155', 'Courtney Callender Playground', '130 to 131 Sts. and 5th Ave., Manhattan, NY', 40.8099, -73.9400),
    ('M160', 'Fred Samuels Playground', '139 to 140 Sts. and Lenox Ave., Manhattan, NY', 40.8173, -73.9392),
    ('M220', 'Frederick Douglass Playground', 'W. 100 to 102 Sts. and Amsterdam Ave., Manhattan, NY', 40.7969, -73.9679),
    ('M041', 'Hamilton Place', 'W. 140 St. & Hamilton Pl., Manhattan, NY', 40.8229, -73.9515),
    ('M229', 'Happy Warrior Playground', 'W. 98 Sts. & Amsterdam Ave., Manhattan, NY', 40.7956, -73.9683),
    ('M217', 'Howard Bennett Playground', '135 St. & Lenox Terrace, Manhattan, NY', 40.8135, -73.9387),
    ('M223', 'Jacob Schiff Playground', 'W. 136 St. & Amsterdam Ave., Manhattan, NY', 40.8203, -73.9524),
    ('M111', 'James Weldon Playground / PS 57', 'E. 115 St. & Lexington Ave., Manhattan, NY', 40.7973, -73.9419),
    ('M058', 'Marcus Garvey Park', 'E. 120 to 124 Sts. and Madison Ave., Manhattan, NY', 40.8033, -73.9431),
    ('M204', 'Moore Playground / PS 133', 'E. 131 St. & Madison Ave., Manhattan, NY', 40.8095, -73.9386),
    ('M056', 'Morningside Park', 'W. 113 St. & Morningside, Manhattan, NY', 40.8031, -73.9580),
    ('M205', 'PS 125 Playground', 'Morningside Ave. and W. 123 to 124 Sts., Manhattan, NY', 40.8110, -73.9560),
    ('M244', 'Sol Bloom Playground', 'W. 70 St. between Central Park West and Columbus Ave., Manhattan, NY', 40.7896, -73.9685),
    ('M077', 'St. Nicholas Park', 'W. 141 St. & St. Nicholas Ave., Manhattan, NY', 40.8160, -73.9489),
    ('M148', 'White Playground', 'E. 105 St. & Lexington Ave., Manhattan, NY', 40.7919, -73.9459),
    ('M110', 'William McCray Playground', '138 St. between Lenox and 5 Ave., Manhattan, NY', 40.8157, -73.9380),
    -- Queens
    ('Q099', 'Flushing Meadows Corona Park', '62nd Drive & Grand Central Parkway Extension, Queens, NY', 40.7375, -73.8464),
    ('Q006', 'Bowne Park', '32 Ave., 29 Ave. and 155 to 159 Sts., Queens, NY', 40.7703, -73.8058),
    ('Q379', 'Briarwood Playground', '148 St. & 85 Ave., Queens, NY', 40.7100, -73.8113),
    ('Q460', 'Broad Channel', 'Cross Bay Blvd. & E 16 Rd., Queens, NY', 40.6012, -73.8197),
    ('Q390', 'Clintonville Playground/JHS 194', 'Clintonville St. between 17 Ave. and 17 Rd., Queens, NY', 40.7830, -73.8074),
    ('Q344', 'Emerald Playground/PS 200', '71 Ave. & 164 St., Queens, NY', 40.7314, -73.8059),
    ('Q337', 'Fitzgerald Playground', 'Atlantic Ave. & 94 Ave., Queens, NY', 40.6901, -73.8399),
    ('Q085', 'Gorman Park', '30 Ave. btwn. 84 & 85 Sts., Queens, NY', 40.7623, -73.8842),
    ('Q122', 'Junction Playground', '96 St., 34 Ave. & Junction Blvd., Queens, NY', 40.7545, -73.8720),
    ('Q102', 'Juniper North Playground', '80 St. & Juniper Blvd. North, Queens, NY', 40.7209, -73.8771),
    ('Q044', 'L/CPL Thomas P. Noonan Jr. Playground', '47 Ave., Greenpoint Ave. bet. 42 St. and 43 St., Queens, NY', 40.7412, -73.9226),
    ('Q009', 'MacNeil Park', 'Poppenhusen Ave. and 119 St., Queens, NY', 40.7934, -73.8516),
    ('Q364', 'Marie Curie Park', '211 St. & 47 Ave., Queens, NY', 40.7570, -73.7712),
    ('Q092', 'P.O. Edward Byrne Park', 'North Conduit Ave., 134 to 135 Sts. and 135 Ave., Queens, NY', 40.6673, -73.8076),
    ('Q118', 'P.O. Nicholas DeMutis Park', 'Liberty Ave. and 101 to 102 Sts., Queens, NY', 40.6818, -73.8392),
    ('Q357B', 'Real Good Park', 'Long Island Expressway, 99 St. & 62 Ave., Queens, NY', 40.7359, -73.8568),
    ('Q422', 'Seaside Playground', 'Rockaway Beach Blvd. & B109-110 Sts., Queens, NY', 40.5809, -73.8308),
    ('Q021C', 'Seven Gables Playground', '210 St. & Oceania St., Queens, NY', 40.7441, -73.7664),
    ('Q031', 'Windmuller Park', '52 St., Woodside Ave. bet. 39 Rd. and 39 Dr., Queens, NY', 40.7476, -73.9114),
    ('Q332', 'Woodtree Playground', '20th Avenue Between 37th & 38th Sts., Queens, NY', 40.7772, -73.9031),
    ('Q425', 'Yellowstone Municipal Park', 'Yellowstone Blvd. between 68 Ave. & 68 Rd., Queens, NY', 40.7264, -73.8478),
    -- Staten Island
    ('R031', 'Wolfe''s Pond Park', 'Cornelia Ave., off of Hylan Blvd., Staten Island, NY', 40.5194, -74.1868),
    ('R033', 'Abraham Levy Memorial Park', 'Jewett & Castleton Ave., Staten Island, NY', 40.6340, -74.1287),
    ('R034', 'Austin J McDonald Playground', 'Forest & Myrtle Aves., Staten Island, NY', 40.6297, -74.1151),
    ('R106', 'Bloomingdale Park', 'Richmond Pkwy., West Shore Expw., Lenevar Ave., Ramona Ave., Staten Island, NY', 40.5351, -74.2102),
    ('R072', 'Clawson Playground (PS 50)', 'Adelaide Ave. & Clawson Rd., Staten Island, NY', 40.5603, -74.1239),
    ('R005', 'Clove Lakes Park', 'Slosson Ave, Victory Blvd. and Clove Rd., Staten Island, NY', 40.6160, -74.1054),
    ('R087', 'Dongan Playground (PS 52)', 'Mason, Buel & Dongan Hill Aves., Staten Island, NY', 40.5826, -74.0890),
    ('R008', 'Faber Park', 'Adjacent to the waterfront promenade, Staten Island, NY', 40.6416, -74.1354),
    ('R046', 'FDR Boardwalk & Beach', 'Miller Field & Greely Ave., Staten Island, NY', 40.5687, -74.0912),
    ('R026', 'Gerard P Dugan Playground', 'Mill Rd., Weed Ave., and Tysens Lane, Staten Island, NY', 40.5608, -74.1102),
    ('R071', 'Great Kills Park (PS 8)', 'Hillcrest Ave. & Highmount Rd., Staten Island, NY', 40.5471, -74.1518),
    ('R076', 'Markham Playground', 'Willowbrook Pkwy., Forest Ave. and Houston St., Staten Island, NY', 40.6237, -74.1456),
    ('R025', 'Michael J Mahoney Memorial Playground.', 'Beechwood Ave., Crescent St. and Cleveland St., Staten Island, NY', 40.6431, -74.0860),
    ('R038A', 'Midland Field (JHS 2)', 'Midland, Mason, and Bedford Aves., Staten Island, NY', 40.5770, -74.0995),
    ('R063', 'Old Town Playground', 'Parkinson Ave. & Kramer St., Staten Island, NY', 40.5954, -74.0814),
    ('R053', 'Park', 'Richmond Pkwy & Vernon Blvd., Staten Island, NY', 40.5330, -74.2021),
    ('R061', 'PS 14 & Stapleton Houses Plgd.', 'Tompkins Ave, Broad, and Hill Sts., Staten Island, NY', 40.6229, -74.0796),
    ('R015', 'Randolph Walker Park', 'Delafield Pl, Bard and Davis Aves., Staten Island, NY', 40.6431, -74.1103),
    ('R045', 'Schmul Park', 'Wild Ave & Pearson St., Staten Island, NY', 40.5899, -74.1880),
    ('R069', 'Terrace/PS 35 Playground', 'Foote Ave., Howard Ave., and Martha St., Staten Island, NY', 40.6136, -74.0986),
    ('R068', 'The Big Park', 'Grandview Ave. & Continental Pl., Staten Island, NY', 40.6312, -74.1651),
    -- Tennis centers
    -- https://www.sportimeny.com/nyc/contact
    ('club-sportime-randalls-island', 'SPORTIME Randall''s Island / JMTA New York City',
     '1 Randall''s Island, New York, NY 10035', 40.79290, -73.91925),
    -- https://advantagetennisclubs.com/locations/roosevelt-island-racquet-club/
    ('club-roosevelt-island', 'Roosevelt Island Racquet Club - Advantage Tennis Clubs',
     '281 Main St, Roosevelt Island, NY 10044', 40.75680, -73.95452),
    -- https://www.ntc.usta.com/about/transportation-directions
    ('club-usta-national-tennis-center', 'USTA Billie Jean King National Tennis Center',
     'Flushing Meadows-Corona Park, Flushing, NY 11368', 40.75119, -73.84297);

CREATE TEMP TABLE nyc_seed_offerings (
    property_id text NOT NULL REFERENCES nyc_seed_venues (property_id),
    sport_name text NOT NULL,
    has_lighting boolean,
    is_indoor boolean NOT NULL,
    price numeric(12, 2) NOT NULL DEFAULT 0,
    PRIMARY KEY (property_id, sport_name)
) ON COMMIT DROP;

-- A sport matches a facility's primary use or sport flag. The seed also
-- includes facilities that the tennis directory, pool directory, and park pages list.
-- Lighting is NULL if the records give different values or no lighting data.
-- Swimming includes larger pools for general use. When both indoor and
-- outdoor pools are listed, the row represents outdoor swimming.
INSERT INTO nyc_seed_offerings (property_id, sport_name, has_lighting, is_indoor)
VALUES
    -- American Football
    ('X034', 'American Football', FALSE, FALSE),
    ('X092', 'American Football', FALSE, FALSE),
    ('B057', 'American Football', FALSE, FALSE),
    ('B193', 'American Football', FALSE, FALSE),
    ('B100', 'American Football', FALSE, FALSE),
    ('B017', 'American Football', FALSE, FALSE),
    ('B018', 'American Football', FALSE, FALSE),
    ('B325', 'American Football', FALSE, FALSE),
    ('B301', 'American Football', FALSE, FALSE),
    ('B309', 'American Football', FALSE, FALSE),
    ('B343', 'American Football', FALSE, FALSE),
    ('B150', 'American Football', FALSE, FALSE),
    ('B126', 'American Football', FALSE, FALSE),
    ('B106A', 'American Football', FALSE, FALSE),
    ('B275', 'American Football', FALSE, FALSE),
    ('M238', 'American Football', FALSE, FALSE),
    ('M200', 'American Football', FALSE, FALSE),
    ('M220', 'American Football', FALSE, FALSE),
    ('M223', 'American Football', FALSE, FALSE),
    ('Q102', 'American Football', FALSE, FALSE),
    ('R106', 'American Football', FALSE, FALSE),
    ('R046', 'American Football', FALSE, FALSE),
    ('R076', 'American Football', FALSE, FALSE),
    ('R025', 'American Football', FALSE, FALSE),
    ('R038A', 'American Football', FALSE, FALSE),
    ('R053', 'American Football', FALSE, FALSE),

    -- Baseball
    ('X010', 'Baseball', FALSE, FALSE),
    ('X108', 'Baseball', FALSE, FALSE),
    ('X008', 'Baseball', TRUE, FALSE),
    ('X080', 'Baseball', FALSE, FALSE),
    ('X034', 'Baseball', FALSE, FALSE),
    ('X092', 'Baseball', FALSE, FALSE),
    ('B057', 'Baseball', FALSE, FALSE),
    ('B193', 'Baseball', FALSE, FALSE),
    ('B017', 'Baseball', FALSE, FALSE),
    ('B018', 'Baseball', FALSE, FALSE),
    ('B126', 'Baseball', NULL, FALSE),
    ('B106A', 'Baseball', FALSE, FALSE),
    ('B275', 'Baseball', FALSE, FALSE),
    ('M071', 'Baseball', FALSE, FALSE),
    ('M200', 'Baseball', FALSE, FALSE),
    ('M010', 'Baseball', FALSE, FALSE),
    ('M220', 'Baseball', FALSE, FALSE),
    ('M229', 'Baseball', FALSE, FALSE),
    ('M223', 'Baseball', FALSE, FALSE),
    ('M058', 'Baseball', FALSE, FALSE),
    ('M056', 'Baseball', FALSE, FALSE),
    ('M244', 'Baseball', FALSE, FALSE),
    ('Q099', 'Baseball', FALSE, FALSE),
    ('Q102', 'Baseball', FALSE, FALSE),
    ('Q009', 'Baseball', FALSE, FALSE),
    ('Q092', 'Baseball', FALSE, FALSE),
    ('R106', 'Baseball', FALSE, FALSE),
    ('R005', 'Baseball', FALSE, FALSE),
    ('R046', 'Baseball', FALSE, FALSE),
    ('R026', 'Baseball', FALSE, FALSE),
    ('R038A', 'Baseball', FALSE, FALSE),
    ('R063', 'Baseball', FALSE, FALSE),
    ('R015', 'Baseball', FALSE, FALSE),
    ('R045', 'Baseball', FALSE, FALSE),

    -- Basketball
    ('X010', 'Basketball', FALSE, FALSE),
    ('X219', 'Basketball', FALSE, FALSE),
    ('X108', 'Basketball', FALSE, FALSE),
    ('X194', 'Basketball', FALSE, FALSE),
    ('X111', 'Basketball', FALSE, FALSE),
    ('X008', 'Basketball', FALSE, FALSE),
    ('X013', 'Basketball', FALSE, FALSE),
    ('X247', 'Basketball', FALSE, FALSE),
    ('X161', 'Basketball', FALSE, FALSE),
    ('X080', 'Basketball', FALSE, FALSE),
    ('X228', 'Basketball', FALSE, FALSE),
    ('X182', 'Basketball', FALSE, FALSE),
    ('X168', 'Basketball', FALSE, FALSE),
    ('X151', 'Basketball', FALSE, FALSE),
    ('X177', 'Basketball', FALSE, FALSE),
    ('X162', 'Basketball', FALSE, FALSE),
    ('X034', 'Basketball', FALSE, FALSE),
    ('X158', 'Basketball', FALSE, FALSE),
    ('X221', 'Basketball', FALSE, FALSE),
    ('X092', 'Basketball', FALSE, FALSE),
    ('X188', 'Basketball', FALSE, FALSE),
    ('B057', 'Basketball', FALSE, FALSE),
    ('B253', 'Basketball', FALSE, FALSE),
    ('B193', 'Basketball', FALSE, FALSE),
    ('B001', 'Basketball', FALSE, FALSE),
    ('B286', 'Basketball', FALSE, FALSE),
    ('B100', 'Basketball', FALSE, FALSE),
    ('B017', 'Basketball', FALSE, FALSE),
    ('B018', 'Basketball', FALSE, FALSE),
    ('B215', 'Basketball', FALSE, FALSE),
    ('B325', 'Basketball', FALSE, FALSE),
    ('B301', 'Basketball', FALSE, FALSE),
    ('B309', 'Basketball', FALSE, FALSE),
    ('B098', 'Basketball', FALSE, FALSE),
    ('B268', 'Basketball', FALSE, FALSE),
    ('B250', 'Basketball', NULL, FALSE),
    ('B343', 'Basketball', FALSE, FALSE),
    ('B150', 'Basketball', FALSE, FALSE),
    ('B126', 'Basketball', NULL, FALSE),
    ('B106A', 'Basketball', FALSE, FALSE),
    ('B311', 'Basketball', FALSE, FALSE),
    ('B275', 'Basketball', FALSE, FALSE),
    ('M071', 'Basketball', FALSE, FALSE),
    ('M193', 'Basketball', TRUE, FALSE),
    ('M238', 'Basketball', FALSE, FALSE),
    ('M200', 'Basketball', FALSE, FALSE),
    ('M010', 'Basketball', FALSE, FALSE),
    ('M155', 'Basketball', FALSE, FALSE),
    ('M160', 'Basketball', FALSE, FALSE),
    ('M220', 'Basketball', FALSE, FALSE),
    ('M041', 'Basketball', FALSE, FALSE),
    ('M229', 'Basketball', FALSE, FALSE),
    ('M217', 'Basketball', FALSE, FALSE),
    ('M223', 'Basketball', NULL, FALSE),
    ('M111', 'Basketball', FALSE, FALSE),
    ('M058', 'Basketball', FALSE, FALSE),
    ('M204', 'Basketball', FALSE, FALSE),
    ('M056', 'Basketball', FALSE, FALSE),
    ('M205', 'Basketball', FALSE, FALSE),
    ('M244', 'Basketball', FALSE, FALSE),
    ('M077', 'Basketball', FALSE, FALSE),
    ('M148', 'Basketball', FALSE, FALSE),
    ('M110', 'Basketball', FALSE, FALSE),
    ('Q099', 'Basketball', FALSE, FALSE),
    ('Q006', 'Basketball', FALSE, FALSE),
    ('Q379', 'Basketball', FALSE, FALSE),
    ('Q460', 'Basketball', FALSE, FALSE),
    ('Q390', 'Basketball', NULL, FALSE),
    ('Q344', 'Basketball', FALSE, FALSE),
    ('Q337', 'Basketball', FALSE, FALSE),
    ('Q085', 'Basketball', FALSE, FALSE),
    ('Q122', 'Basketball', FALSE, FALSE),
    ('Q102', 'Basketball', FALSE, FALSE),
    ('Q044', 'Basketball', FALSE, FALSE),
    ('Q009', 'Basketball', FALSE, FALSE),
    ('Q364', 'Basketball', FALSE, FALSE),
    ('Q092', 'Basketball', FALSE, FALSE),
    ('Q118', 'Basketball', FALSE, FALSE),
    ('Q357B', 'Basketball', FALSE, FALSE),
    ('Q422', 'Basketball', FALSE, FALSE),
    ('Q021C', 'Basketball', FALSE, FALSE),
    ('Q031', 'Basketball', FALSE, FALSE),
    ('Q332', 'Basketball', NULL, FALSE),
    ('Q425', 'Basketball', FALSE, FALSE),
    ('R031', 'Basketball', FALSE, FALSE),
    ('R033', 'Basketball', FALSE, FALSE),
    ('R034', 'Basketball', FALSE, FALSE),
    ('R106', 'Basketball', FALSE, FALSE),
    ('R072', 'Basketball', FALSE, FALSE),
    ('R005', 'Basketball', FALSE, FALSE),
    ('R087', 'Basketball', FALSE, FALSE),
    ('R008', 'Basketball', TRUE, FALSE),
    ('R046', 'Basketball', FALSE, FALSE),
    ('R026', 'Basketball', FALSE, FALSE),
    ('R071', 'Basketball', FALSE, FALSE),
    ('R076', 'Basketball', FALSE, FALSE),
    ('R025', 'Basketball', FALSE, FALSE),
    ('R038A', 'Basketball', FALSE, FALSE),
    ('R063', 'Basketball', FALSE, FALSE),
    ('R053', 'Basketball', FALSE, FALSE),
    ('R061', 'Basketball', FALSE, FALSE),
    ('R015', 'Basketball', FALSE, FALSE),
    ('R045', 'Basketball', FALSE, FALSE),
    ('R069', 'Basketball', FALSE, FALSE),
    ('R068', 'Basketball', FALSE, FALSE),

    -- Bocce
    ('X092', 'Bocce', FALSE, FALSE),
    ('B057', 'Bocce', TRUE, FALSE),
    ('Q006', 'Bocce', FALSE, FALSE),
    ('Q102', 'Bocce', FALSE, FALSE),
    ('R106', 'Bocce', FALSE, FALSE),
    ('R046', 'Bocce', FALSE, FALSE),
    ('R076', 'Bocce', FALSE, FALSE),

    -- Cricket
    ('X092', 'Cricket', FALSE, FALSE),
    ('B057', 'Cricket', FALSE, FALSE),
    ('B193', 'Cricket', FALSE, FALSE),
    ('B018', 'Cricket', FALSE, FALSE),
    ('Q099', 'Cricket', FALSE, FALSE),
    ('Q092', 'Cricket', FALSE, FALSE),
    ('R015', 'Cricket', FALSE, FALSE),

    -- Flag Football
    ('X034', 'Flag Football', FALSE, FALSE),
    ('X092', 'Flag Football', FALSE, FALSE),
    ('B057', 'Flag Football', FALSE, FALSE),
    ('B193', 'Flag Football', FALSE, FALSE),
    ('B100', 'Flag Football', FALSE, FALSE),
    ('B017', 'Flag Football', FALSE, FALSE),
    ('B018', 'Flag Football', FALSE, FALSE),
    ('B325', 'Flag Football', FALSE, FALSE),
    ('B301', 'Flag Football', FALSE, FALSE),
    ('B309', 'Flag Football', FALSE, FALSE),
    ('B343', 'Flag Football', FALSE, FALSE),
    ('B150', 'Flag Football', FALSE, FALSE),
    ('B126', 'Flag Football', FALSE, FALSE),
    ('B106A', 'Flag Football', FALSE, FALSE),
    ('R106', 'Flag Football', FALSE, FALSE),
    ('R046', 'Flag Football', FALSE, FALSE),
    ('R076', 'Flag Football', FALSE, FALSE),
    ('R025', 'Flag Football', FALSE, FALSE),
    ('R053', 'Flag Football', FALSE, FALSE),

    -- Frisbee
    ('B057', 'Frisbee', FALSE, FALSE),
    ('B193', 'Frisbee', FALSE, FALSE),
    ('B100', 'Frisbee', FALSE, FALSE),
    ('B017', 'Frisbee', FALSE, FALSE),
    ('B018', 'Frisbee', FALSE, FALSE),
    ('B325', 'Frisbee', FALSE, FALSE),
    ('B301', 'Frisbee', FALSE, FALSE),
    ('B309', 'Frisbee', FALSE, FALSE),
    ('B343', 'Frisbee', FALSE, FALSE),
    ('B150', 'Frisbee', FALSE, FALSE),
    ('B126', 'Frisbee', FALSE, FALSE),
    ('B106A', 'Frisbee', FALSE, FALSE),
    ('M200', 'Frisbee', FALSE, FALSE),
    ('M223', 'Frisbee', FALSE, FALSE),
    ('R046', 'Frisbee', FALSE, FALSE),
    ('R025', 'Frisbee', FALSE, FALSE),

    -- Golf
    ('X092', 'Golf', NULL, FALSE),
    ('Q099', 'Golf', NULL, FALSE),

    -- Handball
    ('X010', 'Handball', FALSE, FALSE),
    ('X219', 'Handball', FALSE, FALSE),
    ('X108', 'Handball', FALSE, FALSE),
    ('X194', 'Handball', FALSE, FALSE),
    ('X008', 'Handball', NULL, FALSE),
    ('X247', 'Handball', FALSE, FALSE),
    ('X161', 'Handball', FALSE, FALSE),
    ('X080', 'Handball', FALSE, FALSE),
    ('X182', 'Handball', FALSE, FALSE),
    ('X168', 'Handball', FALSE, FALSE),
    ('X151', 'Handball', FALSE, FALSE),
    ('X177', 'Handball', FALSE, FALSE),
    ('X162', 'Handball', FALSE, FALSE),
    ('X158', 'Handball', FALSE, FALSE),
    ('X221', 'Handball', FALSE, FALSE),
    ('X092', 'Handball', FALSE, FALSE),
    ('B057', 'Handball', FALSE, FALSE),
    ('B253', 'Handball', FALSE, FALSE),
    ('B193', 'Handball', FALSE, FALSE),
    ('B001', 'Handball', FALSE, FALSE),
    ('B286', 'Handball', FALSE, FALSE),
    ('B100', 'Handball', FALSE, FALSE),
    ('B017', 'Handball', FALSE, FALSE),
    ('B325', 'Handball', FALSE, FALSE),
    ('B301', 'Handball', FALSE, FALSE),
    ('B309', 'Handball', FALSE, FALSE),
    ('B098', 'Handball', FALSE, FALSE),
    ('B268', 'Handball', FALSE, FALSE),
    ('B250', 'Handball', FALSE, FALSE),
    ('B343', 'Handball', FALSE, FALSE),
    ('B150', 'Handball', FALSE, FALSE),
    ('B126', 'Handball', FALSE, FALSE),
    ('B311', 'Handball', FALSE, FALSE),
    ('B275', 'Handball', FALSE, FALSE),
    ('M071', 'Handball', FALSE, FALSE),
    ('M200', 'Handball', FALSE, FALSE),
    ('M010', 'Handball', FALSE, FALSE),
    ('M155', 'Handball', FALSE, FALSE),
    ('M220', 'Handball', FALSE, FALSE),
    ('M041', 'Handball', FALSE, FALSE),
    ('M217', 'Handball', FALSE, FALSE),
    ('M223', 'Handball', FALSE, FALSE),
    ('M056', 'Handball', FALSE, FALSE),
    ('M205', 'Handball', FALSE, FALSE),
    ('M244', 'Handball', FALSE, FALSE),
    ('M077', 'Handball', FALSE, FALSE),
    ('M148', 'Handball', FALSE, FALSE),
    ('Q099', 'Handball', FALSE, FALSE),
    ('Q379', 'Handball', NULL, FALSE),
    ('Q460', 'Handball', NULL, FALSE),
    ('Q390', 'Handball', FALSE, FALSE),
    ('Q344', 'Handball', FALSE, FALSE),
    ('Q337', 'Handball', FALSE, FALSE),
    ('Q085', 'Handball', FALSE, FALSE),
    ('Q122', 'Handball', FALSE, FALSE),
    ('Q102', 'Handball', FALSE, FALSE),
    ('Q044', 'Handball', FALSE, FALSE),
    ('Q009', 'Handball', FALSE, FALSE),
    ('Q364', 'Handball', FALSE, FALSE),
    ('Q092', 'Handball', FALSE, FALSE),
    ('Q118', 'Handball', FALSE, FALSE),
    ('Q422', 'Handball', FALSE, FALSE),
    ('Q021C', 'Handball', FALSE, FALSE),
    ('Q031', 'Handball', FALSE, FALSE),
    ('Q332', 'Handball', FALSE, FALSE),
    ('R087', 'Handball', FALSE, FALSE),
    ('R046', 'Handball', FALSE, FALSE),
    ('R026', 'Handball', FALSE, FALSE),
    ('R076', 'Handball', FALSE, FALSE),
    ('R025', 'Handball', FALSE, FALSE),
    ('R038A', 'Handball', FALSE, FALSE),
    ('R063', 'Handball', FALSE, FALSE),
    ('R061', 'Handball', FALSE, FALSE),
    ('R045', 'Handball', FALSE, FALSE),
    ('R069', 'Handball', FALSE, FALSE),
    ('R068', 'Handball', FALSE, FALSE),

    -- Ice Hockey
    ('Q099', 'Ice Hockey', NULL, TRUE),

    -- Ice Skating
    ('M010', 'Ice Skating', NULL, FALSE),
    ('Q099', 'Ice Skating', NULL, TRUE),
    ('R005', 'Ice Skating', NULL, FALSE),

    -- Kickball
    ('B057', 'Kickball', FALSE, FALSE),
    ('B193', 'Kickball', FALSE, FALSE),
    ('B017', 'Kickball', FALSE, FALSE),
    ('B018', 'Kickball', FALSE, FALSE),
    ('B301', 'Kickball', FALSE, FALSE),
    ('B343', 'Kickball', FALSE, FALSE),
    ('B126', 'Kickball', FALSE, FALSE),
    ('M071', 'Kickball', FALSE, FALSE),
    ('M200', 'Kickball', FALSE, FALSE),
    ('M010', 'Kickball', FALSE, FALSE),
    ('M220', 'Kickball', FALSE, FALSE),
    ('M223', 'Kickball', FALSE, FALSE),
    ('R038A', 'Kickball', FALSE, FALSE),

    -- Lacrosse
    ('X092', 'Lacrosse', FALSE, FALSE),
    ('B057', 'Lacrosse', FALSE, FALSE),
    ('B193', 'Lacrosse', FALSE, FALSE),
    ('B017', 'Lacrosse', FALSE, FALSE),
    ('B018', 'Lacrosse', FALSE, FALSE),
    ('B126', 'Lacrosse', FALSE, FALSE),
    ('B106A', 'Lacrosse', FALSE, FALSE),
    ('M223', 'Lacrosse', FALSE, FALSE),
    ('R046', 'Lacrosse', FALSE, FALSE),
    ('R025', 'Lacrosse', FALSE, FALSE),

    -- Pickleball
    ('X010', 'Pickleball', NULL, FALSE),
    ('X092', 'Pickleball', FALSE, FALSE),
    ('B057', 'Pickleball', FALSE, FALSE),
    ('M010', 'Pickleball', NULL, FALSE),

    -- Roller Hockey
    ('B057', 'Roller Hockey', FALSE, FALSE),
    ('B301', 'Roller Hockey', FALSE, FALSE),
    ('B309', 'Roller Hockey', FALSE, FALSE),
    ('B343', 'Roller Hockey', FALSE, FALSE),
    ('M071', 'Roller Hockey', NULL, FALSE),
    ('M056', 'Roller Hockey', FALSE, FALSE),
    ('Q102', 'Roller Hockey', FALSE, FALSE),
    ('R031', 'Roller Hockey', FALSE, FALSE),

    -- Rugby
    ('X092', 'Rugby', FALSE, FALSE),
    ('B057', 'Rugby', FALSE, FALSE),
    ('B193', 'Rugby', FALSE, FALSE),
    ('B100', 'Rugby', FALSE, FALSE),
    ('B017', 'Rugby', FALSE, FALSE),
    ('B018', 'Rugby', FALSE, FALSE),
    ('B126', 'Rugby', FALSE, FALSE),
    ('B106A', 'Rugby', FALSE, FALSE),
    ('M223', 'Rugby', FALSE, FALSE),
    ('R046', 'Rugby', FALSE, FALSE),

    -- Skateboarding
    ('X092', 'Skateboarding', NULL, FALSE),
    ('M071', 'Skateboarding', NULL, FALSE),
    ('Q099', 'Skateboarding', NULL, FALSE),
    ('R008', 'Skateboarding', NULL, FALSE),

    -- Soccer
    ('X010', 'Soccer', NULL, FALSE),
    ('X151', 'Soccer', FALSE, FALSE),
    ('X034', 'Soccer', FALSE, FALSE),
    ('X092', 'Soccer', FALSE, FALSE),
    ('B057', 'Soccer', FALSE, FALSE),
    ('B193', 'Soccer', FALSE, FALSE),
    ('B100', 'Soccer', FALSE, FALSE),
    ('B017', 'Soccer', FALSE, FALSE),
    ('B018', 'Soccer', FALSE, FALSE),
    ('B325', 'Soccer', FALSE, FALSE),
    ('B301', 'Soccer', FALSE, FALSE),
    ('B309', 'Soccer', FALSE, FALSE),
    ('B343', 'Soccer', FALSE, FALSE),
    ('B150', 'Soccer', FALSE, FALSE),
    ('B126', 'Soccer', FALSE, FALSE),
    ('B106A', 'Soccer', FALSE, FALSE),
    ('M071', 'Soccer', FALSE, FALSE),
    ('M238', 'Soccer', FALSE, FALSE),
    ('M200', 'Soccer', FALSE, FALSE),
    ('M010', 'Soccer', FALSE, FALSE),
    ('M220', 'Soccer', FALSE, FALSE),
    ('M223', 'Soccer', FALSE, FALSE),
    ('Q099', 'Soccer', FALSE, FALSE),
    ('Q102', 'Soccer', FALSE, FALSE),
    ('Q092', 'Soccer', FALSE, FALSE),
    ('R106', 'Soccer', FALSE, FALSE),
    ('R046', 'Soccer', FALSE, FALSE),
    ('R076', 'Soccer', FALSE, FALSE),
    ('R025', 'Soccer', FALSE, FALSE),
    ('R038A', 'Soccer', FALSE, FALSE),
    ('R053', 'Soccer', FALSE, FALSE),

    -- Softball
    ('X010', 'Softball', FALSE, FALSE),
    ('X219', 'Softball', FALSE, FALSE),
    ('X008', 'Softball', TRUE, FALSE),
    ('X080', 'Softball', FALSE, FALSE),
    ('X151', 'Softball', FALSE, FALSE),
    ('X177', 'Softball', FALSE, FALSE),
    ('X221', 'Softball', FALSE, FALSE),
    ('X092', 'Softball', FALSE, FALSE),
    ('B057', 'Softball', FALSE, FALSE),
    ('B193', 'Softball', FALSE, FALSE),
    ('B017', 'Softball', FALSE, FALSE),
    ('B018', 'Softball', FALSE, FALSE),
    ('B309', 'Softball', FALSE, FALSE),
    ('B343', 'Softball', FALSE, FALSE),
    ('B126', 'Softball', NULL, FALSE),
    ('B106A', 'Softball', FALSE, FALSE),
    ('B275', 'Softball', FALSE, FALSE),
    ('M071', 'Softball', FALSE, FALSE),
    ('M200', 'Softball', FALSE, FALSE),
    ('M010', 'Softball', FALSE, FALSE),
    ('M220', 'Softball', FALSE, FALSE),
    ('M229', 'Softball', FALSE, FALSE),
    ('M223', 'Softball', FALSE, FALSE),
    ('M058', 'Softball', FALSE, FALSE),
    ('M204', 'Softball', FALSE, FALSE),
    ('M056', 'Softball', FALSE, FALSE),
    ('M244', 'Softball', FALSE, FALSE),
    ('Q099', 'Softball', FALSE, FALSE),
    ('Q344', 'Softball', FALSE, FALSE),
    ('Q102', 'Softball', FALSE, FALSE),
    ('Q044', 'Softball', FALSE, FALSE),
    ('Q009', 'Softball', FALSE, FALSE),
    ('Q364', 'Softball', FALSE, FALSE),
    ('Q092', 'Softball', FALSE, FALSE),
    ('R106', 'Softball', FALSE, FALSE),
    ('R072', 'Softball', FALSE, FALSE),
    ('R005', 'Softball', FALSE, FALSE),
    ('R046', 'Softball', FALSE, FALSE),
    ('R038A', 'Softball', FALSE, FALSE),
    ('R063', 'Softball', FALSE, FALSE),
    ('R015', 'Softball', FALSE, FALSE),
    ('R045', 'Softball', FALSE, FALSE),

    -- Swimming
    ('X010', 'Swimming', NULL, FALSE),
    ('X008', 'Swimming', NULL, FALSE),
    ('X034', 'Swimming', NULL, FALSE),
    ('X092', 'Swimming', NULL, FALSE),
    ('B250', 'Swimming', NULL, TRUE),
    ('B126', 'Swimming', NULL, FALSE),
    ('M010', 'Swimming', NULL, FALSE),
    ('M058', 'Swimming', NULL, FALSE),
    ('Q099', 'Swimming', NULL, TRUE),
    ('R008', 'Swimming', NULL, FALSE),

    -- Tee Ball
    ('B057', 'Tee Ball', FALSE, FALSE),
    ('B193', 'Tee Ball', FALSE, FALSE),
    ('B017', 'Tee Ball', FALSE, FALSE),
    ('B018', 'Tee Ball', FALSE, FALSE),
    ('B126', 'Tee Ball', FALSE, FALSE),
    ('M071', 'Tee Ball', FALSE, FALSE),
    ('M200', 'Tee Ball', FALSE, FALSE),
    ('M010', 'Tee Ball', FALSE, FALSE),
    ('M220', 'Tee Ball', FALSE, FALSE),
    ('M229', 'Tee Ball', FALSE, FALSE),
    ('M223', 'Tee Ball', FALSE, FALSE),
    ('M058', 'Tee Ball', FALSE, FALSE),
    ('M056', 'Tee Ball', FALSE, FALSE),
    ('M244', 'Tee Ball', FALSE, FALSE),
    ('R005', 'Tee Ball', FALSE, FALSE),
    ('R046', 'Tee Ball', FALSE, FALSE),
    ('R038A', 'Tee Ball', FALSE, FALSE),

    -- Tennis
    ('X010', 'Tennis', TRUE, FALSE),
    ('X092', 'Tennis', FALSE, FALSE),
    ('B057', 'Tennis', FALSE, FALSE),
    ('B215', 'Tennis', FALSE, FALSE),
    ('M071', 'Tennis', FALSE, FALSE),
    ('M010', 'Tennis', FALSE, FALSE),
    ('M217', 'Tennis', FALSE, FALSE),
    ('M204', 'Tennis', FALSE, FALSE),
    ('M205', 'Tennis', FALSE, FALSE),
    ('Q099', 'Tennis', FALSE, FALSE),
    ('Q460', 'Tennis', FALSE, FALSE),
    ('Q390', 'Tennis', FALSE, FALSE),
    ('Q102', 'Tennis', FALSE, FALSE),
    ('Q092', 'Tennis', FALSE, FALSE),
    ('Q021C', 'Tennis', FALSE, FALSE),
    ('R031', 'Tennis', FALSE, FALSE),
    ('R038A', 'Tennis', FALSE, FALSE),
    ('R015', 'Tennis', FALSE, FALSE),

    -- Track and Field
    ('X092', 'Track and Field', FALSE, FALSE),
    ('B100', 'Track and Field', FALSE, FALSE),
    ('B150', 'Track and Field', FALSE, FALSE),
    ('B126', 'Track and Field', FALSE, FALSE),
    ('B106A', 'Track and Field', FALSE, FALSE),
    ('B311', 'Track and Field', FALSE, FALSE),
    ('M071', 'Track and Field', FALSE, FALSE),
    ('M111', 'Track and Field', FALSE, FALSE),
    ('Q102', 'Track and Field', FALSE, FALSE),
    ('Q031', 'Track and Field', FALSE, FALSE),
    ('R038A', 'Track and Field', FALSE, FALSE),

    -- Volleyball
    ('B017', 'Volleyball', FALSE, FALSE),
    ('B325', 'Volleyball', FALSE, FALSE),
    ('B126', 'Volleyball', FALSE, FALSE),
    ('M071', 'Volleyball', FALSE, FALSE),
    ('M010', 'Volleyball', FALSE, FALSE),
    ('M058', 'Volleyball', FALSE, FALSE),
    ('Q099', 'Volleyball', FALSE, FALSE),
    ('Q085', 'Volleyball', FALSE, FALSE),
    ('R046', 'Volleyball', FALSE, FALSE),

    -- Wheelchair Football
    ('B057', 'Wheelchair Football', FALSE, FALSE),
    ('B301', 'Wheelchair Football', FALSE, FALSE),
    ('B343', 'Wheelchair Football', FALSE, FALSE);

-- Example weekday prices at 14:00 for one hour of indoor tennis per court.
-- Use the published non-member rates where the venue lists them.
INSERT INTO nyc_seed_offerings (property_id, sport_name, has_lighting, is_indoor, price)
VALUES
    -- https://www.sportimeny.com/nyc/resources?listView=true
    ('club-sportime-randalls-island', 'Tennis', TRUE, TRUE, 93.00),
    -- https://advantagetennisclubs.com/court-rates/
    ('club-roosevelt-island', 'Tennis', NULL, TRUE, 116.00),
    -- https://www.ntc.usta.com/book-a-court
    -- https://www.sportsinteriors.com/facility-case-studies/usta-national-tennis-center
    ('club-usta-national-tennis-center', 'Tennis', TRUE, TRUE, 58.00);

-- Serialize imports so simultaneous runs cannot insert the same venue or sport.
SET LOCAL lock_timeout = '5s';
LOCK TABLE sports, venues, venue_sports, opening_intervals IN SHARE ROW EXCLUSIVE MODE;

INSERT INTO sports (name)
SELECT DISTINCT seed.sport_name
FROM nyc_seed_offerings seed
WHERE NOT EXISTS (SELECT 1 FROM sports s WHERE s.name = seed.sport_name)
ORDER BY seed.sport_name;

INSERT INTO venues (name, address, latitude, longitude, timezone)
SELECT seed.name, seed.address, seed.latitude, seed.longitude, 'America/New_York'
FROM nyc_seed_venues seed
WHERE NOT EXISTS (
    SELECT 1 FROM venues v WHERE v.name = seed.name AND v.address = seed.address
);

-- Reuse the lowest ID if the database already has duplicate venues.
UPDATE nyc_seed_venues seed
SET venue_id = (
    SELECT MIN(v.id)
    FROM venues v
    WHERE v.name = seed.name AND v.address = seed.address
);

WITH sport_ids AS (
    SELECT name, MIN(id) AS id
    FROM sports
    WHERE name IN (SELECT sport_name FROM nyc_seed_offerings)
    GROUP BY name
)
INSERT INTO venue_sports (venue_id, sport_id, price, is_indoor, has_lighting)
SELECT v.venue_id, s.id, seed.price, seed.is_indoor, seed.has_lighting
FROM nyc_seed_offerings seed
JOIN nyc_seed_venues v USING (property_id)
JOIN sport_ids s ON s.name = seed.sport_name
ON CONFLICT (venue_id, sport_id) DO UPDATE
SET has_lighting = EXCLUDED.has_lighting
WHERE venue_sports.has_lighting IS NULL AND EXCLUDED.has_lighting IS NOT NULL;

INSERT INTO opening_intervals (venue_id, day_of_week, opens_at, closes_at)
SELECT seed.venue_id, d.day, TIME '09:00', TIME '20:00'
FROM nyc_seed_venues seed
CROSS JOIN (VALUES
    ('MONDAY'), ('TUESDAY'), ('WEDNESDAY'), ('THURSDAY'),
    ('FRIDAY'), ('SATURDAY'), ('SUNDAY')
) AS d(day)
WHERE NOT EXISTS (
    SELECT 1 FROM opening_intervals h WHERE h.venue_id = seed.venue_id
);

SELECT COUNT(*) AS seeded_venues FROM nyc_seed_venues;
SELECT MIN(id) AS sport_id, name
FROM sports
WHERE name IN (SELECT sport_name FROM nyc_seed_offerings)
GROUP BY name
ORDER BY name;

COMMIT;
