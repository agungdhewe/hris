package hris.ess;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class EssApplication {

    public static void main(String[] args) {
        SpringApplication.run(EssApplication.class, args);
    }
}
