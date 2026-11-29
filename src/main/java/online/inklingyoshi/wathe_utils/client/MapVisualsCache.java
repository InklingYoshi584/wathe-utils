package online.inklingyoshi.wathe_utils.client;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.client.texture.TextureManager;
import net.minecraft.util.Identifier;
import online.inklingyoshi.wathe_utils.WatheUtils;
import online.inklingyoshi.wathe_utils.network.MapVisualsC2SPayload;
import online.inklingyoshi.wathe_utils.network.MapVisualsS2CPayload;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Client cache for the two map images. Entries are keyed by map id and carry the payload
 * hash, the PNG bytes and the registered textures, so a screen only has to ask for a
 * texture. Bytes are also mirrored under {@code config/wathe_utils/cache} as
 * {@code <map>-<hash>.icon.png} and {@code .bg.png}; a later session can render a map
 * without downloading the same blobs again.
 *
 * <p>{@link #request(String, String)} is the only network entry point. It is skipped when
 * the current entry already has the wanted hash, and it is rate limited to four requests
 * per second per map (the server enforces the same window).
 */
public final class MapVisualsCache {

    private static final String CACHE_DIR = "wathe_utils/cache";
    private static final int MAX_REQUESTS_PER_SECOND = 4;
    private static final long REQUEST_WINDOW_NANOS = 1_000_000_000L;
    /** A repeated request for the same desired hash waits this long. */
    private static final long REPEAT_DELAY_NANOS = 500_000_000L;
    private static final byte[] EMPTY = new byte[0];
    private static final AtomicInteger NEXT_TEXTURE_ID = new AtomicInteger();

    private static final Map<String, Entry> ENTRIES = new HashMap<>();
    private static final Map<String, ArrayDeque<Long>> REQUEST_TIMES = new HashMap<>();
    private static final Map<String, LastRequest> LAST_REQUESTS = new HashMap<>();
    private static final ExecutorService IO = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "wathe-utils-map-visuals");
        thread.setDaemon(true);
        return thread;
    });

    private MapVisualsCache() {
    }

    /** One cached map: its content hash, PNG bytes and (possibly null) textures. */
    private record Entry(String hash, byte[] icon, byte[] background,
                         Identifier iconTexture, Identifier backgroundTexture) {
    }

    private record LastRequest(String hash, long atNanos) {
    }

    /**
     * Stores a payload the server sent. Missing images are legal: the map simply has no
     * icon or no background, and the previous texture for that slot is dropped.
     */
    public static void accept(MapVisualsS2CPayload payload) {
        if (payload == null) {
            return;
        }
        store(payload.mapId(), payload.hash(), payload.icon(), payload.background(), true);
    }

    /**
     * Stores images produced locally (an upload preview) under the hash the server will
     * compute once the draft is saved. Re-using the same bytes keeps the existing
     * textures, so a color edit does not re-upload them.
     */
    public static void acceptLocal(String mapId, byte[] icon, byte[] background,
                                   int iconBorderColor, int textColor, int fallbackColor,
                                   String blurhash) {
        String hash = MapVisualsS2CPayload.hash(icon, background,
                iconBorderColor, textColor, fallbackColor, blurhash);
        store(mapId, hash, icon, background, false);
    }

    /**
     * Asks for a map's images using whatever hash is already cached, if any. Later screens
     * that only know the map id can call this; the hash overload is for a tally row whose
     * hash is authoritative.
     */
    public static void request(String mapId) {
        request(mapId, hash(mapId));
    }

    /**
     * Asks the server for a map's images unless they are already cached for
     * {@code expectedHash}. Pass a blank hash when asking about an unknown map (the vote
     * screen does this before the tally arrives).
     */
    public static void request(String mapId, String expectedHash) {
        if (mapId == null || mapId.isBlank()) {
            return;
        }
        String wanted = expectedHash == null ? "" : expectedHash;
        Entry entry = ENTRIES.get(mapId);
        if (!wanted.isBlank() && entry != null && wanted.equals(entry.hash())) {
            return;
        }
        if (wanted.isBlank() && entry != null) {
            return;
        }
        if (!wanted.isBlank() && entry == null && ensureLoaded(mapId, wanted)) {
            return;
        }
        if (!wanted.isBlank() && entry != null && !wanted.equals(entry.hash())
                && ensureLoaded(mapId, wanted)) {
            return;
        }

        long now = System.nanoTime();
        ArrayDeque<Long> times = REQUEST_TIMES.computeIfAbsent(mapId, key -> new ArrayDeque<>());
        while (!times.isEmpty() && now - times.peekFirst() > REQUEST_WINDOW_NANOS) {
            times.pollFirst();
        }
        if (times.size() >= MAX_REQUESTS_PER_SECOND) {
            return;
        }
        LastRequest last = LAST_REQUESTS.get(mapId);
        if (last != null && last.hash().equals(wanted)
                && now - last.atNanos() < REPEAT_DELAY_NANOS) {
            return;
        }
        if (!ClientPlayNetworking.canSend(MapVisualsC2SPayload.ID)) {
            return;
        }
        ClientPlayNetworking.send(new MapVisualsC2SPayload(mapId));
        times.addLast(now);
        LAST_REQUESTS.put(mapId, new LastRequest(wanted, now));
    }

    /** The icon texture of the newest cached entry for the map, or null. */
    public static Identifier iconTexture(String mapId) {
        Entry entry = ENTRIES.get(mapId);
        return entry == null ? null : entry.iconTexture();
    }

    /** The background texture of the newest cached entry for the map, or null. */
    public static Identifier backgroundTexture(String mapId) {
        Entry entry = ENTRIES.get(mapId);
        return entry == null ? null : entry.backgroundTexture();
    }

    /** The icon texture only when the entry still matches {@code hash}, else null. */
    public static Identifier iconTexture(String mapId, String hash) {
        Entry entry = matching(mapId, hash);
        return entry == null ? null : entry.iconTexture();
    }

    /** The background texture only when the entry still matches {@code hash}, else null. */
    public static Identifier backgroundTexture(String mapId, String hash) {
        Entry entry = matching(mapId, hash);
        return entry == null ? null : entry.backgroundTexture();
    }

    /** The content hash of the newest cached entry, or an empty string. */
    public static String hash(String mapId) {
        Entry entry = ENTRIES.get(mapId);
        return entry == null ? "" : entry.hash();
    }

    /** Drops every memory entry and texture. The disk cache survives a disconnect. */
    public static void clear() {
        for (Entry entry : ENTRIES.values()) {
            destroyTexture(entry.iconTexture());
            destroyTexture(entry.backgroundTexture());
        }
        ENTRIES.clear();
        REQUEST_TIMES.clear();
        LAST_REQUESTS.clear();
    }

    private static void destroyTexture(Identifier id) {
        if (id == null) return;
        MinecraftClient client = MinecraftClient.getInstance();
        if (client != null) {
            client.getTextureManager().destroyTexture(id);
        }
    }

    private static Entry matching(String mapId, String hash) {
        if (mapId == null || hash == null) {
            return null;
        }
        Entry entry = ENTRIES.get(mapId);
        if (entry != null && hash.equals(entry.hash())) {
            return entry;
        }
        if (ensureLoaded(mapId, hash)) {
            entry = ENTRIES.get(mapId);
            return entry != null && hash.equals(entry.hash()) ? entry : null;
        }
        return null;
    }

    private static void store(String mapId, String hash, byte[] icon, byte[] background,
                              boolean mirrorToDisk) {
        if (mapId == null) {
            return;
        }
        byte[] iconBytes = icon == null ? EMPTY : icon;
        byte[] backgroundBytes = background == null ? EMPTY : background;
        String entryHash = hash == null ? "" : hash;
        Entry previous = ENTRIES.get(mapId);
        boolean sameIcon = previous != null && Arrays.equals(previous.icon(), iconBytes);
        boolean sameBackground = previous != null
                && Arrays.equals(previous.background(), backgroundBytes);
        if (!sameIcon && previous != null) {
            destroyTexture(previous.iconTexture());
        }
        if (!sameBackground && previous != null) {
            destroyTexture(previous.backgroundTexture());
        }

        Identifier iconTexture = iconBytes.length == 0 ? null
                : sameIcon ? previous.iconTexture() : registerTexture("icon", iconBytes);
        Identifier backgroundTexture = backgroundBytes.length == 0 ? null
                : sameBackground ? previous.backgroundTexture()
                : registerTexture("bg", backgroundBytes);
        ENTRIES.put(mapId, new Entry(entryHash, iconBytes, backgroundBytes,
                iconTexture, backgroundTexture));

        if (mirrorToDisk || !sameIcon || !sameBackground) {
            writeDisk(mapId, entryHash, iconBytes, backgroundBytes);
        }
    }

    /** Loads {@code <map>-<hash>} from disk once; returns true when something was found. */
    private static boolean ensureLoaded(String mapId, String hash) {
        Entry entry = ENTRIES.get(mapId);
        if (entry != null && hash.equals(entry.hash())) {
            return true;
        }
        try {
            Path icon = diskPath(mapId, hash, "icon");
            Path background = diskPath(mapId, hash, "bg");
            byte[] iconBytes = readCapped(icon, MapVisualsS2CPayload.MAX_ICON_BYTES);
            byte[] backgroundBytes = readCapped(background,
                    MapVisualsS2CPayload.MAX_BACKGROUND_BYTES);
            if (iconBytes.length == 0 && backgroundBytes.length == 0) {
                return false;
            }
            store(mapId, hash, iconBytes, backgroundBytes, false);
            return true;
        } catch (IOException e) {
            WatheUtils.LOGGER.warn("Could not read the cached map visuals for {}", mapId, e);
            return false;
        }
    }

    private static byte[] readCapped(Path path, int cap) throws IOException {
        if (!Files.exists(path) || Files.size(path) > cap) {
            return EMPTY;
        }
        return Files.readAllBytes(path);
    }

    private static void writeDisk(String mapId, String hash, byte[] icon, byte[] background) {
        if (icon.length == 0 && background.length == 0) {
            return;
        }
        byte[] iconCopy = icon.clone();
        byte[] backgroundCopy = background.clone();
        IO.execute(() -> {
            try {
                Files.createDirectories(cacheDir());
                if (iconCopy.length > 0) {
                    Files.write(diskPath(mapId, hash, "icon"), iconCopy);
                }
                if (backgroundCopy.length > 0) {
                    Files.write(diskPath(mapId, hash, "bg"), backgroundCopy);
                }
            } catch (IOException e) {
                WatheUtils.LOGGER.warn("Could not cache the map visuals for {}", mapId, e);
            }
        });
    }

    private static Identifier registerTexture(String kind, byte[] png) {
        NativeImage image = null;
        try {
            image = MapImages.decode(png);
            if (image == null) return null;
            NativeImageBackedTexture texture = new NativeImageBackedTexture(image);
            image = null;
            Identifier id = Identifier.of(WatheUtils.MOD_ID,
                    "map_visuals/" + kind + "/" + NEXT_TEXTURE_ID.incrementAndGet());
            TextureManager textures = MinecraftClient.getInstance().getTextureManager();
            try {
                textures.registerTexture(id, texture);
                texture.upload();
            } catch (RuntimeException e) {
                texture.close();
                throw e;
            }
            return id;
        } catch (IOException | RuntimeException e) {
            if (image != null) {
                image.close();
            }
            WatheUtils.LOGGER.warn("Could not register a cached map {} texture", kind, e);
            return null;
        }
    }

    private static Path cacheDir() {
        return FabricLoader.getInstance().getConfigDir().resolve(CACHE_DIR);
    }

    private static Path diskPath(String mapId, String hash, String kind) {
        return cacheDir().resolve(sanitize(mapId) + "-" + sanitize(hash) + "." + kind + ".png");
    }

    /** Locale-independent, filesystem-safe name that cannot escape the cache directory. */
    private static String sanitize(String raw) {
        String value = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
        StringBuilder out = new StringBuilder(Math.min(64, Math.max(1, value.length())));
        for (int i = 0; i < value.length() && out.length() < 64; i++) {
            char c = value.charAt(i);
            boolean safe = (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')
                    || c == '.' || c == '_' || c == '-';
            out.append(safe ? c : '_');
        }
        return out.length() == 0 ? "map" : out.toString();
    }
}
