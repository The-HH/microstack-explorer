package ee.microstack.courses;

import ee.microstack.starter.web.config.BackendWebConfiguration;
import ee.microstack.starter.web.error.ApiExceptionHandler;
import java.time.Clock;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;

@SpringBootApplication
@Import({BackendWebConfiguration.class, ApiExceptionHandler.class})
public class CoursesApiApplication {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    public static void main(String[] args) {
        SpringApplication.run(CoursesApiApplication.class, args);
    }
}
