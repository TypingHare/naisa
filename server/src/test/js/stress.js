import http from "k6/http";
import exec from "k6/execution";

/*
 * Three required environment variable. The API key must be in the database, and
 * the search date must be in the future and in the format of `YYYY-MM-DD`.
 */
const { BASE_URL, API_KEY, SEARCH_DATE } = __ENV;

/* Some origins to test. They will be used periodically. */
const origins = [
    [40.81, -73.96],
    [40.75, -73.99],
    [40.7, -73.98],
];

export const options = {
    // K6 discards the response body immediately to save memory.
    discardResponseBodies: true,
    scenarios: {
        venue_search: {
            // Schedules iteration starts at a changing rate even if earlier
            // iterations are still running, as long as a virtual user is free.
            executor: "ramping-arrival-rate",
            // Starts at 2 iterations per second. Each stage target also uses
            // iterations per second.
            startRate: 2,
            timeUnit: "1s",
            // Prepares 30 virtual users (VUs) before the run and can allocate
            // more as needed, up to 100 total. Each VU runs one iteration at a
            // time.
            preAllocatedVUs: 30,
            maxVUs: 100,
            // Four stages; take 3 minutes in total.
            stages: [
                // Ramp from 2 (startRate) to 10 requests/s.
                { duration: "30s", target: 10 },
                // Ramp from 10 to 50 requests/s.
                { duration: "1m", target: 50 },
                // Hold at 50 requests/s.
                { duration: "1m", target: 50 },
                // Ramp from 50 to 0 requests/s.
                { duration: "30s", target: 0 },
            ],
        },
    },
    // The stress test passes if none of the thresholds fail. k6 exits with
    // a nonzero status if any fails.
    thresholds: {
        // The 95th-percentile HTTP request duration is below 500 ms.
        http_req_duration: ["p(95)<500"],
        // Fewer than 1% of requests fail. In other words, the HTTP response
        // code is 200.
        http_req_failed: ["rate<0.01"],
        // No requests drop in any iterations.
        dropped_iterations: ["count==0"],
    },
};

/** check the environment variables before performing the stress test. */
export function setup() {
    if (!BASE_URL || !API_KEY || !SEARCH_DATE) {
        throw new Error("Set API_KEY and a future SEARCH_DATE (YYYY-MM-DD).");
    }
}

/**
 * Calls the `GET /v1/venues` endpoint. This is that function that will be
 * called by K6 numerous of times to perform the stree test.
 */
export default function () {
    const [latitude, longitude] =
        origins[exec.scenario.iterationInTest % origins.length];
    const queryParams = {
        "coordinates%5B0%5D.latitude": latitude,
        "coordinates%5B0%5D.longitude": longitude,
        sportId: 1,
        date: encodeURIComponent(SEARCH_DATE),
        time: "18:30",
        maxDistance: 5,
        budget: 100,
    };
    const query = Object.entries(queryParams)
        .map(([key, value]) => {
            key = key.replace(/\[/g, "%5B").replace(/\]/g, "%5D");
            return `${key}=${value}`;
        })
        .join("&");

    http.get(`${BASE_URL}/v1/venues?${query}`, {
        headers: { Authorization: `Bearer ${API_KEY}` },
        responseCallback: http.expectedStatuses(200),
        redirects: 0,
        tags: { name: "GET /v1/venues" },
    });
}
