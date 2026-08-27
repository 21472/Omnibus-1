# Omnibus sync server

Replaces the artifact-hosting sandbox's `window.storage` so the web app —
and the Android app built from it — can sync across real, separate
devices: a driver's phone, a parent's phone, and the school office all
seeing the same live state, instead of each device only knowing about
itself.

It is deliberately dumb: a generic key/value store behind two HTTP verbs.
It has no idea what a "bus" or "student" is — all of that logic still
lives entirely in `webapp/omnibus.html`, unchanged. This just gives that
existing `window.storage.get/set` calls somewhere real to land.

## Run it

```
node server.js
```

No `npm install` — it's one file using only Node's built-ins, so it runs
anywhere Node runs (including, most likely, whatever the college's FOSS
server can host — ask them for a Node runtime and a way to keep a process
alive, e.g. `pm2`/`systemd`/a Docker container, and this drops in as-is).

### Config (environment variables)

| Var | Default | What it does |
|---|---|---|
| `PORT` | `8787` | port to listen on |
| `OMNIBUS_TOKEN` | *(unset)* | shared secret. If set, every request needs `Authorization: Bearer <token>`. **Set this before exposing the server beyond localhost** — this app carries real students' names and boarding times. |
| `DATA_FILE` | `./data.json` | where state is persisted |

Example for a real deployment:

```
OMNIBUS_TOKEN=$(openssl rand -hex 24) PORT=8787 node server.js
```

Keep that generated token — you'll need it below.

## Point the app at it

**Browser / artifact demo:** open `omnibus.html?api=https://your-server:8787&token=your-token`.
Omitting `?api=` keeps the old single-device (localStorage) behavior —
nothing breaks for anyone not using a server.

**Android app:** copy `android/server-config.properties.example` to
`android/server-config.properties`, fill in `API_BASE` and `API_TOKEN`,
then run `android/build.sh` again. The value gets bundled into the APK at
build time; there is nothing to configure on the phone itself.

## What it doesn't do

No accounts, no per-school isolation at the HTTP layer (the app already
tags every record with an `orgId` and filters client-side, so a shared
server is fine for a small deployment, but this is not a multi-tenant SaaS
backend), no HTTPS termination (put it behind a reverse proxy — nginx,
Caddy — for that, especially if it'll ever leave a private network), and
no rate limiting. It's sized for "a school runs one of these," not
"the internet hits this."
