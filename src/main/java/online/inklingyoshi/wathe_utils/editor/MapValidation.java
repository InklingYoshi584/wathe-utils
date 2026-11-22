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
     * Validates the player's selection together with the save block's settings.
     *
     * @return every problem found, in a stable order; empty when the map is valid
     */
    public static List<String> validate(EditorSelection.Selection selection, MapEditorBlockEntity editor) {
        Objects.requireNonNull(selection, "selection");
        Objects.requireNonNull(editor, "editor");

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

        BlockPos arrival = editor.arrivalPos();
        if (arrival == null) {
            problems.add("Record an arrival point.");
        } else if (selection.isComplete() && !selection.contains(arrival)) {
            problems.add("Arrival point must be inside the selection.");
        }

        BlockPos spectator = editor.spectatorPos();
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
