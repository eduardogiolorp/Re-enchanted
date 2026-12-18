package dev.reenchanted;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.google.gson.Strictness;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

record RouletteConfig(int intervalSeconds, boolean showTimer, boolean includeCurses, boolean randomLevels) {
    RouletteConfig(int interval, boolean timer, boolean curses) { this(interval, timer, curses, false); }
    static final int MIN = 1;
    static final int MAX = 86400;
    static final RouletteConfig DEFAULT = new RouletteConfig(300, true, false);
    private static final Gson JSON = new GsonBuilder().setPrettyPrinting()
            .setStrictness(Strictness.STRICT).create();

    RouletteConfig {
        if (intervalSeconds < MIN || intervalSeconds > MAX) {
            throw new IllegalArgumentException("intervalSeconds deve estar entre 1 e 86400.");
        }
    }

    static RouletteConfig load(Path path) throws IOException {
        if (Files.notExists(path)) {
            Files.createDirectories(path.getParent());
            Files.writeString(path, JSON.toJson(DEFAULT) + "\n", StandardOpenOption.CREATE_NEW);
            return DEFAULT;
        }
        try {
            var object = JSON.fromJson(Files.readString(path), com.google.gson.JsonObject.class);
            if (object == null) throw new JsonParseException("Arquivo vazio");
            var interval = object.getAsJsonPrimitive("intervalSeconds");
            var timer = object.getAsJsonPrimitive("showTimer");
            var curses = object.getAsJsonPrimitive("includeCurses");
            if (interval == null || !interval.isNumber() || timer == null || !timer.isBoolean()
                    || curses == null || !curses.isBoolean()) {
                throw new JsonParseException("Confira intervalSeconds, showTimer e includeCurses.");
            }
            return new RouletteConfig(interval.getAsBigDecimal().intValueExact(),
                    timer.getAsBoolean(), curses.getAsBoolean(),
                    object.has("randomLevels") && object.get("randomLevels").getAsBoolean());
        } catch (RuntimeException ex) {
            throw new IOException("Configuração inválida em " + path + ": " + ex.getMessage(), ex);
        }
    }
}
