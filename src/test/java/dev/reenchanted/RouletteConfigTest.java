package dev.reenchanted;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class RouletteConfigTest {
    @TempDir Path dir;

    @Test void writesDefaultsAndReadsChanges() throws IOException {
        Path file = dir.resolve("config/reenchanted.json");
        assertEquals(RouletteConfig.DEFAULT, RouletteConfig.load(file));
        assertEquals(RouletteConfig.DEFAULT, RouletteConfig.load(file));
        Files.writeString(file, """
                {"intervalSeconds":30,"showTimer":false,"includeCurses":true}
                """);
        assertEquals(new RouletteConfig(30, false, true), RouletteConfig.load(file));
    }

    @Test void badConfigIsNeverOverwritten() throws IOException {
        Path file = dir.resolve("reenchanted.json");
        for (String input : new String[]{"", "null", "{", "{}", "0", "1.2", "86401", "true"}) {
            String content = input.startsWith("{") ? input :
                    "{\"intervalSeconds\":" + input + ",\"showTimer\":true,\"includeCurses\":false}";
            Files.writeString(file, content);
            assertThrows(IOException.class, () -> RouletteConfig.load(file));
            assertEquals(content, Files.readString(file));
        }
    }
}
