package org.jackhuang.hmcl.ui.export;

import org.glavo.nbt.io.NBTCodec;
import org.glavo.nbt.tag.CompoundTag;
import org.glavo.nbt.tag.ListTag;
import org.glavo.nbt.tag.TagType;
import org.jetbrains.annotations.NotNullByDefault;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.*;
import java.util.Map;
import java.util.Set;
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
        InstanceOverrides.add(pack, game, game, true, source,
                new InstanceExecutable.Contents("fixture", "1", Set.of("mods/demo.jar"), false, false));
        try (var zip = FileSystems.newFileSystem(pack)) {
            Path root = zip.getPath("/client-overrides");
            assertFalse(Files.exists(root.resolve("mods/demo.jar")));
            String exported = Files.readString(zip.getPath("/modrinth.index.json"));
            assertTrue(exported.contains(hash));
            var parsed = org.jackhuang.hmcl.util.gson.JsonUtils.GSON.fromJson(exported,
                    org.jackhuang.hmcl.modpack.modrinth.ModrinthManifest.class);
            assertNull(parsed.getFiles().get(0).env());
            assertEquals("guiScale:3", Files.readString(root.resolve("options.txt")).strip());
            Path world = root.resolve("saves/中文 world");
            assertEquals("TERRAIN", Files.readString(world.resolve("region/r.0.-1.mca")));
            assertFalse(Files.exists(world.resolve("playerdata")));
            assertFalse(Files.exists(world.resolve("session.lock")));
            var data = (CompoundTag) NBTCodec.of().readTag(world.resolve("level.dat"), TagType.COMPOUND).get("Data");
            assertNull(data.get("Player"));
            assertEquals(64, data.getInt("SpawnY"));
        }
    }

    /// Unselected public downloads must not be restored from the installed manifest.
    @Test
    void skipsUnselectedFilesAndSanitizesOptInMetadata(@TempDir Path game) throws Exception {
        Path download = Files.createDirectories(game.resolve("resourcepacks")).resolve("unchecked.zip");
        Files.writeString(download, "fixture");
        String hash = org.jackhuang.hmcl.util.DigestUtils.digestToString("SHA-512", download);
        String manifest = """
                {"game":"minecraft","formatVersion":1,"versionId":"1","name":"fixture",
                 "dependencies":{"minecraft":"1.21.1"},"files":[%s]}
                """;
        var entry = """
                {"path":"resourcepacks/unchecked.zip","fileSize":7,"hashes":{"sha512":"%s"},
                 "downloads":["https://cdn.modrinth.com/data/fixture/unchecked.zip"]}
                """.formatted(hash);
        Files.writeString(game.resolve("modrinth.index.json"), manifest.formatted(entry));
        Path pictures = Files.createDirectories(game.resolve("screenshots"));
        Files.writeString(pictures.resolve("checked.png"), "checked");
        Files.writeString(pictures.resolve("unchecked.png"), "unchecked");
        Path config = Files.createDirectories(game.resolve("config"));
        Files.writeString(config.resolve("sodium-options.json"),
                "{\"performance\":{\"chunk_builder_threads\":4,\"accessToken\":\"PRIVATE\"}}");
        try (var out = Files.newOutputStream(game.resolve("servers.dat"))) {
            var servers = new ListTag<>(TagType.COMPOUND);
            servers.addTag(new CompoundTag().addString("name", "Public").addString("ip", "example.org:25565")
                    .addString("token", "PRIVATE"));
            NBTCodec.of().writeTag(out, new CompoundTag().addTag("servers", servers));
        }
        Path pack = game.resolve("pack.mrpack");
        try (var zip = FileSystems.newFileSystem(pack, Map.of("create", "true"))) {
            Files.writeString(zip.getPath("/modrinth.index.json"), manifest.formatted(""));
        }
        InstanceOverrides.add(pack, game, game, false, null,
                new InstanceExecutable.Contents("fixture", "1", Set.of("screenshots/checked.png"), true, true));
        try (var zip = FileSystems.newFileSystem(pack)) {
            assertFalse(Files.readString(zip.getPath("/modrinth.index.json")).contains("unchecked.zip"));
            Path root = zip.getPath("/client-overrides");
            assertEquals("checked", Files.readString(root.resolve("screenshots/checked.png")));
            assertFalse(Files.exists(root.resolve("screenshots/unchecked.png")));
            String sodium = Files.readString(root.resolve("config/sodium-options.json"));
            assertTrue(sodium.contains("chunk_builder_threads"));
            assertFalse(sodium.contains("PRIVATE"));
            var tag = NBTCodec.of().readTag(root.resolve("servers.dat"), TagType.COMPOUND).get("servers");
            var server = (CompoundTag) ((ListTag<?>) tag).iterator().next();
            assertEquals("example.org:25565", server.getString("ip"));
            assertNull(server.get("token"));
        }
    }
}
