package ee.microstack.electricity;

import ee.microstack.electricity.constants.ElectricityConstants;
import ee.microstack.starter.web.config.BackendWebConfiguration;
import ee.microstack.starter.web.error.ApiExceptionHandler;
import java.time.Clock;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;

@SpringBootApplication
@Import({BackendWebConfiguration.class, ApiExceptionHandler.class})
public class ElectricityApiApplication {

    @Bean
    Clock clock() {
        return Clock.system(ElectricityConstants.LOCAL_TIME_ZONE);
    }

    public static void main(String[] args) {
        SpringApplication.run(ElectricityApiApplication.class, args);
    }
}
