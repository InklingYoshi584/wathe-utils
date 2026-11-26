package online.inklingyoshi.wathe_utils.editor;

import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import online.inklingyoshi.wathe_utils.block.entity.MapEditorBlockEntity;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * Save-time checks for map editor content. Every problem is returned so the caller can
 * list all of them at once; an empty list means the map can be saved.
 */
public final class MapValidation {

    private MapValidation() {
    }

    /**
     * Validates the editor block's selection, anchors and settings. Everything is read
     * from the block entity: the wand writes the document directly, so there is no
     * per-player state to merge in.
     *
     * @return every problem found, in a stable order; empty when the map is valid
     */
    public static List<String> validate(EditorSelection.Selection selection, MapEditorBlockEntity editor) {
        Objects.requireNonNull(selection, "selection");
        Objects.requireNonNull(editor, "editor");

        List<String> problems = new ArrayList<>();

        if (!selection.isComplete()) {
            problems.add("Select both corners with the editor wand first.");
        } else if (selection.volume() <= 0L) {
            problems.add("The selection is empty.");
        }

        // Every recorded anchor becomes a spawn point (the first one is the primary
        // arrival), so an anchor outside the selection would spawn players off the map.
        List<BlockPos> arrivals = editor.arrivals();
        if (arrivals.isEmpty()) {
            problems.add("Record an arrival point.");
        } else if (selection.isComplete()) {
            boolean outside = false;
            for (BlockPos anchor : arrivals) {
                if (anchor != null && !selection.contains(anchor)) {
                    outside = true;
                    break;
                }
            }
            if (outside) {
                problems.add("Arrival point must be inside the selection.");
            }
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
}
