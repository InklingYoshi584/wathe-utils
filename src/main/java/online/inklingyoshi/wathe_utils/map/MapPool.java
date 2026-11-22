package online.inklingyoshi.wathe_utils.map;

import net.minecraft.util.Identifier;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface MapPool {

    Optional<MapDefinition> get(Identifier id);

    Collection<MapDefinition> all();

    /**
     * Maps listed in the server config's enabledMaps. Empty means the queue system must
     * fall back to Wathe's autostart.
     */
    List<MapDefinition> enabled();

    void reload();
}
