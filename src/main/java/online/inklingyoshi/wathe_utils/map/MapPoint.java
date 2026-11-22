package online.inklingyoshi.wathe_utils.map;

import net.minecraft.util.math.Vec3i;

/**
 * A position relative to the structure's minimum corner, plus the facing the player
 * should get when placed there.
 */
public record MapPoint(Vec3i offset, float yaw, float pitch) {
}
