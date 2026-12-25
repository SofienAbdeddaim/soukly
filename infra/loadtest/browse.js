// Browsing mix of anonymous visitors, at an arrival rate (visits per second) that rises step by step:
// 35 % home page, 25 % searches, 30 % listing pages (with their view), 10 % categories.
// The run stops by itself at the first signs of saturation (p95 above 3 s or more than 5 % errors).
// See README.md before running it against a shared environment.
import http from 'k6/http';
import { check } from 'k6';

const BASE = __ENV.BASE || 'https://localhost:8443';
const STEPS = (__ENV.STEPS || '10,25,50,75,100,150,200,300').split(',').map(Number);
const STEP = __ENV.STEP || '60s';
const queries = ['golf', 'iphone', 'appartement', 'villa', 'clio', 'samsung', 'velo', 'plombier', 'terrain', 'moto'];
const govs = ['tunis', 'ariana', 'sfax', 'sousse', 'nabeul', 'monastir', 'bizerte', 'ben-arous'];

export const options = {
  insecureSkipTLSVerify: true,
  discardResponseBodies: false,
  scenarios: {
    browse: {
      executor: 'ramping-arrival-rate',
      startRate: STEPS[0], timeUnit: '1s', preAllocatedVUs: 50, maxVUs: 1500,
      stages: STEPS.flatMap((r) => [{ target: r, duration: '10s' }, { target: r, duration: STEP }]),
    },
  },
  thresholds: {
    // Stop at the first clear signs of saturation
    http_req_failed: [{ threshold: 'rate<0.05', abortOnFail: true, delayAbortEval: '20s' }],
    http_req_duration: [{ threshold: 'p(95)<3000', abortOnFail: true, delayAbortEval: '20s' }],
    'http_req_duration{name:home}': ['p(95)<60000'],
    'http_req_duration{name:search}': ['p(95)<60000'],
    'http_req_duration{name:detail}': ['p(95)<60000'],
    'http_req_duration{name:view}': ['p(95)<60000'],
    'http_req_duration{name:categories}': ['p(95)<60000'],

  },
};

const headers = { 'Accept-Language': 'fr' };

/** Ids of up to 240 published listings, read from the first pages of the search. */
export function setup() {
  const ids = [];
  let cursor = '';
  for (let page = 0; page < 10 && ids.length < 240; page++) {
    const res = http.get(`${BASE}/api/listings?limit=24${cursor ? `&cursor=${cursor}` : ''}`);
    if (res.status !== 200) break;
    const body = res.json();
    body.items.forEach((item) => ids.push(item.id));
    if (!body.nextCursor) break;
    cursor = encodeURIComponent(body.nextCursor);
  }
  if (ids.length === 0) throw new Error('No published listing to read');
  return { ids };
}

export default function ({ ids }) {
  const r = Math.random();
  let res;
  if (r < 0.35) {
    res = http.get(`${BASE}/api/listings?limit=24`, { headers, tags: { name: 'home' } });
  } else if (r < 0.6) {
    const q = queries[Math.floor(Math.random() * queries.length)];
    const g = govs[Math.floor(Math.random() * govs.length)];
    const url = Math.random() < 0.5 ? `${BASE}/api/listings?q=${q}&limit=24` : `${BASE}/api/listings?governorate=${g}&limit=24`;
    res = http.get(url, { headers, tags: { name: 'search' } });
  } else if (r < 0.9) {
    const id = ids[Math.floor(Math.random() * ids.length)];
    res = http.get(`${BASE}/api/listings/${id}`, { headers, tags: { name: 'detail' } });
    http.post(`${BASE}/api/listings/${id}/views`, null, { headers, tags: { name: 'view' } });
  } else {
    res = http.get(`${BASE}/api/categories`, { headers, tags: { name: 'categories' } });
  }
  check(res, { ok: (x) => x.status === 200 });
}
