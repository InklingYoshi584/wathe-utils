package online.inklingyoshi.wathe_utils.client;

import online.inklingyoshi.wathe_utils.WatheUtils;
import online.inklingyoshi.wathe_utils.config.WatheUtilsConfig;
import eu.midnightdust.lib.config.MidnightConfig;
import net.fabricmc.api.ClientModInitializer;

public class WatheUtilsClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        // Config is loaded here rather than in the common initializer so a dedicated
        // server never touches the client-only config class.
        MidnightConfig.init(WatheUtils.MOD_ID, WatheUtilsConfig.class);
        WatheUtils.LOGGER.info("Wathe Utils client initialized");
    }
}
