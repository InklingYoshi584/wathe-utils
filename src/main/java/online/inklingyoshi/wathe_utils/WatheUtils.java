package online.inklingyoshi.wathe_utils;

import net.fabricmc.api.ModInitializer;
import online.inklingyoshi.wathe_utils.EditorContent;
import online.inklingyoshi.wathe_utils.map.MapBootstrap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Common entrypoint. It stays deliberately inert: everything client-specific lives in the
 * client entrypoint so a dedicated server loads this mod unchanged.
 *
 * <p>There is no world component of our own. The lobby world already carries the geometry
 * every server runs, so the only state this mod owns lives in its config files and in the
 * map files the editor writes.
 */
public class WatheUtils implements ModInitializer {
    public static final String MOD_ID = "wathe_utils";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    @Override
    public void onInitialize() {
        EditorContent.register();
        LobbyContent.register();
        MapBootstrap.register();
        LOGGER.info("Wathe Utils initialized");
    }
}
