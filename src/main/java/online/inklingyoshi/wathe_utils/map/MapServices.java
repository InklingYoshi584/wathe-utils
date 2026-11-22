package online.inklingyoshi.wathe_utils.map;

import java.util.Objects;

/**
 * Process-wide access points so the loader, the stage manager and the editor do not have
 * to know each other's implementations. Both are installed from the common initializer.
 */
public final class MapServices {
    private static MapPool pool;
    private static MapManager manager;

    private MapServices() {
    }

    public static void install(MapPool mapPool, MapManager mapManager) {
        pool = Objects.requireNonNull(mapPool, "mapPool");
        manager = Objects.requireNonNull(mapManager, "mapManager");
    }

    public static MapPool pool() {
        if (pool == null) throw new IllegalStateException("map pool not installed yet");
        return pool;
    }

    public static MapManager manager() {
        if (manager == null) throw new IllegalStateException("map manager not installed yet");
        return manager;
    }

    public static boolean isInstalled() {
        return pool != null && manager != null;
    }
}
