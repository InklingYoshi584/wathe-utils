package online.inklingyoshi.wathe_utils.map;

import net.minecraft.util.math.BlockPos;

/**
 * Owns the single overworld stage: pasting a map, applying its variables, and clearing
 * what the previous map left behind. Implemented on the server only.
 */
public interface MapManager {

    BlockPos stageOrigin();

    void setStageOrigin(BlockPos pos);

    /**
     * Clears the lobby play area and pastes the new structure at the world's paste anchor
     * plus the map's saved offset. Returns false when the paste could not start.
     */
    boolean paste(MapDefinition map);

    /**
     * Writes the map's spectator point, play area, map effect, time and weather into the
     * Wathe world component. The lobby spawn and the ready area are never touched.
     */
    void applyVariables(MapDefinition map);
}
