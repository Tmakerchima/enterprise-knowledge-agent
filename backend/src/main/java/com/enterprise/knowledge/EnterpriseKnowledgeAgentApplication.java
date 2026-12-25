package com.enterprise.knowledge;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class EnterpriseKnowledgeAgentApplication {

    public static void main(String[] args) {
        SpringApplication.run(EnterpriseKnowledgeAgentApplication.class, args);
    }
}
