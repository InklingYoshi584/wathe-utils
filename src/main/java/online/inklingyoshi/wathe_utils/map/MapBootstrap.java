package online.inklingyoshi.wathe_utils.map;

import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.fabric.api.resource.SimpleSynchronousResourceReloadListener;
import net.minecraft.resource.ResourceManager;
import net.minecraft.resource.ResourceType;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.Identifier;
import online.inklingyoshi.wathe_utils.WatheUtils;
import online.inklingyoshi.wathe_utils.command.WatheUtilsCommand;
import online.inklingyoshi.wathe_utils.game.RoundGlue;
import online.inklingyoshi.wathe_utils.game.RoundManager;
import online.inklingyoshi.wathe_utils.network.LobbyNetwork;

/**
 * Wires the map system into a running server: creates the pool from the server's data-pack
 * resources, installs it with the stage manager, keeps it current through the
 * {@code SERVER_DATA} reload listener, and registers the command tree.
 *
 * <p>Everything here happens on server start because the pool needs that server's
 * {@link ResourceManager} and the stage manager needs the server lifecycle. A second
 * integrated-server world re-creates the pool and re-registers the commands on the new
 * dispatcher; the reload listener is registered once and reads the current pool.
 */
public final class MapBootstrap {

    private static final Identifier RELOAD_LISTENER_ID = Identifier.of(WatheUtils.MOD_ID, "maps");
    private static final MapReloadListener RELOAD_LISTENER = new MapReloadListener();

    private static volatile MapPoolImpl pool;
    private static boolean registered;
    private static boolean reloadListenerRegistered;

    private MapBootstrap() {
    }

    public static void register() {
        if (registered) {
            return;
        }
        registered = true;
        ServerLifecycleEvents.SERVER_STARTING.register(MapBootstrap::onServerStarting);
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
                WatheUtilsCommand.register(dispatcher));
        RoundGlue.register();
        RoundManager.register();
        LobbyNetwork.register();
    }

    private static void onServerStarting(MinecraftServer server) {
        // Item components may reference datapack registries; install the live lookup
        // before the pool reads any map files.
        MapCodec.setRegistryLookupSupplier(server::getRegistryManager);

        MapPoolImpl newPool = new MapPoolImpl(server.getResourceManager());
        pool = newPool;
        MapServices.install(newPool, ServerMapManager.get());

        if (!reloadListenerRegistered) {
            reloadListenerRegistered = true;
            ResourceManagerHelper.get(ResourceType.SERVER_DATA).registerReloadListener(RELOAD_LISTENER);
        }

        WatheUtils.LOGGER.info("Map services installed with {} maps", newPool.all().size());
    }

    private static final class MapReloadListener implements SimpleSynchronousResourceReloadListener {
        @Override
        public Identifier getFabricId() {
            return RELOAD_LISTENER_ID;
        }

        @Override
        public void reload(ResourceManager manager) {
            MapPoolImpl current = pool;
            if (current != null) {
                current.reload(manager);
            }
        }
    }
}
