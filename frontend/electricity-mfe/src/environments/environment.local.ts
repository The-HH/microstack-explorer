import { ElectricityEnvironment } from '../../../shared/environment-config';

export const environment: ElectricityEnvironment = {
  production: false,
  accessApiBaseUrl: 'http://127.0.0.1:8081/api',
  electricityApiBaseUrl: 'http://127.0.0.1:8082/api',
  shellOrigin: 'http://127.0.0.1:4200',
  shellOrigins: ['http://localhost:4200', 'http://127.0.0.1:4200'],
};
