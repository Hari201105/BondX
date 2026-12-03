package com.bondx;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.ConfigurableApplicationContext;

/**
 * Entry point for the BondX high-precision bond pricing engine.
 */
@SpringBootApplication
public class BondXApplication {

    public static void main(String[] args) {
        ConfigurableApplicationContext context = SpringApplication.run(BondXApplication.class, args);
        int exitCode = SpringApplication.exit(context);
        System.exit(exitCode);
    }
}
