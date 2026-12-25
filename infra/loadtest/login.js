// Logins per second (the password hash is the expensive part), each followed by two signed-in reads.
// The gateway allows 10 logins per minute and per IP: raise RATE_LIMIT_AUTH_PER_MINUTE on a local stack only.
import http from 'k6/http';
import { check } from 'k6';
const BASE = __ENV.BASE || 'https://localhost:8443';
const ORIGIN = __ENV.ORIGIN || BASE;
// Accounts lt1@<EMAIL_DOMAIN> .. lt<ACCOUNTS>@<EMAIL_DOMAIN>, all with PASSWORD, created beforehand
const ACCOUNTS = Number(__ENV.ACCOUNTS || 50);
const DOMAIN = __ENV.EMAIL_DOMAIN || 'soukly.test';
const PASSWORD = __ENV.PASSWORD;
const STEPS = (__ENV.STEPS || '2,5,10,20,40').split(',').map(Number);
export const options = {
  insecureSkipTLSVerify: true,
  scenarios: { login: { executor: 'ramping-arrival-rate', startRate: STEPS[0], timeUnit: '1s', preAllocatedVUs: 20, maxVUs: 500,
    stages: STEPS.flatMap((r) => [{ target: r, duration: '10s' }, { target: r, duration: __ENV.STEP || '40s' }]) } },
  thresholds: {
    http_req_failed: [{ threshold: 'rate<0.05', abortOnFail: true, delayAbortEval: '15s' }],
    'http_req_duration{name:login}': [{ threshold: 'p(95)<3000', abortOnFail: true, delayAbortEval: '15s' }],
    'http_req_duration{name:me}': ['p(95)<60000'], 'http_req_duration{name:unread}': ['p(95)<60000'],
  },
};
export default function () {
  const i = 1 + Math.floor(Math.random() * ACCOUNTS);
  const res = http.post(`${BASE}/api/users/login`, JSON.stringify({ email: `lt${i}@${DOMAIN}`, password: PASSWORD }),
    { headers: { 'Content-Type': 'application/json', Origin: ORIGIN }, tags: { name: 'login' } });
  if (!check(res, { login: (r) => r.status === 200 })) { return; }
  const auth = { headers: { Authorization: `Bearer ${res.json('accessToken')}` } };
  http.get(`${BASE}/api/users/me`, Object.assign({ tags: { name: 'me' } }, auth));
  http.get(`${BASE}/api/conversations/unread-count`, Object.assign({ tags: { name: 'unread' } }, auth));
}
