# Microstack Explorer

Microstack Explorer is a learning application that brings several independent web applications together in one workspace. The project includes an Angular shell and three micro-frontends (MFEs): an electricity consumption view, a courses view, and a Garfield demo. Three separate APIs power the application: Access, Electricity, and Courses.

## Project components

| Component | Location | Default address |
| --- | --- | --- |
| Shell / workspace | `frontend/shell` | http://127.0.0.1:4200 |
| Electricity MFE | `frontend/electricity-mfe` | http://127.0.0.1:4201 |
| Courses MFE | `frontend/courses-mfe` | http://127.0.0.1:4202 |
| Garfield MFE | `frontend/garfield-mfe` | http://127.0.0.1:4203 |
| Access API | `services/access-api` | http://127.0.0.1:8081 |
| Electricity API | `services/electricity-api` | http://127.0.0.1:8082 |
| Courses API | `services/courses-api` | http://127.0.0.1:8083 |

The frontend uses Angular and TypeScript. The APIs are Java 21 and Spring Boot services. In the local profile, they use Liquibase and in-memory H2 databases. Shared backend web components are in `services/shared`.

## Prerequisites

- Java 21 or newer
- Maven
- Node.js 26 and npm 12 (see `frontend/package.json`)
- PowerShell for the Windows development scripts

## Run locally

1. Create a local configuration file in the repository root and set a JWT secret that is at least 32 bytes long:

   ```powershell
   Copy-Item .env.example .env.local
   ```

   Set `JWT_SECRET` in `.env.local`. To create an Access API administrator, also set `ACCESS_BOOTSTRAP_ADMIN_USERNAME` and `ACCESS_BOOTSTRAP_ADMIN_PASSWORD`. The administrator password must be 16–72 UTF-8 bytes. Keep real secrets in `.env.local`; do not commit them to Git.

2. Install the shared Maven module and frontend dependencies:

   ```powershell
   mvn -f services/shared/pom.xml install
   npm ci --prefix frontend
   ```

3. Start all APIs and frontend applications:

   ```powershell
   .\start-all.ps1
   ```

   The script opens each service in a separate PowerShell window. Open the workspace at http://127.0.0.1:4200. The APIs run with the `local` profile; its in-memory databases are reset when a service restarts.

You can start only the backend services (`.\start-backend.ps1`) or only the frontend applications (`.\start-frontend.ps1`). Frontend dependencies must already be installed in `frontend/node_modules`. All three APIs must use the same `JWT_SECRET` for JWT authentication.

## Quality assurance

Quality checks cover code style, functional correctness, test coverage, dependency security, integration behavior, and secret exposure. GitHub Actions runs the relevant workflows when their source files change; each workflow also supports manual runs with `workflow_dispatch`.

| Practice | Tool and scope | CI enforcement |
| --- | --- | --- |
| Consistent formatting | Prettier for frontend code and tests; Spotless with Google Java Format for Java | Frontend format check and backend Maven `verify` |
| Automated correctness | Angular unit tests, Java tests, Playwright browser E2E, and Postman API integration tests | Frontend and backend quality workflows, plus a separate Postman integration workflow |
| Production builds and compatibility | Angular builds for all four apps; Maven Enforcer requires Java 21+ | Frontend build matrix and backend Maven `verify` |
| Test coverage | JaCoCo for backend services | Minimum 80% line and 70% branch coverage on configured service bundles; Courses API also checks its security configuration line coverage |
| Dependency vulnerabilities | OWASP Dependency-Check scans backend dependencies and frontend/Access API dependencies | Fails the Maven check at CVSS 7 or higher; reports are uploaded as workflow artifacts. Set `ODC_NVD_API_KEY` to speed up NVD data updates |
| Secrets in source history | Gitleaks | Scans pushes and pull requests, with an additional weekly scan |
| Dependency update hygiene | Dependabot for Maven, npm, and GitHub Actions dependencies | Weekly update checks |

The workflows are defined in `.github/workflows/`: `frontend-quality.yml`, `backend-quality.yml`, `postman-integration.yml`, and `gitleaks.yml`. Postman integration starts the three APIs using their local profiles and uploads a JUnit report; pull requests from forks are skipped because they cannot access repository secrets.

### Run checks locally

Run frontend commands from the `frontend` directory:

```powershell
npm run format:check # checks Prettier formatting
npm test            # runs unit tests for all applications
npm run build       # builds all four Angular applications
npm run test:e2e    # runs the Playwright browser tests
```

By default, E2E tests start all four frontend servers and use browser-side API response mocks. Install the Playwright Chromium browser from the `frontend` directory:

```powershell
npx playwright install chromium
```

For backend verification, install the shared module first, then run `verify` for the service you want to check:

```powershell
mvn -f services/shared/pom.xml install
mvn -f services/access-api/pom.xml verify
```

Replace `access-api` with `courses-api` or `electricity-api` to verify another service. API-level integration tests use Postman (`tests/api/postman`); see the [Postman test guide](tests/api/postman/README.md). Root-level helper scripts include `run-e2e.ps1` and `run-postman-tests.ps1`.

## Directory structure

```text
frontend/       Angular shell and three MFE applications
services/       Access, Electricity, and Courses APIs plus the shared Maven module
tests/          Playwright E2E and Postman API integration tests
docs/           Additional project documentation
scripts/        Local startup and helper scripts
```
