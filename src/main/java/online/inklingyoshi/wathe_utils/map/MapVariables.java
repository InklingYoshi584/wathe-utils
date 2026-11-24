package online.inklingyoshi.wathe_utils.map;

import net.minecraft.util.Identifier;
import net.minecraft.util.math.Box;

import java.util.ArrayList;
import java.util.List;

/**
 * Per-map values that Wathe stores on the world component. Every coordinate here is
 * relative to the minimum corner of the saved structure, so a map can be captured
 * anywhere and pasted at the server's stage origin.
 *
 * @param arrival         where participants land after the paste, relative to the origin
 * @param spectator       where spectators are placed, relative to the origin
 * @param playArea        play bounds, relative to the origin (min/max are offsets)
 * @param mapEffect       Wathe MapEffect id; also drives the time of day
 * @param timeOfDay       world time in ticks, or {@link #KEEP_TIME}
 * @param weather         one of clear, rain, thunder, or {@link #KEEP_WEATHER}
 * @param modes           game modes this map allows
 * @param defaultMode     mode used when nobody overrides it
 * @param minPlayers      minimum players for this map
 * @param maxPlayers      advisory maximum, never enforced
 * @param arrivals        explicit arrival points; empty means use {@code arrival}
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
        List<MapPoint> arrivals
) {
    public static final int KEEP_TIME = -1;
    public static final String KEEP_WEATHER = "keep";

    public MapVariables {
        modes = List.copyOf(modes);
        arrivals = List.copyOf(arrivals);
    }

    /**
     * Arrival points to spread participants over: the primary arrival first, then every
     * extra anchor the author recorded. The saver writes the primary as {@code arrival}
     * and only the extra anchors into {@code arrivals}, so skipping the primary here would
     * silently drop the first wand anchor from every round.
     */
    public List<MapPoint> spawnPoints() {
        if (arrivals.isEmpty()) return List.of(arrival);
        List<MapPoint> points = new ArrayList<>(arrivals.size() + 1);
        points.add(arrival);
        points.addAll(arrivals);
        return points;
    }
}
