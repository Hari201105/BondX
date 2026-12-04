package com.bondx;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Entry point for the BondX high-precision bond pricing engine.
 *
 * <p>Defaults to non-web CLI batch execution ({@link WebApplicationType#NONE}) and terminates
 * with the {@link org.springframework.boot.ExitCodeGenerator} status. Passing {@code --server}
 * or activating the {@code web} Spring profile starts the stateless embedded HTTP server and
 * keeps the application context running.
 */
@SpringBootApplication
public class BondXApplication {

    private static final String SERVER_FLAG = "--server";
    private static final String WEB_PROFILE = "web";

    public static void main(String[] args) {
        if (isServerMode(args, System.getProperty("spring.profiles.active"), System.getenv("SPRING_PROFILES_ACTIVE"))) {
            String[] springArgs = stripServerFlag(args);
            new SpringApplicationBuilder(BondXApplication.class)
                    .web(WebApplicationType.SERVLET)
                    .profiles(WEB_PROFILE)
                    .properties(
                            "spring.main.web-application-type=servlet",
                            "bondx.cli.enabled=false"
                    )
                    .run(springArgs);
            return;
        }

        ConfigurableApplicationContext context = SpringApplication.run(BondXApplication.class, args);
        int exitCode = SpringApplication.exit(context);
        System.exit(exitCode);
    }

    static boolean isServerMode(String[] args, String sysProfiles, String envProfiles) {
        if (args != null) {
            for (String arg : args) {
                if (SERVER_FLAG.equals(arg)) {
                    return true;
                }
                if (arg != null && arg.startsWith("--spring.profiles.active=")) {
                    String profiles = arg.substring("--spring.profiles.active=".length());
                    if (containsWebProfile(profiles)) {
                        return true;
                    }
                }
            }
        }
        return containsWebProfile(sysProfiles) || containsWebProfile(envProfiles);
    }

    static String[] stripServerFlag(String[] args) {
        if (args == null || args.length == 0) {
            return new String[0];
        }
        List<String> filtered = new ArrayList<>(args.length);
        for (String arg : args) {
            if (!SERVER_FLAG.equals(arg)) {
                filtered.add(arg);
            }
        }
        return filtered.toArray(String[]::new);
    }

    private static boolean containsWebProfile(String profiles) {
        if (profiles == null || profiles.isBlank()) {
            return false;
        }
        return Arrays.stream(profiles.split(","))
                .map(String::trim)
                .anyMatch(WEB_PROFILE::equals);
    }
}
