package online.inklingyoshi.wathe_utils.client;

import net.minecraft.client.gui.screen.ingame.HandledScreens;
import online.inklingyoshi.wathe_utils.EditorContent;
import online.inklingyoshi.wathe_utils.WatheUtils;
import online.inklingyoshi.wathe_utils.client.screen.MapEditorScreen;
import online.inklingyoshi.wathe_utils.config.WatheUtilsConfig;
import eu.midnightdust.lib.config.MidnightConfig;
import net.fabricmc.api.ClientModInitializer;

public class WatheUtilsClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        // Config is loaded here rather than in the common initializer so a dedicated
        // server never touches the client-only config class.
        MidnightConfig.init(WatheUtils.MOD_ID, WatheUtilsConfig.class);
        EditorClientNetwork.register();
        HandledScreens.register(EditorContent.MAP_EDITOR_SCREEN_HANDLER, MapEditorScreen::new);
        WatheUtils.LOGGER.info("Wathe Utils client initialized");
    }
}
