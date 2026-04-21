package com.tablerag;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

@SpringBootApplication
@EnableConfigurationProperties
public class TableRagApplication {

    public static void main(String[] args) {
        SpringApplication.run(TableRagApplication.class, args);
    }
}
