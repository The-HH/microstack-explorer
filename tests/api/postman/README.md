# Postman API integration tests

This collection exercises the Access, Electricity, and Courses APIs together. It covers authentication and session refresh, admin-managed users and feature flags, and user-specific EIC and course access. The requests use the local profile and the seeded `demo1` and `demo2` accounts.

## Run locally

Start all three APIs with the `local` Spring profile on ports `8081`, `8082`, and `8083`. They must use the same `JWT_SECRET`. Access API creates `demo1` and `demo2` on startup with password `demo-password` by default. You can set `SECURITY_LOCAL_DEMO_USERS_PASSWORD` to use another demo password. To run the admin requests, configure both `ACCESS_BOOTSTRAP_ADMIN_USERNAME` and `ACCESS_BOOTSTRAP_ADMIN_PASSWORD`; the username defaults to `admin` in the test runner. The admin password must contain 16–72 UTF-8 bytes. The local profile uses in-memory H2 databases, so data resets when an API restarts.

Install Postman CLI once, then run the wrapper from the repository root:

```powershell
npm install --global --allow-scripts=postman-cli postman-cli@1.102.0
.\run-postman-tests.ps1
```

The wrapper installs the local npm dependencies, reads the admin username and password from `.env.local` (using `ACCESS_BOOTSTRAP_ADMIN_USERNAME` and `ACCESS_BOOTSTRAP_ADMIN_PASSWORD`), and prompts for the admin password if it is not configured. You can provide the password through `POSTMAN_ADMIN_PASSWORD` instead. The wrapper restores any existing `POSTMAN_ADMIN_PASSWORD`, `POSTMAN_ADMIN_USERNAME`, and `POSTMAN_DEMO_PASSWORD` process environment values when it exits.

To run the npm script directly, install dependencies with `npm ci --prefix tests/api/postman`, set `POSTMAN_ADMIN_PASSWORD`, then run `npm test --prefix tests/api/postman`. This direct command does not read `.env.local` or prompt for a password.

The runner defaults to `demo1` and `demo2` with password `demo-password`. Override the demo password with `POSTMAN_DEMO_PASSWORD`; override usernames with `POSTMAN_DEMO1_USERNAME`, `POSTMAN_DEMO2_USERNAME`, and `POSTMAN_ADMIN_USERNAME`. Set `POSTMAN_ACCESS_API_URL`, `POSTMAN_ELECTRICITY_API_URL`, or `POSTMAN_COURSES_API_URL` to use non-default API URLs (`http://localhost:8081`, `http://localhost:8082`, and `http://localhost:8083`).

The runner writes a JUnit report to `tests/api/postman/target/postman-results.xml` and removes its temporary Postman environment file after the run. Postman CLI can run the local collection without signing in to Postman.

## GitHub Actions

The `Postman integration` workflow starts all three APIs with the local profile, waits for their health endpoints, and runs this collection with Postman CLI 1.102.0. Add the Access API bootstrap admin password as the repository Actions secret `POSTMAN_ADMIN_PASSWORD`. The workflow uploads the JUnit report as the `postman-junit-report` artifact and prints API logs if a job fails. Pull requests from forks are skipped because repository secrets are unavailable to them.
