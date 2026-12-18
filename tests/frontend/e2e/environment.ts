export const startLocalServers = readStartLocalServers();
export const appUrls = {
  shell: readAppUrl('E2E_SHELL_URL', 'http://127.0.0.1:4200'),
  electricity: readAppUrl('E2E_ELECTRICITY_URL', 'http://127.0.0.1:4201'),
  courses: readAppUrl('E2E_COURSES_URL', 'http://127.0.0.1:4202'),
  garfield: readAppUrl('E2E_GARFIELD_URL', 'http://127.0.0.1:4203'),
};

function readAppUrl(name: string, defaultValue: string): string {
  const configuredValue = process.env[name]?.trim();
  if (!startLocalServers && !configuredValue) {
    throw new Error(`${name} must be set when E2E_START_SERVERS is "false".`);
  }

  const value = configuredValue || defaultValue;
  let url: URL;

  try {
    url = new URL(value);
  } catch {
    throw new Error(`${name} must be an absolute HTTP(S) URL.`);
  }

  if (
    !['http:', 'https:'].includes(url.protocol) ||
    url.username ||
    url.password ||
    url.search ||
    url.hash
  ) {
    throw new Error(`${name} must be an HTTP(S) URL without credentials, query, or fragment.`);
  }

  const normalizedValue = value.replace(/\/+$/, '');
  if (startLocalServers && normalizedValue !== defaultValue) {
    throw new Error(`${name} can only target a non-default URL when E2E_START_SERVERS is "false".`);
  }

  return normalizedValue;
}

function readStartLocalServers(): boolean {
  const value = process.env.E2E_START_SERVERS?.trim().toLowerCase();
  if (value === undefined || value === '') return true;
  if (value === 'true') return true;
  if (value === 'false') return false;
  throw new Error('E2E_START_SERVERS must be "true" or "false".');
}
