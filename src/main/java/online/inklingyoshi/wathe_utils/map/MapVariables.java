package online.inklingyoshi.wathe_utils.map;

import net.minecraft.util.Identifier;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3i;

import java.util.ArrayList;
import java.util.List;

/**
 * Per-map values that Wathe stores on the world component. The arrival, spectator and play
 * area coordinates are relative to the minimum corner of the saved structure, so a map can
 * be captured anywhere and pasted at the server's stage origin; {@code pasteOffset}
 * additionally records where that corner sat relative to the lobby play area at save time.
 *
 * @param arrival         where participants land after the paste, relative to the origin
 * @param spectator       where spectators are placed, relative to the origin
 * @param playArea        play bounds, relative to the origin (min/max are offsets)
 * @param mapEffect       Wathe MapEffect id; also drives the time of day
 * @param timeOfDay       a time preset: {@link #DAY_TICKS}, {@link #SUNDOWN_TICKS}
 *                        or {@link #NIGHT_TICKS}; use {@link #snapTimeOfDay} to normalize
 * @param weather         one of clear, rain, thunder, or {@link #KEEP_WEATHER}
 * @param modes           game modes this map allows
 * @param defaultMode     mode used when nobody overrides it
 * @param minPlayers      minimum players for this map
 * @param maxPlayers      advisory maximum, never enforced
 * @param arrivals        explicit arrival points; empty means use {@code arrival}
 * @param steelDoorsLocked whether the map's steel doors are locked for the whole round
 * @param pasteOffset     the structure's minimum corner minus the floored lobby play area
 *                        minimum at save time; zero for files saved before the offset
 *                        existed and for maps that should paste at the yard corner
 */
public record MapVariables(
        MapPoint arrival,
        MapPoint spectator,
        Box playArea,
        Identifier mapEffect,
        int timeOfDay,
        String weather,
        List<Identifier> modes,
        Identifier defaultMode,
        int minPlayers,
        int maxPlayers,
        List<MapPoint> arrivals,
        boolean steelDoorsLocked,
        Vec3i pasteOffset
) {
    /** Day preset: the map is saved and applied at this world time. */
    public static final int DAY_TICKS = 6000;
    /** Sundown preset. */
    public static final int SUNDOWN_TICKS = 12800;
    /** Night preset. */
    public static final int NIGHT_TICKS = 18000;

    /**
     * Legacy value for map files without an explicit time; consumers snap it to
     * {@link #DAY_TICKS}. Editor content never stores it.
     */
    public static final int KEEP_TIME = -1;
    public static final String KEEP_WEATHER = "keep";

    public MapVariables {
        modes = List.copyOf(modes);
        arrivals = List.copyOf(arrivals);
        pasteOffset = pasteOffset == null ? Vec3i.ZERO : pasteOffset;
    }

    /**
     * The preset nearest to {@code ticks}. Anything at or below zero, including the legacy
     * {@link #KEEP_TIME} value, becomes {@link #DAY_TICKS}; a tie between two presets picks
     * the earlier one.
     */
    public static int snapTimeOfDay(int ticks) {
        if (ticks <= 0) return DAY_TICKS;
        int best = DAY_TICKS;
        long bestDistance = Math.abs((long) ticks - DAY_TICKS);
        long distance = Math.abs((long) ticks - SUNDOWN_TICKS);
        if (distance < bestDistance) {
            best = SUNDOWN_TICKS;
            bestDistance = distance;
        }
        distance = Math.abs((long) ticks - NIGHT_TICKS);
        if (distance < bestDistance) {
            best = NIGHT_TICKS;
        }
        return best;
    }

    /**
     * Arrival points to spread participants over: the primary arrival first, then every
     * extra anchor the author recorded. The saver writes the primary as {@code arrival}
     * and only the extra anchors into {@code arrivals}, so skipping the primary here would
     * silently drop the first wand anchor from every round.
     *
     * <p>Every point is clamped into the play area. Imported maps can carry an arrival
     * outside their own bounds (the kitty imports store it relative to a different corner),
     * and spawning a player there drops them in empty space next to the arena.
     */
    public List<MapPoint> spawnPoints() {
        if (arrivals.isEmpty()) return List.of(insidePlayArea(arrival));
        List<MapPoint> points = new ArrayList<>(arrivals.size() + 1);
        points.add(insidePlayArea(arrival));
        for (MapPoint extra : arrivals) {
            points.add(insidePlayArea(extra));
        }
        return points;
    }

    /** The point moved into the play area when it falls outside it; yaw and pitch kept. */
    private MapPoint insidePlayArea(MapPoint point) {
        if (point == null || playArea == null) return point;
        Vec3i offset = point.offset();
        // Area maxima are exclusive corners; a block inside ends one short of them.
        int x = clamp(offset.getX(), (int) Math.ceil(playArea.minX), (int) Math.floor(playArea.maxX) - 1);
        int y = clamp(offset.getY(), (int) Math.ceil(playArea.minY), (int) Math.floor(playArea.maxY) - 1);
        int z = clamp(offset.getZ(), (int) Math.ceil(playArea.minZ), (int) Math.floor(playArea.maxZ) - 1);
        if (x == offset.getX() && y == offset.getY() && z == offset.getZ()) return point;
        return new MapPoint(new Vec3i(x, y, z), point.yaw(), point.pitch());
    }

    private static int clamp(int value, int min, int max) {
        if (max < min) return min;
        return Math.max(min, Math.min(max, value));
    }
}
