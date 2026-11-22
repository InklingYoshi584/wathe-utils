package online.inklingyoshi.wathe_utils.client;

import net.minecraft.util.math.BlockPos;
import online.inklingyoshi.wathe_utils.network.MapEditorState;

/** Latest editor state received from the server, keyed by the save block position. */
public final class EditorClientState {
    private static BlockPos pos;
    private static MapEditorState state;

    private EditorClientState() {
    }

    public static void accept(BlockPos blockPos, MapEditorState editorState) {
        pos = blockPos == null ? null : blockPos.toImmutable();
        state = editorState;
    }

    public static MapEditorState get(BlockPos blockPos) {
        return blockPos != null && blockPos.equals(pos) ? state : null;
    }

    public static void clear(BlockPos blockPos) {
        if (blockPos != null && blockPos.equals(pos)) {
            pos = null;
            state = null;
        }
    }

    public static void clearAll() {
        pos = null;
        state = null;
    }
}
