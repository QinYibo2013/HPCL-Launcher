package org.jackhuang.hmcl.ui.export;

import org.glavo.nbt.io.NBTCodec;
import org.jackhuang.hmcl.modpack.modrinth.ModrinthManifest;
import org.jackhuang.hmcl.util.DigestUtils;
import org.jackhuang.hmcl.util.gson.JsonUtils;
import java.net.URI;
import org.glavo.nbt.tag.CompoundTag;
import org.glavo.nbt.tag.TagType;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.GZIPOutputStream;

/// Adds explicitly selected, limited game settings and one public overworld to a fresh pack.
@NotNullByDefault
final class InstanceOverrides {
    /// Stateless export helper.
    private InstanceOverrides() {}

    /// Keeps existing public dependency links only for files whose current bytes still match the manifest.
    private static void includePublicDownloads(FileSystem archive, Path original, Path game) throws IOException {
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
        for (var file : generated.getFiles()) downloads.put(file.getPath(), file);
        for (var file : installed.getFiles()) {
            String relative = file.getPath();
            if (!relative.matches("(mods/[^/]+[.]jar|(resourcepacks|shaderpacks)/[^/]+[.]zip)")
                    || relative.chars().anyMatch(c -> c < 32 || "<>:\"\\|?*".indexOf(c) >= 0)) continue;
            Path local = game.resolve(relative);
            if (!Files.isDirectory(local.getParent(), LinkOption.NOFOLLOW_LINKS)
                    || !Files.isRegularFile(local, LinkOption.NOFOLLOW_LINKS)
                    || Files.size(local) != file.getFileSize()) continue;
            List<String> urls = file.getDownloads().stream().filter(InstanceOverrides::publicDownload).toList();
            if (urls.isEmpty()) continue;
            String hash = file.getHashes().get("sha512");
            if (hash == null || !hash.matches("(?i)[a-f0-9]{128}")
                    || !hash.equalsIgnoreCase(DigestUtils.digestToString("SHA-512", local))) continue;
            Map<String,String> env = new HashMap<>();
            if (file.getEnv() != null) file.getEnv().forEach((side, value) -> {
                if (Set.of("client", "server").contains(side)
                        && Set.of("required", "optional", "unsupported").contains(value)) env.put(side, value);
            });
            downloads.put(relative, new ModrinthManifest.File(relative, Map.of("sha512", hash),
                    env, urls, file.getFileSize()));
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
    static void add(Path pack, Path versionRoot, Path game, boolean settings, @Nullable Path world) throws IOException {
        Path index = versionRoot.resolve("modrinth.index.json");
        boolean hasIndex = Files.isRegularFile(index, LinkOption.NOFOLLOW_LINKS);
        if (!hasIndex && !settings && world == null) return;
        try (var archive = FileSystems.newFileSystem(pack)) {
            if (hasIndex) includePublicDownloads(archive, index, game);
            if (!settings && world == null) return;
            Path overrides = Files.createDirectories(archive.getPath("/client-overrides"));
            if (settings) writeOptions(game.resolve("options.txt"), overrides.resolve("options.txt"));
            if (world != null) writeWorld(game.resolve("saves"), world, overrides);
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
    private static void writeWorld(Path saves, Path selected, Path overrides) throws IOException {
        Path world = selected.toAbsolutePath().normalize();
        if (!Objects.equals(world.getParent(), saves.toAbsolutePath().normalize())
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
        publicData.addString("LevelName", "Exported World");
        Path destination = Files.createDirectories(overrides.resolve("saves/Exported World"));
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
                    Files.copy(file, target.resolve(name));
                }
            }
        }
    }
}
