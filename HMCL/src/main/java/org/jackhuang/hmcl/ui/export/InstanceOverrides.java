/*
 * Hello Minecraft! Launcher
 * Copyright (C) 2026  huangyuhui <huanghongxun2008@126.com> and contributors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */
package org.jackhuang.hmcl.ui.export;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.glavo.nbt.io.NBTCodec;
import org.jackhuang.hmcl.modpack.modrinth.ModrinthManifest;
import org.jackhuang.hmcl.util.DigestUtils;
import org.jackhuang.hmcl.util.gson.JsonUtils;
import java.net.URI;
import org.glavo.nbt.tag.CompoundTag;
import org.glavo.nbt.tag.ListTag;
import org.glavo.nbt.tag.TagType;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.GZIPOutputStream;

/// Adds only explicitly selected overrides and public download links to a fresh pack.
@NotNullByDefault
final class InstanceOverrides {
    /// Stateless export helper.
    private InstanceOverrides() {}

    /// Keeps existing public dependency links only for files whose current bytes still match the manifest.
    private static void includePublicDownloads(FileSystem archive, Path original, Path game, Set<String> selected) throws IOException {
        if (Files.size(original) > 16L << 20) throw new IOException("整合包清单过大");
        ModrinthManifest installed;
        try (var in = Files.newInputStream(original)) {
            installed = JsonUtils.fromNonNullJsonFully(in, ModrinthManifest.class);
        }
        Path index = archive.getPath("/modrinth.index.json");
        ModrinthManifest generated;
        try (var in = Files.newInputStream(index)) {
            generated = JsonUtils.fromNonNullJsonFully(in, ModrinthManifest.class);
        }
        Map<String,ModrinthManifest.File> downloads = new LinkedHashMap<>();
        for (var file : generated.getFiles()) downloads.put(file.path(), file);
        for (var file : installed.getFiles()) {
            String relative = file.path();
            if (!selected.contains(relative) || !relative.matches("(mods/[^/]+[.]jar|(resourcepacks|shaderpacks)/[^/]+[.]zip)")
                    || relative.chars().anyMatch(c -> c < 32 || "<>:\"\\|?*".indexOf(c) >= 0)) continue;
            Path local = game.resolve(relative);
            if (!Files.isDirectory(local.getParent(), LinkOption.NOFOLLOW_LINKS)
                    || !Files.isRegularFile(local, LinkOption.NOFOLLOW_LINKS)
                    || Files.size(local) != file.fileSize()) continue;
            List<String> urls = file.downloads().stream().filter(InstanceOverrides::publicDownload).toList();
            if (urls.isEmpty()) continue;
            String hash = file.hashes().get("sha512");
            if (hash == null || !hash.matches("(?i)[a-f0-9]{128}")
                    || !hash.equalsIgnoreCase(DigestUtils.digestToString("SHA-512", local))) continue;
            Map<String,String> env = new HashMap<>();
            if (file.env() != null) file.env().forEach((side, value) -> {
                if (Set.of("client", "server").contains(side)
                        && Set.of("required", "optional", "unsupported").contains(value)) env.put(side, value);
            });
            // An omitted environment means both sides. When present, the index must specify a client policy.
            if (file.env() != null && !env.containsKey("client")) continue;
            downloads.put(relative, new ModrinthManifest.File(relative, Map.of("sha512", hash),
                    file.env() == null ? null : env, urls, file.fileSize()));
            Files.deleteIfExists(archive.getPath("/client-overrides").resolve(relative));
        }
        var result = new ModrinthManifest("minecraft", 1, generated.getVersionId(), generated.getName(), "",
                List.copyOf(downloads.values()), generated.getDependencies());
        Files.writeString(index, JsonUtils.GSON.toJson(result));
    }

    /// Excludes private endpoints, credentials, signed query strings and unsupported CDN domains.
    private static boolean publicDownload(String url) {
        try {
            URI uri = URI.create(url);
            return "https".equals(uri.getScheme()) && uri.getHost() != null
                    && Set.of("cdn.modrinth.com", "edge.forgecdn.net", "mediafilez.forgecdn.net").contains(uri.getHost())
                    && uri.getUserInfo() == null && uri.getQuery() == null && uri.getFragment() == null
                    && uri.getPort() == -1;
        } catch (IllegalArgumentException invalid) {
            return false;
        }
    }

    /// Adds overrides to the temporary pack without modifying game files.
    static void add(Path pack, Path versionRoot, Path game, boolean settings, @Nullable Path world,
                    InstanceExecutable.Contents contents) throws IOException {
        add(pack,versionRoot,game,settings,world,contents,true);
    }

    static void add(Path pack, Path versionRoot, Path game, boolean settings, @Nullable Path world,
                    InstanceExecutable.Contents contents, boolean downloads) throws IOException {
        add(pack, versionRoot, game, settings, world, contents, downloads, null,
                new ExportProgress(false, false, world != null, !downloads));
    }

    static void add(Path pack, Path versionRoot, Path game, boolean settings, @Nullable Path world,
                    InstanceExecutable.Contents contents, boolean downloads, @Nullable String language,
                    ExportProgress progress) throws IOException {
        Path index = versionRoot.resolve("modrinth.index.json");
        boolean hasIndex = downloads && Files.isRegularFile(index, LinkOption.NOFOLLOW_LINKS);
        boolean hasScreenshots = contents.files().stream().anyMatch(path -> path.startsWith("screenshots/"));
        boolean hasOverrides = language != null || settings || world != null || contents.sodium() || contents.servers() || hasScreenshots;
        if (!hasIndex && !hasOverrides) return;
        try (var archive = FileSystems.newFileSystem(pack)) {
            if (hasIndex) includePublicDownloads(archive, index, game, contents.files());
            if (!hasOverrides) return;
            Path overrides = Files.createDirectories(archive.getPath("/client-overrides"));
            if (settings) writeOptions(game.resolve("options.txt"), overrides.resolve("options.txt"));
            if (world != null) writeWorld(Objects.requireNonNull(world.getParent()), world, overrides, progress);
            if (contents.sodium()) writeSodium(game, overrides);
            if (contents.servers()) writeServers(game.resolve("servers.dat"), overrides.resolve("servers.dat"));
            if (hasScreenshots) writeScreenshots(game, overrides, contents.files());
            if (language != null) {
                progress.phase("正在设置游戏语言 · " + language);
                GameLanguages.initialize(overrides.resolve("options.txt"), language);
            }
        }
    }

    /// Copies only selected PNG screenshots from the current instance, never following links.
    private static void writeScreenshots(Path game, Path overrides, Set<String> selected) throws IOException {
        Path folder = game.resolve("screenshots");
        if (!Files.isDirectory(folder, LinkOption.NOFOLLOW_LINKS)) throw new IOException("截图目录已变更");
        Path target = Files.createDirectories(overrides.resolve("screenshots"));
        long total = 0;
        for (String relative : selected) {
            if (!relative.startsWith("screenshots/")) continue;
            Path name = Path.of(relative.substring("screenshots/".length()));
            if (name.getNameCount() != 1 || !name.toString().toLowerCase(Locale.ROOT).endsWith(".png"))
                throw new IOException("无效的截图名称");
            Path source = folder.resolve(name);
            if (!Files.isRegularFile(source, LinkOption.NOFOLLOW_LINKS) || (total += Files.size(source)) > (512L << 20))
                throw new IOException("截图已变更或超过大小限制");
            Files.copy(source, target.resolve(name.toString()), LinkOption.NOFOLLOW_LINKS);
        }
    }

    /// Keeps only known Boolean and numeric Sodium performance settings; unknown values are excluded.
    private static void writeSodium(Path game, Path overrides) throws IOException {
        Path config = game.resolve("config");
        Path file = config.resolve("sodium-options.json");
        if (!Files.isDirectory(config, LinkOption.NOFOLLOW_LINKS)
                || !Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) || Files.size(file) > (1L << 20))
            throw new IOException("Sodium 设置已变更或过大");
        JsonElement root = JsonParser.parseString(Files.readString(file));
        if (!root.isJsonObject()) throw new IOException("无效的 Sodium 设置");
        JsonObject filtered = new JsonObject();
        copySettings(root.getAsJsonObject(), filtered, "performance", Set.of("chunk_builder_threads",
                "always_defer_chunk_updates", "animate_only_visible_textures", "use_entity_culling",
                "use_fog_occlusion", "use_block_face_culling", "use_compact_vertex_format"));
        copySettings(root.getAsJsonObject(), filtered, "advanced", Set.of("use_advanced_staging_buffers",
                "cpu_render_ahead_limit"));
        copySettings(root.getAsJsonObject(), filtered, "quality", Set.of("enable_vignette", "use_quad_normals_for_shading"));
        if (!filtered.isEmpty()) Files.writeString(Files.createDirectories(overrides.resolve("config"))
                .resolve("sodium-options.json"), JsonUtils.GSON.toJson(filtered), StandardOpenOption.CREATE_NEW);
    }

    /// Copies known primitive settings without retaining any strings or unrecognized fields.
    private static void copySettings(JsonObject input, JsonObject output, String group, Set<String> fields) {
        @Nullable JsonElement source = input.get(group);
        if (source == null || !source.isJsonObject()) return;
        JsonObject values = new JsonObject();
        for (String name : fields) {
            @Nullable JsonElement item = source.getAsJsonObject().get(name);
            if (item != null && item.isJsonPrimitive()) {
                var value = item.getAsJsonPrimitive();
                if (value.isBoolean() || value.isNumber() && value.getAsString().matches("[0-9]{1,4}"))
                    values.add(name, value);
            }
        }
        if (!values.isEmpty()) output.add(group, values);
    }

    /// Re-encodes only recognized server names and host:port fields; icons and custom metadata are excluded.
    private static void writeServers(Path source, Path target) throws IOException {
        if (!Files.isRegularFile(source, LinkOption.NOFOLLOW_LINKS) || Files.size(source) > (4L << 20))
            throw new IOException("服务器列表已变更或过大");
        CompoundTag from = NBTCodec.of().readTag(source, TagType.COMPOUND);
        var filtered = new ListTag<>(TagType.COMPOUND);
        if (!(from.get("servers") instanceof ListTag<?> servers)) throw new IOException("无效的服务器列表");
        for (var item : servers) {
            if (!(item instanceof CompoundTag server)) continue;
            String name = server.getStringOrEmpty("name");
            String address = server.getStringOrEmpty("ip");
            if (name.isBlank() || name.length() > 128 || name.chars().anyMatch(Character::isISOControl)
                    || address.length() > 255
                    || !address.matches("(?:[A-Za-z0-9._-]+|\\[[0-9A-Fa-f:.]+\\])(?::[0-9]{1,5})?"))
                continue;
            filtered.addTag(new CompoundTag().addString("name", name).addString("ip", address));
        }
        try (var output = Files.newOutputStream(target, StandardOpenOption.CREATE_NEW)) {
            NBTCodec.of().writeTag(output, new CompoundTag().addTag("servers", filtered));
        }
    }

    /// Allows numeric and boolean graphics/audio settings only, excluding account and server fields.
    private static void writeOptions(Path source, Path target) throws IOException {
        if (!Files.isRegularFile(source, LinkOption.NOFOLLOW_LINKS)) return;
        if (Files.size(source) > 1024 * 1024) throw new IOException("options.txt 超出大小限制");
        List<String> selected = new ArrayList<>();
        Set<String> keys = Set.of("version", "renderDistance", "simulationDistance", "guiScale",
                "fov", "gamma", "fullscreen", "enableVsync", "maxFps", "bobView", "entityShadows",
                "graphicsMode", "particles", "soundCategory_master", "soundCategory_music");
        for (String line : Files.readAllLines(source)) {
            int separator = line.indexOf(':');
            if (separator > 0 && keys.contains(line.substring(0, separator))
                    && line.substring(separator + 1).matches("true|false|-?[0-9]{1,9}(?:[.][0-9]{1,16})?"))
                selected.add(line);
        }
        if (!selected.isEmpty()) Files.write(target, selected, StandardOpenOption.CREATE_NEW);
    }

    /// Copies region files and public world metadata. Personal inventories, UUIDs, player files and logs are omitted.
    private static void writeWorld(Path saves, Path selected, Path overrides, ExportProgress progress) throws IOException {
        Path world = selected.toAbsolutePath().normalize();
        if (!Objects.equals(world.getParent(), saves.toAbsolutePath().normalize())
                || !InstanceExecutable.discoverWorlds(saves).contains(world.getFileName().toString())
                || !Files.isDirectory(saves, LinkOption.NOFOLLOW_LINKS)
                || !Files.isDirectory(world, LinkOption.NOFOLLOW_LINKS))
            throw new IOException("请选择当前实例 saves 下的存档目录");
        Path source = world.resolve("level.dat");
        if (!Files.isRegularFile(source, LinkOption.NOFOLLOW_LINKS) || Files.size(source) > 4L << 20)
            throw new IOException("无效的 level.dat");
        CompoundTag level = NBTCodec.of().readTag(source, TagType.COMPOUND);
        if (!(level.get("Data") instanceof CompoundTag data)) throw new IOException("无效的世界数据");
        CompoundTag publicData = new CompoundTag();
        for (String key : List.of("DataVersion", "Version", "version", "RandomSeed", "WorldGenSettings",
                "SpawnX", "SpawnY", "SpawnZ", "Time", "DayTime", "Difficulty", "GameType", "LastPlayed"))
            if (data.get(key) != null) publicData.addTag(key, data.get(key).clone());
        String worldName = world.getFileName().toString();
        publicData.addString("LevelName", worldName);
        Path destination = Files.createDirectories(overrides.resolve("saves").resolve(worldName));
        try (var gzip = new GZIPOutputStream(Files.newOutputStream(destination.resolve("level.dat")))) {
            NBTCodec.of().writeTag(gzip, new CompoundTag().addTag("Data", publicData));
        }
        long bytes = 0;
        int count = 0;
        for (String dimension : List.of("", "DIM-1", "DIM1")) {
            Path dim = world.resolve(dimension);
            Path regions = dim.resolve("region");
            if (!Files.isDirectory(dim, LinkOption.NOFOLLOW_LINKS) || !Files.isDirectory(regions, LinkOption.NOFOLLOW_LINKS))
                continue;
            Path target = Files.createDirectories(destination.resolve(dimension).resolve("region"));
            try (var files = Files.newDirectoryStream(regions)) {
                for (Path file : files) {
                    String name = file.getFileName().toString();
                    if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)
                            || !name.matches("r[.]-?[0-9]+[.]-?[0-9]+[.]mc[ar]")) continue;
                    bytes += Files.size(file);
                    if (bytes > 1L << 30 || ++count > 10000) throw new IOException("存档超过导出限制");
                    try (var stream = Files.newOutputStream(target.resolve(name), StandardOpenOption.CREATE_NEW)) {
                        progress.copy("saves/" + worldName + "/" + name, file, stream);
                    }
                }
            }
        }
    }
}
