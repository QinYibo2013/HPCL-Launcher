package org.jackhuang.hmcl.ui.export;

import org.glavo.nbt.io.NBTCodec;
import org.glavo.nbt.tag.CompoundTag;
import org.glavo.nbt.tag.TagType;
import org.jetbrains.annotations.NotNullByDefault;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.*;
import java.util.Map;
import java.util.zip.GZIPOutputStream;

import static org.junit.jupiter.api.Assertions.*;

/// Exercises the privacy boundary for explicitly enabled options and saves.
@NotNullByDefault
class InstanceOverridesTest {
    /// Personal settings and player NBT must never be copied alongside terrain.
    @Test
    void exportsSelectedSettingsAndPublicWorld(@TempDir Path game) throws Exception {
        Path source = Files.createDirectories(game.resolve("saves/中文 world"));
        Files.writeString(game.resolve("options.txt"), "guiScale:3\nlastServer:SECRET\ngamma:SECRET\n");
        Files.writeString(source.resolve("session.lock"), "PRIVATE");
        Files.createDirectories(source.resolve("playerdata"));
        Files.writeString(source.resolve("playerdata/id.dat"), "PRIVATE");
        Path regions = Files.createDirectories(source.resolve("region"));
        Files.writeString(regions.resolve("r.0.-1.mca"), "TERRAIN");
        try (var out = new GZIPOutputStream(Files.newOutputStream(source.resolve("level.dat")))) {
            NBTCodec.of().writeTag(out, new CompoundTag().addTag("Data", new CompoundTag()
                    .addString("LevelName", "PRIVATE").addTag("Player", new CompoundTag()).addInt("SpawnY", 64)));
        }
        Path mod = Files.createDirectories(game.resolve("mods")).resolve("demo.jar");
        Files.writeString(mod, "fixture");
        String hash = org.jackhuang.hmcl.util.DigestUtils.digestToString("SHA-512", mod);
        String manifest = """
                {"game":"minecraft","formatVersion":1,"versionId":"1","name":"fixture",
                 "dependencies":{"minecraft":"1.21.1"},"files":[%s]}
                """;
        String entry = """
                {"path":"mods/demo.jar","fileSize":7,"hashes":{"sha512":"%s"},
                 "downloads":["https://cdn.modrinth.com/data/fixture/demo.jar"]}
                """.formatted(hash);
        Files.writeString(game.resolve("modrinth.index.json"), manifest.formatted(entry));
        Path pack = game.resolve("pack.mrpack");
        try (var zip = FileSystems.newFileSystem(pack, Map.of("create", "true"))) {
            Files.writeString(zip.getPath("/modrinth.index.json"), manifest.formatted(""));
            Files.copy(mod, Files.createDirectories(zip.getPath("/client-overrides/mods")).resolve("demo.jar"));
        }
        InstanceOverrides.add(pack, game, game, true, source);
        try (var zip = FileSystems.newFileSystem(pack)) {
            Path root = zip.getPath("/client-overrides");
            assertFalse(Files.exists(root.resolve("mods/demo.jar")));
            assertTrue(Files.readString(zip.getPath("/modrinth.index.json")).contains(hash));
            assertEquals("guiScale:3", Files.readString(root.resolve("options.txt")).strip());
            Path world = root.resolve("saves/Exported World");
            assertEquals("TERRAIN", Files.readString(world.resolve("region/r.0.-1.mca")));
            assertFalse(Files.exists(world.resolve("playerdata")));
            assertFalse(Files.exists(world.resolve("session.lock")));
            var data = (CompoundTag) NBTCodec.of().readTag(world.resolve("level.dat"), TagType.COMPOUND).get("Data");
            assertNull(data.get("Player"));
            assertEquals(64, data.getInt("SpawnY"));
        }
    }
}
