# Postman API integration tests

This Postman collection exercises the Access, Electricity, and Courses APIs together. It covers authentication and session refresh, admin-managed users and feature flags, and user-specific EIC and course access. The requests use the local profile and the seeded `demo1` and `demo2` accounts (`demo-password`).

## Run locally

Start all three APIs with the `local` Spring profile on ports `8081`, `8082`, and `8083`. They must use the same `JWT_SECRET`. Access API's local profile seeds the same demo users as `microstack-lab` whenever it starts. Configure `ACCESS_BOOTSTRAP_ADMIN_USERNAME` and `ACCESS_BOOTSTRAP_ADMIN_PASSWORD` in `.env.local`; the configured admin is created alongside the demo users. The runner uses that configured password automatically. The demo accounts use `demo-password`. The APIs' local profile uses fresh in-memory H2 databases, so data is reset when each API restarts.

After installing Postman CLI once, run `npm ci --prefix tests/api/postman` and then `.\run-postman-tests.ps1` from the repository root. The script reads the configured admin username and password from `.env.local` and runs the collection. If the password is not present there, it prompts for it.

Install Postman CLI 1.96.0 and run the collection from the repository root:

```powershell
npm install --global postman-cli@1.96.0
npm ci --prefix tests/api/postman
$env:POSTMAN_ADMIN_PASSWORD = "<the admin password configured for Access API>"
npm test --prefix tests/api/postman
Remove-Item Env:POSTMAN_ADMIN_PASSWORD
```

The runner defaults to `demo1` and `demo2` with password `demo-password`. Override the demo password with `POSTMAN_DEMO_PASSWORD`; override usernames with `POSTMAN_DEMO1_USERNAME`, `POSTMAN_DEMO2_USERNAME`, and `POSTMAN_ADMIN_USERNAME`. Set `POSTMAN_ACCESS_API_URL`, `POSTMAN_ELECTRICITY_API_URL`, or `POSTMAN_COURSES_API_URL` to use non-default API URLs (`http://localhost:8081`, `:8082`, and `:8083`).

The runner requires `POSTMAN_ADMIN_PASSWORD`, writes a JUnit report to `tests/api/postman/target/postman-results.xml`, and removes its temporary environment file after the run. Passwords are supplied at runtime and are not saved in the repository. Postman CLI can run the local collection without signing in to Postman.

## GitHub Actions

The `Postman integration` workflow starts all three APIs with the local profile, waits for their health endpoints, and runs this collection with Postman CLI 1.96.0. Add the Access API bootstrap admin password as the repository Actions secret `POSTMAN_ADMIN_PASSWORD`. The workflow uploads the JUnit report as the `postman-junit-report` artifact and prints API logs if a job fails. Pull requests from forks are skipped because repository secrets are unavailable to them.
