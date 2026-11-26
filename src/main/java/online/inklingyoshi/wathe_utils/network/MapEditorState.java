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
 * slots. Rooms are included because they have no slot backing. The icon and background
 * image bytes are capped so a malformed packet cannot allocate an unbounded array.
 *
 * <p>The selection, arrivals and spectator anchor live in the block entity and are owned
 * by the wand, so they are readouts here: {@code arrivalCount}, {@code spectator} and
 * {@code hasSelection} are sent to the screen but never written back by
 * {@link #applyTo(MapEditorBlockEntity)}.
 */
public record MapEditorState(
        String mapId,
        String mapName,
        String author,
        String iconPath,
        int color,
        int textColor,
        int fallbackColor,
        String blurhash,
        byte[] iconBytes,
        byte[] backgroundBytes,
        int minPlayers,
        int maxPlayers,
        int timeOfDay,
        String modesCsv,
        String defaultMode,
        List<String> rooms,
        String mapEffect,
        boolean steelDoorsLocked,
        int arrivalCount,
        BlockPos spectator,
        boolean hasSelection
) {
    private static final int MAX_STRING = 4096;
    private static final int MAX_ROOMS = 65536;
    private static final int MAX_ICON_BYTES = 256 * 1024;
    private static final int MAX_BACKGROUND_BYTES = 512 * 1024;
    private static final int MAX_BLURHASH = 128;
    private static final byte[] EMPTY_BYTES = new byte[0];

    public MapEditorState {
        mapId = Objects.requireNonNullElse(mapId, "");
        mapName = Objects.requireNonNullElse(mapName, "");
        author = Objects.requireNonNullElse(author, "");
        iconPath = Objects.requireNonNullElse(iconPath, "");
        blurhash = Objects.requireNonNullElse(blurhash, "");
        if (blurhash.length() > MAX_BLURHASH) {
            throw new IllegalArgumentException("Editor blurhash exceeds " + MAX_BLURHASH + " characters");
        }
        iconBytes = iconBytes == null || iconBytes.length == 0 ? EMPTY_BYTES : iconBytes;
        if (iconBytes.length > MAX_ICON_BYTES) {
            throw new IllegalArgumentException("Editor icon exceeds " + MAX_ICON_BYTES + " bytes");
        }
        backgroundBytes = backgroundBytes == null || backgroundBytes.length == 0 ? EMPTY_BYTES : backgroundBytes;
        if (backgroundBytes.length > MAX_BACKGROUND_BYTES) {
            throw new IllegalArgumentException("Editor background exceeds " + MAX_BACKGROUND_BYTES + " bytes");
        }
        modesCsv = Objects.requireNonNullElse(modesCsv, "");
        defaultMode = Objects.requireNonNullElse(defaultMode, "");
        rooms = rooms == null ? List.of()
                : rooms.stream().filter(Objects::nonNull).toList();
        mapEffect = Objects.requireNonNullElse(mapEffect, "");
        arrivalCount = Math.max(0, arrivalCount);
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
                editor.textColor(),
                editor.fallbackColor(),
                editor.blurhash(),
                editor.iconBytes(),
                editor.backgroundBytes(),
                editor.minPlayers(),
                editor.maxPlayers(),
                editor.timeOfDay(),
                modes.toString(),
                editor.defaultMode() == null ? "" : editor.defaultMode().toString(),
                editor.rooms(),
                editor.mapEffect().toString(),
                editor.steelDoorsLocked(),
                editor.arrivals().size(),
                editor.spectatorPos(),
                editor.selectionA() != null && editor.selectionB() != null);
    }

    /** Applies the screen's values to the block entity draft. Items are not touched. */
    public void applyTo(MapEditorBlockEntity editor) {
        editor.setMapId(mapId);
        editor.setMapName(mapName);
        editor.setAuthor(author);
        editor.setIconPath(iconPath);
        editor.setColor(color);
        editor.setTextColor(textColor);
        editor.setFallbackColor(fallbackColor);
        editor.setBlurhash(blurhash);
        editor.setIconBytes(iconBytes);
        editor.setBackgroundBytes(backgroundBytes);
        editor.setMinPlayers(minPlayers);
        editor.setMaxPlayers(maxPlayers);
        editor.setTimeOfDay(timeOfDay);
        editor.setModes(parseModes(modesCsv));
        editor.setDefaultMode(parseIdentifier(defaultMode));
        editor.setRooms(rooms);
        editor.setMapEffect(parseIdentifier(mapEffect));
        editor.setSteelDoorsLocked(steelDoorsLocked);
    }

    public void write(PacketByteBuf buf) {
        buf.writeString(mapId, MAX_STRING);
        buf.writeString(mapName, MAX_STRING);
        buf.writeString(author, MAX_STRING);
        buf.writeString(iconPath, MAX_STRING);
        buf.writeInt(color);
        buf.writeInt(textColor);
        buf.writeInt(fallbackColor);
        buf.writeString(blurhash, MAX_BLURHASH);
        writeBytes(buf, iconBytes);
        writeBytes(buf, backgroundBytes);
        buf.writeInt(minPlayers);
        buf.writeInt(maxPlayers);
        buf.writeInt(timeOfDay);
        buf.writeString(modesCsv, MAX_STRING);
        buf.writeString(defaultMode, MAX_STRING);
        buf.writeVarInt(rooms.size());
        for (String room : rooms) {
            buf.writeString(room, MAX_STRING);
        }
        buf.writeString(mapEffect, MAX_STRING);
        buf.writeBoolean(steelDoorsLocked);
        buf.writeInt(arrivalCount);
        writePos(buf, spectator);
        buf.writeBoolean(hasSelection);
    }

    public static MapEditorState read(PacketByteBuf buf) {
        return new MapEditorState(
                buf.readString(MAX_STRING),
                buf.readString(MAX_STRING),
                buf.readString(MAX_STRING),
                buf.readString(MAX_STRING),
                buf.readInt(),
                buf.readInt(),
                buf.readInt(),
                buf.readString(MAX_BLURHASH),
                readBytes(buf, MAX_ICON_BYTES, "icon"),
                readBytes(buf, MAX_BACKGROUND_BYTES, "background"),
                buf.readInt(),
                buf.readInt(),
                buf.readInt(),
                buf.readString(MAX_STRING),
                buf.readString(MAX_STRING),
                readRooms(buf),
                buf.readString(MAX_STRING),
                buf.readBoolean(),
                buf.readInt(),
                readPos(buf),
                buf.readBoolean());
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

    private static void writeBytes(PacketByteBuf buf, byte[] bytes) {
        buf.writeVarInt(bytes.length);
        buf.writeBytes(bytes);
    }

    private static byte[] readBytes(PacketByteBuf buf, int maxLength, String what) {
        int length = buf.readVarInt();
        if (length < 0 || length > maxLength) {
            throw new DecoderException("Editor " + what + " is too large: " + length + " bytes");
        }
        byte[] bytes = new byte[length];
        buf.readBytes(bytes);
        return bytes;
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
