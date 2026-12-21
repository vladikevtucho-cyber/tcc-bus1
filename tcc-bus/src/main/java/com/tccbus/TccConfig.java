package com.tccbus;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Files;
import java.nio.file.Path;

/** Настройки мода. Хранятся в config/tccbus.json */
public class TccConfig {
    public boolean enabled = true;
    public boolean sound = true;
    public int radius = 12;        // блоков
    public int durationSec = 5;    // секунд
    public int darkness = 92;      // % затемнения экрана

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("tccbus.json");
    private static TccConfig instance;

    public static TccConfig get() {
        if (instance == null) load();
        return instance;
    }

    public static void load() {
        try {
            if (Files.exists(FILE)) {
                instance = GSON.fromJson(Files.readString(FILE), TccConfig.class);
            }
        } catch (Exception ignored) { }
        if (instance == null) instance = new TccConfig();
    }

    public static void save() {
        try {
            Files.writeString(FILE, GSON.toJson(get()));
        } catch (Exception ignored) { }
    }
}
