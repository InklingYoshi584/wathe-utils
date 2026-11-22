package online.inklingyoshi.wathe_utils.config;

import eu.midnightdust.lib.config.MidnightConfig;

/**
 * Client-only settings. Server code must never read these fields, because this class
 * is initialized exclusively from the client entrypoint.
 */
public class WatheUtilsConfig extends MidnightConfig {
    @Entry(category = "general")
    public static boolean enabled = true;

    @Entry(category = "hud")
    public static boolean showTimer = true;

    @Entry(category = "hud")
    public static boolean showRole = true;

    @Entry(category = "hud", min = 0, max = 1920)
    public static int hudX = 6;

    @Entry(category = "hud", min = 0, max = 1080)
    public static int hudY = 6;

    @Entry(category = "hud", min = 0.5, max = 3.0)
    public static double hudScale = 1.0;
}
