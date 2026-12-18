# Access API local setup

The local profile uses an in-memory H2 database and applies the same schema migrations as other profiles. It does not seed shared demo accounts. On an empty database, the API can create one `SUPER_ADMIN` from bootstrap credentials supplied through environment variables.

Keep local values in the ignored repository-root `.env.local` file. Generate a new `JWT_SECRET` with at least 32 random UTF-8 bytes. Set `ACCESS_BOOTSTRAP_ADMIN_USERNAME` and a unique `ACCESS_BOOTSTRAP_ADMIN_PASSWORD` with at least 16 and at most 72 UTF-8 bytes. The password is BCrypt-hashed before it is stored. The bootstrap does nothing when no credentials are configured and refuses partial or weak configuration. It creates an account only while the user table is empty.

After the first successful startup, remove `ACCESS_BOOTSTRAP_ADMIN_PASSWORD` from the process or secret store. For local in-memory H2, a new process starts with an empty database and needs the bootstrap credentials again. Never use the local profile or its in-memory database for deployment.

Install the shared starter once, then start only Access API from the repository root. This script imports `.env.local` without printing its values and checks the local JWT and bootstrap password before starting the API:

```powershell
mvn -f services/shared/pom.xml install
.\scripts\start-access-api.ps1
```

The API listens on `http://127.0.0.1:8081` by default. Check `GET /actuator/health`, sign in with `POST /api/auth/token`, then check refresh with `POST /api/auth/refresh` using the returned HTTP-only refresh cookie and the `X-Refresh-Request: 1` header. The local profile permits the HTTP-only refresh cookie over local HTTP.
