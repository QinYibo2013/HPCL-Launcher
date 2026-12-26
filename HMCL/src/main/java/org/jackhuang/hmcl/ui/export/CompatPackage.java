// SPDX-License-Identifier: GPL-3.0-or-later
package org.jackhuang.hmcl.ui.export;

import com.google.gson.JsonParser;
import org.jackhuang.hmcl.download.LibraryAnalyzer;
import org.jackhuang.hmcl.game.GameJavaVersion;
import org.jackhuang.hmcl.game.HMCLGameRepository;
import org.jackhuang.hmcl.util.versioning.GameVersionNumber;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import java.util.zip.CRC32;
import java.util.zip.ZipFile;

/// Independent PE overlay. Only the small directory is kept in memory.
@NotNullByDefault
public record CompatPackage(String title, String minecraft, String loader, int minimum, @Nullable Path icon,
                            String jvmOptions, String gameOptions) {
    /// Capture game metadata, leaving final loader constraints to JavaManager.
    static CompatPackage describe(HMCLGameRepository repository, String version, String title, @Nullable String vm, @Nullable String args) throws Exception {
        String game = repository.getGameVersion(version).orElseThrow();
        var components = LibraryAnalyzer.analyze(repository.getResolvedPreservingPatchesVersion(version), game);
        List<String> names = new ArrayList<>();
        for (var mark : components)
            if (!"game".equals(mark.getLibraryId())) names.add(mark.getLibraryId() + " " + mark.getLibraryVersion());
        @Nullable GameJavaVersion required = repository.getVersion(version).resolve(repository).getJavaVersion();
        if (required == null) required = GameJavaVersion.getMinimumJavaVersion(GameVersionNumber.asGameVersion(game));
        return new CompatPackage(title, game, names.isEmpty() ? "原版" : String.join(" · ", names),
                required == null ? 8 : required.majorVersion(), repository.getVersionIconFile(version).orElse(null),
                shareable(vm, true), shareable(args, false));
    }

    /// Only carry supported rendering and memory switches. Never copy arbitrary launch commands.
    public static String shareable(@Nullable String options, boolean jvm) {
        if (options == null || options.isBlank() || options.length() > 1024) return "";
        String[] words = options.strip().split("\\s+");
        for (int i = 0; i < words.length; i++) {
            if (jvm) {
                if (!words[i].matches("-Xm[sx][1-9][0-9]{0,5}[mMgG]|-XX:[+-](UseG1GC|UseParallelGC|UseZGC|AlwaysPreTouch)|-XX:MaxGCPauseMillis=[0-9]{1,5}"))
                    return "";
            } else {
                if (words[i].equals("--fullscreen") || words[i].equals("--demo")) continue;
                if (!words[i].matches("--(width|height)") || ++i >= words.length || !words[i].matches("[1-9][0-9]{1,4}"))
                    return "";
            }
        }
        return String.join(" ", words);
    }

    /// SHA-256 is mandatory on Java 17.
    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new AssertionError(e);
        }
    }

    /// The encoding uses a big-endian length and standard UTF-8, not modified UTF.
    private static void field(DataOutputStream out, String value) throws IOException {
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        if (bytes.length == 0 || bytes.length > 4096 || value.chars().anyMatch(c -> c < 32))
            throw new IOException("无效的兼容包字段");
        out.writeInt(bytes.length);
        out.write(bytes);
    }

    /// Reject untrusted Windows path aliases even when exporting from a Unix host.
    static void validatePath(String path) throws IOException {
        for (String part : path.split("/", -1)) {
            if (!InstanceExecutable.safeName(part) || part.matches("(?iu)(conin\\$|conout\\$|con|prn|aux|nul|com[0-9¹²³]|lpt[0-9¹²³]) *([.].*)?")
                    || part.matches("[^.]* +\\..*"))
                throw new IOException("不支持的 Windows 文件路径");
        }
    }

    /// Check sizes, CRC, paths and the dependency manifest before the existing installer runs.
    public static void validatePack(Path pack, String title) throws IOException {
        if (!InstanceExecutable.safeName(title) || !HMCLGameRepository.isValidVersionId(title))
            throw new IOException("实例名称不合法");
        final long budget = 64L << 30;
        long remaining = budget;
        Set<String> names = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        boolean manifest = false;
        try (var zip = new ZipFile(pack.toFile(), StandardCharsets.UTF_8)) {
            if (zip.size() > 30000) throw new IOException("整合包文件过多");
            var entries = zip.entries();
            byte[] buffer = new byte[65536];
            while (entries.hasMoreElements()) {
                var entry = entries.nextElement();
                String path = entry.getName();
                if (entry.isDirectory()) path = path.substring(0, path.length() - 1);
                validatePath(path);
                boolean index = path.equals("modrinth.index.json");
                if (!names.add(path) || !(index || path.startsWith("client-overrides/") ||
                        entry.isDirectory() && path.equals("client-overrides")))
                    throw new IOException("整合包有重复路径或未知文件");
                if (entry.isDirectory()) continue;
                long size = entry.getSize();
                if (size < 0 || size > remaining || index && size > (16L << 20))
                    throw new IOException("整合包大小异常");
                remaining -= size;
                CRC32 crc = new CRC32();
                var json = new ByteArrayOutputStream();
                try (var stream = zip.getInputStream(entry)) {
                    for (int read; (read = stream.read(buffer)) >= 0; ) {
                        if ((size -= read) < 0) throw new IOException("整合包长度不符");
                        crc.update(buffer, 0, read);
                        if (index) json.write(buffer, 0, read);
                    }
                }
                if (size != 0 || crc.getValue() != entry.getCrc()) throw new IOException("整合包校验失败");
                if (!index) continue;
                var root = JsonParser.parseString(json.toString(StandardCharsets.UTF_8)).getAsJsonObject();
                if (!"minecraft".equals(root.get("game").getAsString()) || !title.equals(root.get("name").getAsString()))
                    throw new IOException("整合包身份不符");
                manifest = true;
                for (var file : root.getAsJsonArray("files")) {
                    var data = file.getAsJsonObject();
                    String relative = data.get("path").getAsString();
                    validatePath(relative);
                    for (var url : data.getAsJsonArray("downloads"))
                        if (!InstanceOverrides.publicDownload(url.getAsString()))
                            throw new IOException("依赖地址不是可共享的公开下载链接");
                    long n = data.get("fileSize").getAsLong();
                    if (n < 0 || n > remaining || !names.add("client-overrides/" + relative) || names.size() > 60000)
                        throw new IOException("依赖长度或路径错误");
                    remaining -= n;
                }
            }
        } catch (RuntimeException malformed) {
            throw new IOException("清单解析失败", malformed);
        }
        if (!manifest) throw new IOException("缺少整合包清单");
    }

    /// Append raw files in order followed by a bounded, hashed directory.
    void write(Path launcher, Path pack, @Nullable Path runtime, String policy, boolean portable, Path output, ExeIcon artwork) throws IOException {
        validatePack(pack, title);
        Map<String, Path> files = new LinkedHashMap<>();
        files.put("HPCL.jar", launcher);
        files.put("modpack.mrpack", pack);

        if (runtime != null) {
            if (!Files.isRegularFile(runtime.resolve("release"), LinkOption.NOFOLLOW_LINKS)
                    || !Files.isRegularFile(runtime.resolve("bin/java.exe"), LinkOption.NOFOLLOW_LINKS))
                throw new IOException("请选择完整的 Windows x64 Java");
            try (var in = Files.newInputStream(runtime.resolve("bin/java.exe"))) {
                if (in.read() != 'M' || in.read() != 'Z') throw new IOException("无效的 Windows Java");
            }
            InstanceExecutable.visitRuntime(runtime, (name, path) -> {
                if (name.toLowerCase(Locale.ROOT).matches(".*[/](accounts?([.].*)?|credentials?([.].*)?|tokens?([.].*)?|.*[.](p12|pfx|key|jks)|id_rsa|jmxremote[.]password)"))
                    throw new IOException("Java 目录含潜在私人文件，请使用干净的发行版");
                files.put(name, path);
            });
        }
        try (var out = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(output)));
             @Nullable InputStream stub = CompatPackage.class.getResourceAsStream("/assets/hpcl-compat.exe")) {
            if (stub == null) throw new IOException("此构建未包含 Windows 兼容外壳，请使用包含该资源的 HPCL。");
            Path preview = Files.createTempFile("hpcl-game-icon-", ".png");
            try {
                Files.write(preview, artwork.frames[6]);
                files.put("icon.png", preview);
                stream(new ByteArrayInputStream(artwork.apply(stub.readAllBytes())), out, files, policy, portable);
            } finally { Files.deleteIfExists(preview); }
            if (out.size() == Integer.MAX_VALUE && Files.size(output) >= 0xfff00000L)
                throw new IOException("Windows 无法加载此大小的单个 EXE，请减少打包内容。");
        }
    }

    /// Emit streams without seeking back or using a signed 32-bit byte count.
    void stream(InputStream stub, DataOutputStream out, Map<String, Path> files, String policy, boolean portable) throws IOException {
        long prefix = stub.transferTo(out);
        if (prefix < 1024) throw new IOException("兼容外壳不完整");
        var bytes = new ByteArrayOutputStream();
        var table = new DataOutputStream(bytes);
        field(table, title);
        field(table, minecraft);
        field(table, loader);
        field(table, policy);
        field(table, ":" + shareable(jvmOptions, true));
        field(table, ":" + shareable(gameOptions, false));
        table.writeInt(portable ? 1 : 0);
        table.writeInt(minimum);
        table.writeInt(files.size());
        table.writeLong(prefix);
        byte[] buffer = new byte[262144];
        Set<String> seen = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (var entry : files.entrySet()) {
            String name = entry.getKey();
            validatePath(name);
            if (!seen.add(name)) throw new IOException("Windows 文件名冲突");
            field(table, name);
            var digest = sha256();
            long size = 0;
            try (var in = Files.newInputStream(entry.getValue(), LinkOption.NOFOLLOW_LINKS)) {
                for (int n; (n = in.read(buffer)) >= 0; ) {
                    digest.update(buffer, 0, n);
                    out.write(buffer, 0, n);
                    size += n;
                }
            }
            table.writeLong(size);
            table.write(digest.digest());
            if (bytes.size() > (16 << 20)) throw new IOException("清单超过 16 MiB");
        }
        byte[] data = bytes.toByteArray();
        out.write(data);
        out.write(sha256().digest(data));
        out.writeLong(data.length);
        out.writeBytes("HPCLW71!");
    }
}
