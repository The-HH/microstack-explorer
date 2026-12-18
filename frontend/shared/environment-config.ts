export interface SharedFrontendEnvironment {
  production: boolean;
  accessApiBaseUrl: string;
}

export interface MfeEnvironment {
  url: string;
  origins: readonly string[];
}

export interface ShellEnvironment extends SharedFrontendEnvironment {
  electricityMfe: MfeEnvironment;
  coursesMfe: MfeEnvironment;
  garfieldMfe: MfeEnvironment;
}

export interface ElectricityEnvironment extends SharedFrontendEnvironment {
  electricityApiBaseUrl: string;
  shellOrigin: string;
  shellOrigins: readonly string[];
}

export interface CoursesEnvironment extends SharedFrontendEnvironment {
  coursesApiBaseUrl: string;
  shellOrigin: string;
  shellOrigins: readonly string[];
}

export interface GarfieldEnvironment extends SharedFrontendEnvironment {
  shellOrigin: string;
}
