package online.inklingyoshi.wathe_utils.debug;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.math.Vec3d;
import online.inklingyoshi.wathe_utils.WatheUtils;

/**
 * Temporary instrumentation: logs every position jump and health drop of a player so a report
 * of "I was teleported" or "I died" can be matched to a tick, a coordinate and the tick's
 * other log lines. Every line starts with {@code [DEBUG-}: removing the instrumentation is one
 * grep, and nothing it prints can be mistaken for a normal log line.
 */
public final class DebugWatch {

    /** Jumps above this many blocks in one tick are reported (a sprint is about 0.3). */
    private static final double JUMP_BLOCKS = 1.5;

    private static final Map<UUID, Vec3d> LAST_POS = new HashMap<>();
    private static final Map<UUID, Float> LAST_HP = new HashMap<>();

    private DebugWatch() {
    }

    public static void register() {
        ServerTickEvents.END_SERVER_TICK.register(DebugWatch::tick);
        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
            if (entity instanceof ServerPlayerEntity player) {
                WatheUtils.LOGGER.info("[DEBUG-dmg] {} took {} from {} at {}, {}, {} (hp {})",
                        player.getName().getString(), amount, source.getName(),
                        String.format("%.1f", player.getX()), String.format("%.1f", player.getY()),
                        String.format("%.1f", player.getZ()), player.getHealth());
            }
            return true;
        });
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            if (entity instanceof ServerPlayerEntity player) {
                WatheUtils.LOGGER.info("[DEBUG-death] {} died from {} at {}, {}, {}",
                        player.getName().getString(), source.getName(),
                        String.format("%.1f", player.getX()), String.format("%.1f", player.getY()),
                        String.format("%.1f", player.getZ()));
            }
        });
    }

    private static void tick(MinecraftServer server) {
        for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
            UUID id = player.getUuid();
            Vec3d now = player.getPos();
            Vec3d before = LAST_POS.put(id, now);
            if (before != null && before.squaredDistanceTo(now) > JUMP_BLOCKS * JUMP_BLOCKS) {
                WatheUtils.LOGGER.info("[DEBUG-pos] {} {} -> {} (d={}) tick={}",
                        player.getName().getString(), fmt(before), fmt(now),
                        String.format("%.2f", Math.sqrt(before.squaredDistanceTo(now))),
                        server.getTicks());
            }
            float hp = player.getHealth();
            Float previous = LAST_HP.put(id, hp);
            if (previous != null && hp < previous - 0.01F) {
                WatheUtils.LOGGER.info("[DEBUG-hp] {} {} -> {} at {} tick={}",
                        player.getName().getString(), previous, hp, fmt(now), server.getTicks());
            }
        }
    }

    private static String fmt(Vec3d pos) {
        return String.format("%.1f,%.1f,%.1f", pos.x, pos.y, pos.z);
    }
}
