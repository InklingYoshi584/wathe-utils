package online.inklingyoshi.wathe_utils.game;

import dev.doctor4t.wathe.api.event.GameEvents;
import dev.doctor4t.wathe.cca.GameWorldComponent;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3i;
import net.minecraft.world.World;
import online.inklingyoshi.wathe_utils.WatheUtils;
import online.inklingyoshi.wathe_utils.map.MapPoint;
import online.inklingyoshi.wathe_utils.map.MapVariables;
import online.inklingyoshi.wathe_utils.map.ServerMapManager;

import java.util.List;

/**
 * Puts participants on the map's arrival point at the end of game initialization.
 *
 * <p>Wathe's {@code baseInitialize} only shifts participants by {@code playAreaOffset}, which
 * this mod always keeps at zero because it teleports itself. The arrival point therefore has
 * to be applied after roles are assigned but within the same tick: the event fires at the end
 * of {@code GameFunctions.initializeGame}, before {@code GameWorldComponent.serverTick} can
 * enforce the play area on the next tick.
 */
public final class RoundGlue {
    private static boolean registered;

    private RoundGlue() {
    }

    /** Idempotent so the mod initializer and a datapack reload cannot double-register it. */
    public static void register() {
        if (registered) return;
        registered = true;
        GameEvents.ON_FINISH_INITIALIZE.register(RoundGlue::onFinishInitialize);
    }

    private static void onFinishInitialize(World world, GameWorldComponent gameComponent) {
        if (!(world instanceof ServerWorld serverWorld)) return;
        // The stage is a single overworld location; another dimension would teleport to the
        // right coordinates in the wrong world.
        if (serverWorld != serverWorld.getServer().getOverworld()) return;
        // The participant filter has run by the time this event fires, so the start window
        // ends here whether or not the placement below finds a staged map.
        RoundManager.get().finishStartWindow();

        ServerMapManager manager = ServerMapManager.get();
        MapVariables variables = manager.currentVariables();
        if (variables == null) return;

        BlockPos origin = manager.stageOrigin();
        List<MapPoint> points = variables.spawnPoints();
        int teleported = 0;
        int index = 0;
        for (ServerPlayerEntity player : serverWorld.getPlayers()) {
            if (gameComponent.getRole(player) == null || player.isSpectator()) continue;
            MapPoint point = points.get(index % points.size());
            Vec3i offset = point.offset();
            player.teleport(serverWorld,
                    origin.getX() + offset.getX() + 0.5,
                    origin.getY() + offset.getY(),
                    origin.getZ() + offset.getZ() + 0.5,
                    point.yaw(), point.pitch());
            index++;
            teleported++;
        }
        WatheUtils.LOGGER.info("Placed {} participants across {} arrival point(s) of map {}",
                teleported, points.size(), manager.currentMapId());
    }
}
