package online.inklingyoshi.wathe_utils.network;

import io.netty.handler.codec.DecoderException;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import online.inklingyoshi.wathe_utils.block.entity.MapEditorBlockEntity;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Editor fields exchanged between the save block and its screen. The role item lists are
 * not part of this record: they are synchronized separately through the screen handler
 * slots. Rooms are included because they have no slot backing.
 */
public record MapEditorState(
        String mapId,
        String mapName,
        String author,
        String iconPath,
        int color,
        boolean isStatic,
        BlockPos arrival,
        BlockPos spectator,
        boolean playAreaFromSelection,
        int minPlayers,
        int maxPlayers,
        int timeOfDay,
        String modesCsv,
        String defaultMode,
        List<String> rooms
) {
    private static final int MAX_STRING = 4096;
    private static final int MAX_ROOMS = 65536;

    public MapEditorState {
        mapId = Objects.requireNonNullElse(mapId, "");
        mapName = Objects.requireNonNullElse(mapName, "");
        author = Objects.requireNonNullElse(author, "");
        iconPath = Objects.requireNonNullElse(iconPath, "");
        modesCsv = Objects.requireNonNullElse(modesCsv, "");
        defaultMode = Objects.requireNonNullElse(defaultMode, "");
        rooms = rooms == null ? List.of()
                : rooms.stream().filter(Objects::nonNull).toList();
    }

    public static MapEditorState from(MapEditorBlockEntity editor) {
        StringBuilder modes = new StringBuilder();
        for (Identifier mode : editor.modes()) {
            if (modes.length() > 0) modes.append(',');
            modes.append(mode);
        }
        return new MapEditorState(
                editor.mapId(),
                editor.mapName(),
                editor.author(),
                editor.iconPath(),
                editor.color(),
                editor.isStatic(),
                editor.arrivalPos(),
                editor.spectatorPos(),
                editor.playArea() == null,
                editor.minPlayers(),
                editor.maxPlayers(),
                editor.timeOfDay(),
                modes.toString(),
                editor.defaultMode() == null ? "" : editor.defaultMode().toString(),
                editor.rooms());
    }

    /** Applies the screen's values to the block entity draft. Items are not touched. */
    public void applyTo(MapEditorBlockEntity editor) {
        editor.setMapId(mapId);
        editor.setMapName(mapName);
        editor.setAuthor(author);
        editor.setIconPath(iconPath);
        editor.setColor(color);
        editor.setStatic(isStatic);
        editor.setArrivalPos(arrival);
        editor.setSpectatorPos(spectator);
        if (playAreaFromSelection) {
            editor.setPlayArea(null);
        }
        editor.setMinPlayers(minPlayers);
        editor.setMaxPlayers(maxPlayers);
        editor.setTimeOfDay(timeOfDay);
        editor.setModes(parseModes(modesCsv));
        editor.setDefaultMode(parseIdentifier(defaultMode));
        editor.setRooms(rooms);
    }

    public void write(PacketByteBuf buf) {
        buf.writeString(mapId, MAX_STRING);
        buf.writeString(mapName, MAX_STRING);
        buf.writeString(author, MAX_STRING);
        buf.writeString(iconPath, MAX_STRING);
        buf.writeInt(color);
        buf.writeBoolean(isStatic);
        writePos(buf, arrival);
        writePos(buf, spectator);
        buf.writeBoolean(playAreaFromSelection);
        buf.writeInt(minPlayers);
        buf.writeInt(maxPlayers);
        buf.writeInt(timeOfDay);
        buf.writeString(modesCsv, MAX_STRING);
        buf.writeString(defaultMode, MAX_STRING);
        buf.writeVarInt(rooms.size());
        for (String room : rooms) {
            buf.writeString(room, MAX_STRING);
        }
    }

    public static MapEditorState read(PacketByteBuf buf) {
        return new MapEditorState(
                buf.readString(MAX_STRING),
                buf.readString(MAX_STRING),
                buf.readString(MAX_STRING),
                buf.readString(MAX_STRING),
                buf.readInt(),
                buf.readBoolean(),
                readPos(buf),
                readPos(buf),
                buf.readBoolean(),
                buf.readInt(),
                buf.readInt(),
                buf.readInt(),
                buf.readString(MAX_STRING),
                buf.readString(MAX_STRING),
                readRooms(buf));
    }

    private static List<String> readRooms(PacketByteBuf buf) {
        int count = buf.readVarInt();
        if (count < 0 || count > MAX_ROOMS) {
            throw new DecoderException("Too many editor rooms: " + count);
        }
        List<String> rooms = new ArrayList<>(Math.min(count, 64));
        for (int i = 0; i < count; i++) {
            rooms.add(buf.readString(MAX_STRING));
        }
        return rooms;
    }

    private static void writePos(PacketByteBuf buf, BlockPos pos) {
        buf.writeBoolean(pos != null);
        if (pos != null) buf.writeBlockPos(pos);
    }

    private static BlockPos readPos(PacketByteBuf buf) {
        return buf.readBoolean() ? buf.readBlockPos() : null;
    }

    private static List<Identifier> parseModes(String csv) {
        List<Identifier> modes = new ArrayList<>();
        for (String part : csv.split(",")) {
            Identifier id = parseIdentifier(part);
            if (id != null) modes.add(id);
        }
        return modes;
    }

    private static Identifier parseIdentifier(String raw) {
        String trimmed = raw == null ? "" : raw.trim();
        return trimmed.isEmpty() ? null : Identifier.tryParse(trimmed);
    }
}
