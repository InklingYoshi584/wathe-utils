package online.inklingyoshi.wathe_utils.config;

import eu.midnightdust.lib.config.MidnightConfig;

/**
 * Client-only settings. Server code must never read these fields, because this class
 * is initialized exclusively from the client entrypoint.
 *
 * <p>Every field here is read by the client HUD; a setting that nothing consumes would show up
 * in the config screen and do nothing.
 */
public class WatheUtilsConfig extends MidnightConfig {
    /** Master switch: draws no lobby HUD at all when off. */
    @Entry(category = "general")
    public static boolean enabled = true;

    /** Horizontal offset from the screen centre, in GUI pixels. */
    @Entry(category = "hud", min = -960, max = 960)
    public static int hudX = 0;

    /** Vertical offset from the top edge, in GUI pixels. */
    @Entry(category = "hud", min = 0, max = 540)
    public static int hudY = 6;

    /** Scale of the lobby lines around their anchor. */
    @Entry(category = "hud", min = 0.5, max = 3.0)
    public static double hudScale = 1.0;
}
