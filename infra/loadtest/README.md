# Load tests

[k6](https://grafana.com/docs/k6/) scripts that find the limits of a Soukly stack. They ramp the
traffic step by step and stop by themselves at the first signs of saturation (p95 above 3 s, or more
than 5 % of errors).

| Script     | What it sends                                                                                  |
| ---------- | ---------------------------------------------------------------------------------------------- |
| `browse.js` | anonymous visits: 35 % home page, 25 % searches, 30 % listing pages with their view, 10 % categories |
| `login.js`  | logins (the Argon2 password hash is the expensive part), each followed by two signed-in reads |

## Where to run them

- **Never against prod** without Sofien's go: the photos are not loaded, but every request still
  costs CPU on the VM that also serves prod.
- Preferably on a **local copy of the stack with the VM's limits**: the containers of
  `infra/compose/compose.yml` (+ `compose.dev.yml` for Garage and Mailpit) pinned to 2 CPUs with
  `cpuset: "0,1"` in an override file, the edge Caddy in front with `tls internal`, and k6 on the
  other CPUs (`--cpuset-cpus 2,3`), so that k6 does not take CPU from the stack.
- On dev, start low (`STEPS=5,10,20`): dev and prod share the 2 CPUs of the VM.

The gateway limits searches, views and logins per IP (`RATE_LIMIT_*`). From one k6 machine every
request comes from the same IP: raise those limits **on a local stack only** to measure the capacity
itself.

## Running

```sh
docker run --rm --network host -v "$PWD:/s:ro" -w /s grafana/k6:1.4.2 run \
  -e BASE=https://localhost:8443 -e STEPS=10,25,50,100,200,400 -e STEP=60s browse.js

# Accounts lt1@soukly.test .. lt50@soukly.test, created and verified beforehand
docker run --rm --network host -v "$PWD:/s:ro" -w /s grafana/k6:1.4.2 run \
  -e BASE=https://localhost:8443 -e ORIGIN=https://localhost:8443 -e PASSWORD=... \
  -e STEPS=5,10,20,40 login.js
```

`STEPS` lists the arrival rates (per second), each held for `STEP` after a 10 s ramp.

## Results of 2026-12-25

Local stack built from `main` (commit `eb18c7c`), every container pinned to 2 x86 CPUs (the VM has 2
Ampere A1 cores, so treat the figures as an order of magnitude), prod memory limits, 5,000 published
listings and 50 accounts.

- **Browsing**: 400 visits/s (about 520 requests/s) with p95 of 22 ms and no error. Saturation near
  600 visits/s: the 2 CPUs are full (PostgreSQL and the gateway first), p95 goes past 3 s, no error.
- **Logins**: before the fix of the same PR, user-service was killed by the kernel (container memory)
  at about 20 logins/s. With the bound on concurrent password hashes and the new memory settings it
  holds about 20 logins/s with p95 under 3 s and was not killed any more; beyond that the CPUs are full
  and logins queue (up to 5 s, then `503`).
