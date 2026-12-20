package com.minecraftcitiesnetwork.directions.i18n;

import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class MessageKeysTest {
    private static Map<String, String> declared() throws IllegalAccessException {
        Map<String, String> keys = new TreeMap<>();
        for (Field field : MessageKeys.class.getDeclaredFields()) {
            if (field.getType() == String.class) {
                keys.put(field.getName(), (String) field.get(null));
            }
        }
        Assertions.assertTrue(keys.size() > 100, "only found " + keys.size() + " keys");
        return keys;
    }

    @Test
    void everyKeyIsInTheShippedFileAndTheOtherWayRound() throws Exception {
        Assertions.assertEquals(TestMessages.keys(), Set.copyOf(declared().values()).stream()
                .collect(Collectors.toCollection(TreeSet::new)));
    }

    @Test
    void everyKeyIsUsed() throws Exception {
        StringBuilder code = new StringBuilder();
        try (Stream<Path> files = Files.walk(Path.of("src/main/java"))) {
            for (Path file : files.filter(f -> f.toString().endsWith(".java") && !f.endsWith("MessageKeys.java")).toList()) {
                code.append(Files.readString(file));
            }
        }
        for (String name : declared().keySet()) {
            Assertions.assertTrue(code.toString().matches("(?s).*MessageKeys\\." + name + "\\b.*"), name + " is not used");
        }
    }

    @Test
    void nobodyIsToldWhereToPark() throws IOException {
        String shipped = Files.readString(Path.of("src/main/resources/messages.yml")).toLowerCase(Locale.ROOT);
        Assertions.assertFalse(shipped.contains("park here"));
    }
}
