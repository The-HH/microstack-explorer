import { CoursesEnvironment } from '../../../shared/environment-config';

export const environment: CoursesEnvironment = {
  production: false,
  accessApiBaseUrl: 'http://127.0.0.1:8081/api',
  coursesApiBaseUrl: 'http://127.0.0.1:8083/api',
  shellOrigin: 'http://127.0.0.1:4200',
  shellOrigins: ['http://localhost:4200', 'http://127.0.0.1:4200'],
};
