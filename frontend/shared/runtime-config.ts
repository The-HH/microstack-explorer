import type {
  CoursesEnvironment,
  ElectricityEnvironment,
  GarfieldEnvironment,
  ShellEnvironment,
} from './environment-config';

interface RuntimeConfig {
  accessApiBaseUrl: string;
  electricityApiBaseUrl: string;
  coursesApiBaseUrl: string;
  shellOrigin: string;
  shellOrigins: readonly string[];
  electricityMfe: { url: string; origins: readonly string[] };
  coursesMfe: { url: string; origins: readonly string[] };
  garfieldMfe: { url: string; origins: readonly string[] };
}

declare global {
  interface Window {
    microstackRuntimeConfig?: Partial<RuntimeConfig>;
  }
}

function requiredHttpsUrl(value: string | undefined, name: string): string {
  if (!value) throw new Error(`Missing runtime configuration: ${name}`);
  let parsed: URL;
  try {
    parsed = new URL(value);
  } catch {
    throw new Error(`Invalid runtime configuration URL: ${name}`);
  }
  if (
    parsed.protocol !== 'https:' ||
    parsed.username ||
    parsed.password ||
    parsed.search ||
    parsed.hash
  ) {
    throw new Error(`Runtime configuration URL must use HTTPS: ${name}`);
  }
  return value.replace(/\/+$/, '');
}

function requiredHttpsOrigin(value: string | undefined, name: string): string {
  const url = requiredHttpsUrl(value, name);
  const parsed = new URL(url);
  if (parsed.origin !== url || parsed.pathname !== '/') {
    throw new Error(`Runtime configuration must be an HTTPS origin: ${name}`);
  }
  return parsed.origin;
}

function requiredHttpsOrigins(values: readonly string[] | undefined, name: string) {
  if (!values?.length) throw new Error(`Missing runtime configuration: ${name}`);
  return values.map((value, index) => requiredHttpsOrigin(value, `${name}[${index}]`));
}

function readRuntimeConfig(): RuntimeConfig {
  const raw = window.microstackRuntimeConfig;
  if (!raw) throw new Error('Production runtime configuration was not loaded.');

  return {
    accessApiBaseUrl: requiredHttpsUrl(raw.accessApiBaseUrl, 'accessApiBaseUrl'),
    electricityApiBaseUrl: requiredHttpsUrl(raw.electricityApiBaseUrl, 'electricityApiBaseUrl'),
    coursesApiBaseUrl: requiredHttpsUrl(raw.coursesApiBaseUrl, 'coursesApiBaseUrl'),
    shellOrigin: requiredHttpsOrigin(raw.shellOrigin, 'shellOrigin'),
    shellOrigins: requiredHttpsOrigins(raw.shellOrigins, 'shellOrigins'),
    electricityMfe: {
      url: requiredHttpsUrl(raw.electricityMfe?.url, 'electricityMfe.url'),
      origins: requiredHttpsOrigins(raw.electricityMfe?.origins, 'electricityMfe.origins'),
    },
    coursesMfe: {
      url: requiredHttpsUrl(raw.coursesMfe?.url, 'coursesMfe.url'),
      origins: requiredHttpsOrigins(raw.coursesMfe?.origins, 'coursesMfe.origins'),
    },
    garfieldMfe: {
      url: requiredHttpsUrl(raw.garfieldMfe?.url, 'garfieldMfe.url'),
      origins: requiredHttpsOrigins(raw.garfieldMfe?.origins, 'garfieldMfe.origins'),
    },
  };
}

const runtimeConfig = readRuntimeConfig();

export const shellProductionEnvironment: ShellEnvironment = {
  production: true,
  accessApiBaseUrl: runtimeConfig.accessApiBaseUrl,
  electricityMfe: runtimeConfig.electricityMfe,
  coursesMfe: runtimeConfig.coursesMfe,
  garfieldMfe: runtimeConfig.garfieldMfe,
};

export const electricityProductionEnvironment: ElectricityEnvironment = {
  production: true,
  accessApiBaseUrl: runtimeConfig.accessApiBaseUrl,
  electricityApiBaseUrl: runtimeConfig.electricityApiBaseUrl,
  shellOrigin: runtimeConfig.shellOrigin,
  shellOrigins: runtimeConfig.shellOrigins,
};

export const coursesProductionEnvironment: CoursesEnvironment = {
  production: true,
  accessApiBaseUrl: runtimeConfig.accessApiBaseUrl,
  coursesApiBaseUrl: runtimeConfig.coursesApiBaseUrl,
  shellOrigin: runtimeConfig.shellOrigin,
  shellOrigins: runtimeConfig.shellOrigins,
};

export const garfieldProductionEnvironment: GarfieldEnvironment = {
  production: true,
  accessApiBaseUrl: runtimeConfig.accessApiBaseUrl,
  shellOrigin: runtimeConfig.shellOrigin,
};
