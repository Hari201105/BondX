package com.bondx;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BondXApplicationModeTest {

    @Test
    void defaultsToCliModeForStandardAndEmptyArguments() {
        assertFalse(BondXApplication.isServerMode(new String[0], null, null));
        assertFalse(BondXApplication.isServerMode(new String[]{"--help"}, null, null));
        assertFalse(BondXApplication.isServerMode(
                new String[]{"--input", "samples/portfolio.json", "--output", "output/results.json"},
                null,
                null));
    }

    @Test
    void activatesServerModeForServerFlagOrWebProfile() {
        assertTrue(BondXApplication.isServerMode(new String[]{"--server"}, null, null));
        assertTrue(BondXApplication.isServerMode(
                new String[]{"--server", "--server.port=9090"}, null, null));
        assertTrue(BondXApplication.isServerMode(
                new String[]{"--spring.profiles.active=web"}, null, null));
        assertTrue(BondXApplication.isServerMode(
                new String[]{"--spring.profiles.active=local,web"}, null, null));
        assertTrue(BondXApplication.isServerMode(new String[0], "web", null));
        assertTrue(BondXApplication.isServerMode(new String[0], null, "prod,web"));
        assertFalse(BondXApplication.isServerMode(new String[0], "webapp", null));
    }

    @Test
    void stripsOnlyServerFlagWhilePreservingSpringBootArguments() {
        assertArrayEquals(
                new String[]{"--server.port=9090", "--spring.profiles.active=web"},
                BondXApplication.stripServerFlag(
                        new String[]{"--server", "--server.port=9090", "--spring.profiles.active=web"}));
    }
}
