# Hard rules

## Read Wathe's own code before assuming its behavior

Wathe is the mod this project extends, and its public API is thin: identifiers, block classes
and CCA components decide the real behavior. Before writing or changing anything that touches
Wathe (blocks, doors, map effects, time of day, game phases), read the shipped class.

- Jar: `~/.gradle/caches/modules-2/files-2.1/maven.modrinth/wathe/1.4.1-1.21.1/*/wathe-1.4.1-1.21.1.jar`
- Signatures: `$HOME/.local/jdk21/bin/javap -cp <jar> <fully.qualified.Class>`
- Members and resources: list them with `zipfile` in `eval`, then read the ones that matter.

Never infer an enumeration, a block family or a time preset from naming habits:
`TrainDoorBlock` (steel, jammed) and `SmallDoorBlock` (wood and glass) share
`SmallDoorBlockEntity`, and `WatheMapEffects` ships a day, sundown and night variant of each
sky effect that sets the world clock itself.

## Never run a full decompile on this machine

`./gradlew genSources` decompiles over five thousand classes with Vineflower and took more than
thirty minutes here, filling memory and swap until the desktop nearly died. Use `javap` on the
jar (above) and list archive members with `zipfile` instead; reach for bytecode only for the
classes the question is actually about.

For readable source of Wathe alone (361 classes, about two seconds, under 2 GiB), run the
Vineflower jar from the Gradle cache on the remapped jar. Write the output under
`~/.local/share/wathe-utils/`, never `/tmp`, which the system clears:

```sh
mkdir -p ~/.local/share/wathe-utils/wathe-1.4.1-src
$HOME/.local/jdk21/bin/java -Xmx1500m -jar \
  "$(ls ~/.gradle/caches/modules-2/files-2.1/org.vineflower/vineflower/1.11.1/*/vineflower-1.11.1.jar)" \
  -dgs=1 .gradle/loom-cache/remapped_mods/remapped/maven/modrinth/wathe-652de5e3/1.4.1-1.21.1/wathe-652de5e3-1.4.1-1.21.1.jar \
  ~/.local/share/wathe-utils/wathe-1.4.1-src
```

The output keeps intermediary names (`class_761`), which is still readable next to the
`javap` signatures.
