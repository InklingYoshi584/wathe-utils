package online.inklingyoshi.wathe_utils.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.util.math.BlockPos;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Server-side settings. Plain JSON so a dedicated server can edit and reload it without a
 * client; the in-game op GUI is a thin front end over the same file.
 */
public final class WatheUtilsServerConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static WatheUtilsServerConfig instance;

    public boolean enabled = true;
    public int[] stageOrigin = {0, 64, 0};
    public int[] lobbySpawn = {0, 64, 0};
    public List<String> enabledMaps = new ArrayList<>();
    public String mapNamespace = "wathe_utils";
    public boolean reloadOnSave = false;
    public int maxMapFiles = 200;
    public int voteSeconds = 30;
    public int warmupSeconds = 20;
    /** Round length in minutes; -1 uses the selected mode's own defaultStartTime. */
    public int roundMinutes = -1;
    public int idleCooldownSeconds = 10;
    public int voteMinPlayers = 5;
    public String voteTallyMode = "MOST_VOTES";
    public int excludeLastPlayedMaps = 1;
    public int queueMaxPlayers = 12;

    public static WatheUtilsServerConfig get() {
        if (instance == null) load();
        return instance;
    }

    public static Path path() {
        return FabricLoader.getInstance().getConfigDir().resolve("wathe_utils-server.json");
    }

    public static void load() {
        Path path = path();
        WatheUtilsServerConfig loaded = null;
        if (Files.isRegularFile(path)) {
            try {
                String json = Files.readString(path, StandardCharsets.UTF_8);
                loaded = GSON.fromJson(json, WatheUtilsServerConfig.class);
            } catch (IOException | RuntimeException e) {
                throw new IllegalStateException("could not read " + path, e);
            }
        }
        if (loaded == null) loaded = new WatheUtilsServerConfig();
        if (loaded.stageOrigin == null || loaded.stageOrigin.length != 3) loaded.stageOrigin = new int[]{0, 64, 0};
        if (loaded.lobbySpawn == null || loaded.lobbySpawn.length != 3) loaded.lobbySpawn = new int[]{0, 64, 0};
        if (loaded.enabledMaps == null) loaded.enabledMaps = new ArrayList<>();
        if (loaded.mapNamespace == null || loaded.mapNamespace.isBlank()) loaded.mapNamespace = "wathe_utils";
        if (loaded.voteSeconds <= 0) loaded.voteSeconds = 30;
        if (loaded.warmupSeconds < 0) loaded.warmupSeconds = 20;
        if (loaded.roundMinutes < -1) loaded.roundMinutes = -1;
        if (loaded.idleCooldownSeconds < 0) loaded.idleCooldownSeconds = 10;
        if (loaded.voteMinPlayers < 2) loaded.voteMinPlayers = 5;
        loaded.voteTallyMode = normalizeTallyMode(loaded.voteTallyMode);
        if (loaded.excludeLastPlayedMaps < 0) loaded.excludeLastPlayedMaps = 1;
        if (loaded.queueMaxPlayers <= 0) loaded.queueMaxPlayers = 12;
        instance = loaded;
        save();
    }

    /** Accepts either tally mode case-insensitively; anything else falls back to plurality. */
    private static String normalizeTallyMode(String mode) {
        if (mode == null) return "MOST_VOTES";
        String normalized = mode.trim().toUpperCase(Locale.ROOT);
        return switch (normalized) {
            case "MOST_VOTES", "ROULETTE" -> normalized;
            default -> "MOST_VOTES";
        };
    }

    public static void save() {
        Path path = path();
        try {
            Files.createDirectories(path.getParent());
            Files.writeString(path, GSON.toJson(get()), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("could not write " + path, e);
        }
    }

    public BlockPos stageOriginPos() {
        return new BlockPos(stageOrigin[0], stageOrigin[1], stageOrigin[2]);
    }

    public void setStageOrigin(BlockPos pos) {
        stageOrigin = new int[]{pos.getX(), pos.getY(), pos.getZ()};
    }

    public BlockPos lobbySpawnPos() {
        return new BlockPos(lobbySpawn[0], lobbySpawn[1], lobbySpawn[2]);
    }

    public boolean isMapEnabled(String id) {
        return enabledMaps.contains(id);
    }
}
