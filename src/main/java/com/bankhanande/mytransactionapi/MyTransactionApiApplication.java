package com.bankhanande.mytransactionapi;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
// Registers every @ConfigurationProperties class (app.api, app.insights, app.kafka ...), so none needs its own config
// class
@ConfigurationPropertiesScan
public class MyTransactionApiApplication {

    public static void main(String[] args) {
        SpringApplication.run(MyTransactionApiApplication.class, args);
    }
}
