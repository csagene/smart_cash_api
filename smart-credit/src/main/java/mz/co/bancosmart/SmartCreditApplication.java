package mz.co.bancosmart;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class SmartCreditApplication {

    public static void main(String[] args) {
        SpringApplication.run(SmartCreditApplication.class, args);
    }
}
