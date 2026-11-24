package online.inklingyoshi.wathe_utils.editor;

import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import online.inklingyoshi.wathe_utils.block.entity.MapEditorBlockEntity;
import online.inklingyoshi.wathe_utils.map.MapVariables;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

/**
 * Save-time checks for map editor content. Every problem is returned so the caller can
 * list all of them at once; an empty list means the map can be saved.
 */
public final class MapValidation {
    private static final double EPSILON = 1.0E-6;

    private MapValidation() {
    }

    /**
     * Validates the player's selection together with the save block's settings, using only
     * the positions recorded on the block.
     *
     * @return every problem found, in a stable order; empty when the map is valid
     */
    public static List<String> validate(EditorSelection.Selection selection, MapEditorBlockEntity editor) {
        return validate(selection, editor, List.of(), null);
    }

    /**
     * Validates the player's selection together with the save block's settings. The wand's
     * live anchors take precedence over the positions recorded on the block, matching what
     * the saver writes.
     *
     * @param liveArrivals  the wand's arrival anchors; empty to fall back to the block
     * @param liveSpectator the wand's spectator anchor; null to fall back to the block
     * @return every problem found, in a stable order; empty when the map is valid
     */
    public static List<String> validate(EditorSelection.Selection selection, MapEditorBlockEntity editor,
                                        List<BlockPos> liveArrivals, BlockPos liveSpectator) {
        Objects.requireNonNull(selection, "selection");
        Objects.requireNonNull(editor, "editor");
        Objects.requireNonNull(liveArrivals, "liveArrivals");

        List<String> problems = new ArrayList<>();

        Optional<Box> selectionBox = selection.box();
        if (!selection.isComplete()) {
            problems.add("Select both corners with the editor wand first.");
        } else if (selection.volume() <= 0L) {
            problems.add("The selection is empty.");
        }

        Box playArea = editor.playArea();
        if (playArea != null) {
            boolean positive = playArea.maxX > playArea.minX
                    && playArea.maxY > playArea.minY
                    && playArea.maxZ > playArea.minZ;
            if (!positive) {
                problems.add("Play area must have a positive size.");
            } else if (selectionBox.isPresent() && !contains(selectionBox.get(), playArea)) {
                problems.add("Play area must be inside the selection.");
            }
        }

        BlockPos arrival = liveArrivals.isEmpty() ? editor.arrivalPos() : liveArrivals.getFirst();
        if (arrival == null) {
            problems.add("Record an arrival point.");
        }
        // Every live anchor becomes a spawn point (the first one is the primary arrival),
        // so an extra anchor outside the selection would spawn players off the map.
        List<BlockPos> effectiveAnchors = new ArrayList<>(liveArrivals);
        if (effectiveAnchors.isEmpty() && arrival != null) {
            effectiveAnchors.add(arrival);
        }
        if (selection.isComplete()) {
            boolean outside = false;
            for (BlockPos anchor : effectiveAnchors) {
                if (anchor != null && !selection.contains(anchor)) {
                    outside = true;
                    break;
                }
            }
            if (outside) {
                problems.add("Arrival point must be inside the selection.");
            }
        }

        BlockPos spectator = liveSpectator != null ? liveSpectator : editor.spectatorPos();
        if (spectator == null) {
            problems.add("Record a spectator point.");
        } else if (selection.isComplete() && !selection.contains(spectator)) {
            problems.add("Spectator point must be inside the selection.");
        }

        List<Identifier> modes = editor.modes();
        if (modes.isEmpty()) {
            problems.add("Enable at least one game mode.");
        } else if (editor.defaultMode() == null || !modes.contains(editor.defaultMode())) {
            problems.add("Default game mode must be one of the enabled modes.");
        }

        if (editor.minPlayers() < 1) {
            problems.add("Minimum players must be at least 1.");
        }
        if (editor.maxPlayers() < editor.minPlayers()) {
            problems.add("Maximum players must be at least the minimum.");
        }
        if (editor.timeOfDay() < MapVariables.KEEP_TIME) {
            problems.add("Time of day must be -1 (keep) or at least 0.");
        }

        String mapId = normalizeMapId(editor.mapId());
        if (mapId.isEmpty()) {
            problems.add("Set a map id.");
        } else if (mapId.contains("/")) {
            problems.add("Map id must be a single file name without '/'.");
        } else if (!Identifier.isPathValid(mapId)) {
            problems.add("Map id may only contain lowercase letters, digits, '_', '-' and '.'.");
        }

        return List.copyOf(problems);
    }

    public static boolean isValid(EditorSelection.Selection selection, MapEditorBlockEntity editor) {
        return validate(selection, editor).isEmpty();
    }

    /**
     * Trims an editor id and removes a trailing {@code .nbt}, since the saver appends the
     * extension itself. The result is still subject to validation.
     */
    public static String normalizeMapId(String raw) {
        String id = Objects.requireNonNullElse(raw, "").trim();
        if (id.toLowerCase(Locale.ROOT).endsWith(".nbt")) {
            id = id.substring(0, id.length() - 4).trim();
        }
        return id;
    }

    private static boolean contains(Box outer, Box inner) {
        return inner.minX >= outer.minX - EPSILON
                && inner.minY >= outer.minY - EPSILON
                && inner.minZ >= outer.minZ - EPSILON
                && inner.maxX <= outer.maxX + EPSILON
                && inner.maxY <= outer.maxY + EPSILON
                && inner.maxZ <= outer.maxZ + EPSILON;
    }
}
