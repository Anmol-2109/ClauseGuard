package com.contractai;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class ContractIntelligenceApplication {

    public static void main(String[] args) {
        SpringApplication.run(ContractIntelligenceApplication.class, args);
    }
}
