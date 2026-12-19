package com.minecraftcitiesnetwork.directions;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The walking and driving cores (walk/ and drive/ except their bukkit packages) must stay testable
 * without a server: no Bukkit, Paper, WorldGuard or Vehicles imports.
 */
class CorePackagePurityTest {
    private static final List<String> FORBIDDEN = List.of("import org.bukkit", "import io.papermc", "import com.sk89q",
            "import com.minecraftcitiesnetwork.vehicles");

    @ParameterizedTest
    @ValueSource(strings = {"walk", "drive"})
    void corePackageHasNoServerImports(String name) throws IOException {
        Path dir = Path.of("src/main/java/com/minecraftcitiesnetwork/directions", name);
        try (Stream<Path> files = Files.walk(dir)) {
            List<String> offenders = files
                    .filter(p -> p.toString().endsWith(".java"))
                    .filter(p -> !dir.relativize(p).startsWith("bukkit"))
                    .filter(CorePackagePurityTest::importsServerApi)
                    .map(p -> dir.relativize(p).toString())
                    .toList();
            assertTrue(offenders.isEmpty(), "server imports in " + name + "/: " + offenders);
        }
    }

    private static boolean importsServerApi(Path file) {
        try {
            String source = Files.readString(file);
            return FORBIDDEN.stream().anyMatch(source::contains);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
