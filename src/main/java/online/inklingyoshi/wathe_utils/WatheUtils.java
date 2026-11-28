package online.inklingyoshi.wathe_utils;

import net.fabricmc.api.ModInitializer;
import online.inklingyoshi.wathe_utils.EditorContent;
import online.inklingyoshi.wathe_utils.map.MapBootstrap;
import online.inklingyoshi.wathe_utils.map.PasteAnchorComponent;
import org.ladysnake.cca.api.v3.world.WorldComponentFactoryRegistry;
import org.ladysnake.cca.api.v3.world.WorldComponentInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class WatheUtils implements ModInitializer, WorldComponentInitializer {
    public static final String MOD_ID = "wathe_utils";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    @Override
    public void onInitialize() {
        // The common half stays deliberately inert: everything client-specific lives in
        // the client entrypoint so a dedicated server can load this mod unchanged.
        EditorContent.register();
        LobbyContent.register();
        MapBootstrap.register();
        online.inklingyoshi.wathe_utils.debug.DebugWatch.register();
        LOGGER.info("Wathe Utils initialized");
    }

    @Override
    public void registerWorldComponentFactories(WorldComponentFactoryRegistry registry) {
        registry.register(PasteAnchorComponent.KEY, world -> new PasteAnchorComponent());
    }
}
