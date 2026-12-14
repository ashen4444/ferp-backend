package com.ferp.recovery;

import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.MapPropertySource;

import java.io.Console;
import java.util.Arrays;
import java.util.Map;

public class AdminRecoveryCli {

    public static int run() {

        Console console = System.console();

        if (console == null) {
            System.err.println(
                    "Please run the recovery tool from a system terminal.");
            return 1;
        }

        console.printf(
                "%n========================================%n");
        console.printf(
                " FERP - Administrator Password Recovery%n");
        console.printf(
                "========================================%n%n");

        String stopped = console.readLine(
                "Is the normal backend stopped? (Y/N): ");

        if (!"Y".equalsIgnoreCase(stopped)) {
            console.printf("Recovery cancelled.%n");
            return 0;
        }

        String dbUsername = console.readLine(
                "Database username: ");

        char[] dbPassword = console.readPassword(
                "Database password: ");

        if (dbUsername == null || dbUsername.isBlank()
                || dbPassword == null || dbPassword.length == 0) {

            if (dbPassword != null) {
                Arrays.fill(dbPassword, '\0');
            }

            console.printf("Database credentials are required.%n");
            return 1;
        }

        try (ConfigurableApplicationContext context =
                     new SpringApplicationBuilder(
                             RecoveryConfiguration.class)
                             .web(WebApplicationType.NONE)
                             .initializers(applicationContext ->
                                     applicationContext.getEnvironment()
                                             .getPropertySources()
                                             .addFirst(
                                                     new MapPropertySource(
                                                             "recoveryCredentials",
                                                             Map.of(
                                                                     "spring.datasource.username",
                                                                     dbUsername,
                                                                     "spring.datasource.password",
                                                                     new String(dbPassword)
                                                             )
                                                     )
                                             )
                             )
                             .run(
                                     "--spring.main.web-application-type=none",
                                     "--spring.flyway.enabled=false",
                                     "--spring.jpa.hibernate.ddl-auto=none"
                             )) {

            String username = console.readLine(
                    "%nAdministrator username: ");

            char[] password = console.readPassword(
                    "New temporary password: ");

            char[] confirmation = console.readPassword(
                    "Confirm temporary password: ");

            try {

                if (password == null || confirmation == null
                        || !Arrays.equals(password, confirmation)) {

                    console.printf("Passwords do not match.%n");
                    return 1;
                }

                String confirm = console.readLine(
                        "Confirm password reset (Y/N): ");

                if (!"Y".equalsIgnoreCase(confirm)) {
                    console.printf("Recovery cancelled.%n");
                    return 0;
                }

                AdminRecoveryService recoveryService =
                        context.getBean(AdminRecoveryService.class);

                recoveryService.resetPassword(
                        username,
                        new String(password));

                console.printf(
                        "%nPassword reset successfully.%n");

                console.printf(
                        "Mandatory password change has been enabled.%n");

                console.printf(
                        "You can now restart the normal backend.%n");

                return 0;

            } finally {

                if (password != null) {
                    Arrays.fill(password, '\0');
                }

                if (confirmation != null) {
                    Arrays.fill(confirmation, '\0');
                }
            }

        } catch (IllegalArgumentException exception) {

            console.printf(
                    "%nRecovery failed: %s%n",
                    exception.getMessage());

            return 1;

        } catch (Exception exception) {

            console.printf(
                    "%nRecovery failed. Check database connectivity and application configuration.%n");

            return 1;

        } finally {

            Arrays.fill(dbPassword, '\0');
        }
    }
}