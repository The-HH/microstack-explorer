import { ShellEnvironment } from '../../../shared/environment-config';

export const environment: ShellEnvironment = {
  production: false,
  accessApiBaseUrl: 'http://127.0.0.1:8081/api',
  electricityMfe: {
    url: 'http://127.0.0.1:4201',
    origins: ['http://localhost:4201', 'http://127.0.0.1:4201'],
  },
  coursesMfe: {
    url: 'http://127.0.0.1:4202',
    origins: ['http://localhost:4202', 'http://127.0.0.1:4202'],
  },
  garfieldMfe: {
    url: 'http://127.0.0.1:4203',
    origins: ['http://localhost:4203', 'http://127.0.0.1:4203'],
  },
};
