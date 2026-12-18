# Learning Lab Backend Starter Web

Ühine Spring Booti veebimoodul, mida kasutavad Microstack Labi Access API, Electricity API ja Courses API. Moodul ühtlustab HTTP-päringute logimise, veavastused ja seansi kontrollimise.

## Mooduli komponendid

| Komponent | Ülesanne |
| --- | --- |
| `BackendWebConfiguration` | Registreerib päringulogimise filtri ning loob Spring Security autentimise ja ligipääsukeelu veakäsitlejad. |
| `RequestLoggingFilter`, `HttpLogSanitizer` | Logivad HTTP-päringuid ja vastuseid, piiravad logitavate andmete mahtu ning varjavad tundlikke väärtusi. |
| `ApiExceptionHandler`, `ProblemDetailsFactory` | Vormistavad API vead kujul `application/problem+json`. Valideerimisvead sisaldavad väljade kaupa veateavet. |
| `RequestContext` | Annab ligipääsu päringu kontekstile, sealhulgas päringu identifikaatorile. |
| `AccessApiSessionJwtValidator` | Kontrollib JWT-ga seotud seansi kehtivust Access API kaudu. Seda kasutavad Electricity API ja Courses API. |

Kui Access API kaudu tehtav seansi kontroll on ajutiselt kättesaamatu, saab ühine autentimise veakäsitleja tagastada HTTP `503`. Teenuse enda Spring Security seadistus määrab, millised otspunktid on kaitstud ja milliseid õigusi need nõuavad.

## Kasutamine teenuses

Lisa teenuse `pom.xml` faili sõltuvus. Olemasolevad teenused kasutavad selle versioonina `${project.version}`.

```xml
<dependency>
  <groupId>ee.microstack</groupId>
  <artifactId>learning-lab-backend-starter-web</artifactId>
  <version>${project.version}</version>
</dependency>
```

Impordi teenuse rakendusklassis `ee.microstack.starter.web.config.BackendWebConfiguration` ja `ee.microstack.starter.web.error.ApiExceptionHandler`.

```java
@Import({BackendWebConfiguration.class, ApiExceptionHandler.class})
```

Laadi teenuse `application.yaml` failis ühised HTTP-logimise vaikeseaded.

```yaml
spring:
  config:
    import: classpath:starter-web.yaml
```

Spring Security seadistuses ühenda mooduli `AuthenticationEntryPoint` ja `AccessDeniedHandler` teenuse filtriahelaga. Vajaduse korral lisa seansikontroll JWT valideerimisele. [Courses API seadistuse näide](../../courses-api/src/main/java/ee/microstack/courses/security/SecurityConfiguration.java)

## HTTP-logimise seaded

| Keskkonnamuutuja | Vaikeväärtus | Mida piirab või muudab |
| --- | --- | --- |
| `OBSERVABILITY_HTTP_LOG_MAX_BODY_BYTES` | `8192` | Logimiseks talletatava keha maht baitides |
| `OBSERVABILITY_HTTP_LOG_MAX_FIELDS` | `64` | Logitavate väljade arv |
| `OBSERVABILITY_HTTP_LOG_MAX_VALUES_PER_FIELD` | `8` | Ühe välja logitavate väärtuste arv |
| `OBSERVABILITY_HTTP_LOG_MAX_VALUE_LENGTH` | `256` | Ühe väärtuse logitav pikkus |
| `OBSERVABILITY_HTTP_LOG_MAX_NESTING_DEPTH` | `16` | Logitava andmestruktuuri pesastussügavus |
| `OBSERVABILITY_HTTP_LOG_READABLE` | `false` | Loetavamas vormingus HTTP-logi |

[Vaikeseadete fail](src/main/resources/starter-web.yaml)

## Ehitamine ja testimine

Käivita repositooriumi juurkaustas JDK 21 ja Maveniga.

```powershell
mvn -f services/shared/pom.xml -pl learning-lab-backend-starter-web test
mvn -f services/shared/pom.xml install
```

Esimene käsk käivitab veebimooduli testid. Teine paigaldab mooduli ja selle ülemprojekti kohalikku Maveni repositooriumi. Maveni `verify` faasis nõuab JaCoCo moodulilt vähemalt 80% reakattuvust ja 70% harukattuvust. [Veebimooduli POM](pom.xml)
