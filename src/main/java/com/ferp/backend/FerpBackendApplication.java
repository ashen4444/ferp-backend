package com.ferp.backend;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import com.ferp.recovery.AdminRecoveryCli;
import java.util.Arrays;

@SpringBootApplication
public class FerpBackendApplication {

    public static void main(String[] args) {

        if (Arrays.asList(args).contains("--recover-admin")) {

            if (args.length != 1) {
                System.err.println("Invalid recovery arguments.");
                System.exit(1);
            }

            System.exit(AdminRecoveryCli.run());
            return;
        }

        SpringApplication.run(FerpBackendApplication.class, args);
    }

}
