# Running the E2E tests

Install the frontend dependencies and the Chromium browser used by Playwright once:

```powershell
cd frontend
npm ci
npx playwright install chromium
```

By default, Playwright starts all four frontend applications locally on ports 4200–4203 and runs the tests against them. From the `frontend/` directory, run:

```powershell
npm run test:e2e
```

To run against applications already deployed to another environment, set each application URL and disable local server startup:

```powershell
$env:E2E_START_SERVERS = 'false'
$env:E2E_SHELL_URL = 'https://shell.dev.example.com'
$env:E2E_ELECTRICITY_URL = 'https://electricity.dev.example.com'
$env:E2E_COURSES_URL = 'https://courses.dev.example.com'
$env:E2E_GARFIELD_URL = 'https://garfield.dev.example.com'
npm run test:e2e
```

The same variables can be set in a pipeline. `E2E_START_SERVERS` defaults to `true`; each URL defaults to its local address. URLs must be absolute HTTP or HTTPS URLs without credentials, query strings, or fragments.

The tests intercept the applications' `/api/...` requests in the browser and provide test responses. They do not require API URLs, credentials, or live backend services for the tested flows.
