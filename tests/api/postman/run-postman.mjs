import { randomUUID } from "node:crypto";
import { tmpdir } from "node:os";
import { join, resolve } from "node:path";
import { readFile, rm, writeFile, mkdir } from "node:fs/promises";
import { spawnSync } from "node:child_process";

const directory = import.meta.dirname;
const collectionPath = resolve(directory, "MicrostackLabAPI.postman_collection.json");
const baseEnvironmentPath = resolve(directory, "local.postman_environment.json");
const reportDirectory = resolve(directory, "target");
const reportPath = join(reportDirectory, "postman-results.xml");
const temporaryEnvironmentPath = join(tmpdir(), `microstack-postman-${randomUUID()}.json`);

const adminPassword = process.env.POSTMAN_ADMIN_PASSWORD;
if (!adminPassword) {
  console.error("Set POSTMAN_ADMIN_PASSWORD before running the Postman tests.");
  process.exit(1);
}

const demoPassword = process.env.POSTMAN_DEMO_PASSWORD ?? "demo-password";

try {
  const environment = JSON.parse(await readFile(baseEnvironmentPath, "utf8"));
  const overrides = {
    admin_username: process.env.POSTMAN_ADMIN_USERNAME ?? "admin",
    admin_password: adminPassword,
    demo1_username: process.env.POSTMAN_DEMO1_USERNAME ?? "demo1",
    demo1_password: demoPassword,
    demo2_username: process.env.POSTMAN_DEMO2_USERNAME ?? "demo2",
    demo2_password: demoPassword,
    access_api_base_url: process.env.POSTMAN_ACCESS_API_URL,
    electricity_api_base_url: process.env.POSTMAN_ELECTRICITY_API_URL,
    courses_api_base_url: process.env.POSTMAN_COURSES_API_URL,
  };

  for (const [key, value] of Object.entries(overrides)) {
    if (value !== undefined) {
      const variable = environment.values.find((item) => item.key === key);
      if (variable) {
        variable.value = value;
        if (/password/i.test(key)) variable.type = "secret";
      }
    }
  }

  await mkdir(reportDirectory, { recursive: true });
  await writeFile(temporaryEnvironmentPath, JSON.stringify(environment), { mode: 0o600 });

  const result = spawnSync(
    "postman",
    [
      "collection",
      "run",
      collectionPath,
      "--environment",
      temporaryEnvironmentPath,
      "--reporters",
      "cli,junit",
      "--reporter-junit-export",
      reportPath,
      "--no-report-events",
      "--timeout-request",
      "15000",
    ],
    { stdio: "inherit" },
  );

  if (result.error) throw result.error;
  process.exitCode = result.status ?? 1;
} catch (error) {
  console.error("Postman collection execution failed.");
  console.error(error instanceof Error ? error.message : String(error));
  process.exitCode = 1;
} finally {
  await rm(temporaryEnvironmentPath, { force: true });
}
