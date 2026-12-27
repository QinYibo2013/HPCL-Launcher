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

import com.google.gson.JsonParser;
import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.function.*;
import java.util.zip.*;

/// Only pristine Temurin archives are reusable. Installed JREs can contain private trust stores.
record PortableJava(Path archive, String hash, int major, long bytes) {
    private static final long LIMIT = 1L << 30;

    private static InputStream open(String url) throws IOException {
        var connection = new URL(url).openConnection();
        connection.setConnectTimeout(15000);
        connection.setReadTimeout(45000);
        connection.setRequestProperty("User-Agent", "HPCL-Launcher");
        return connection.getInputStream();
    }

    private static String copy(InputStream source, OutputStream dest, long limit, BooleanSupplier cancelled) throws Exception {
        var digest = MessageDigest.getInstance("SHA-256");
        byte[] buf = new byte[65536];
        for (int n; (n = source.read(buf)) != -1;) {
            if (cancelled.getAsBoolean()) throw new InterruptedIOException("已取消");
            if ((limit -= n) < 0) throw new IOException("便携 Java 超过大小限制");
            digest.update(buf, 0, n);
            dest.write(buf, 0, n);
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    private static PortableJava inspect(Path file, String digest, int major, BooleanSupplier cancelled) throws Exception {
        try (var in = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS)) {
            if (!copy(in, OutputStream.nullOutputStream(), LIMIT, cancelled).equals(digest))
                throw new IOException("Java 压缩包 SHA-256 校验失败");
        }
        try (var z = new ZipFile(file.toFile())) {
            long sum = 0;
            if (z.size() > 19000) throw new IOException("Java 压缩包文件过多");
            for (var it = z.entries(); it.hasMoreElements();) {
                long size = it.nextElement().getSize();
                if (size < 0 || size > LIMIT - sum) throw new IOException("Java 压缩包大小异常");
                sum += size;
            }
            return new PortableJava(file, digest, major, sum);
        }
    }

    static synchronized PortableJava find(int major, Consumer<String> status, BooleanSupplier cancelled) throws Exception {
        Path home = Path.of(System.getProperty("user.home"));
        Path cache = Files.createDirectories(home.resolve(".hpcl/temurin/windows-x64/" + major));
        try (var files = Files.list(cache)) {
            for (Path file : files.filter(p -> p.getFileName().toString().matches("[a-f0-9]{64}[.]zip")).toList()) {
                try { return inspect(file, file.getFileName().toString().substring(0,64), major, cancelled); }
                catch (IOException ex) { if (cancelled.getAsBoolean()) throw ex; }
            }
        }
        for (String type : List.of("jre", "jdk")) {
            if (cancelled.getAsBoolean()) throw new InterruptedIOException();
            String api = "https://api.adoptium.net/v3/assets/latest/" + major
                + "/hotspot?architecture=x64&image_type=" + type + "&os=windows&vendor=eclipse";
            try (var in = open(api)) {
                var list = JsonParser.parseString(new String(in.readNBytes(1024*1024),
                        java.nio.charset.StandardCharsets.UTF_8)).getAsJsonArray();
                if (list.isEmpty()) continue;
                var pkg = list.get(0).getAsJsonObject().getAsJsonObject("binary").getAsJsonObject("package");
                String name = pkg.get("name").getAsString(), hash = pkg.get("checksum").getAsString();
                String url = pkg.get("link").getAsString();
                long length = pkg.get("size").getAsLong();
                if (!hash.matches("[0-9a-f]{64}") || !name.matches("[A-Za-z0-9+_.-]+[.]zip")
                        || !url.startsWith("https://github.com/adoptium/temurin" + major + "-binaries/releases/download/")
                        || length < 1 || length > LIMIT) throw new IOException("无效的 Temurin 发布信息");
                Path local = home.resolve("Downloads").resolve(name);
                if (Files.isRegularFile(local, LinkOption.NOFOLLOW_LINKS) && Files.size(local) == length) {
                    try { return inspect(local, hash, major, cancelled); }
                    catch (IOException ex) { if (cancelled.getAsBoolean()) throw ex; }
                }
                status.accept("正在下载 Temurin Java " + major + "（Windows x64，约 " + (length >> 20) + " MiB）…");
                Path part = Files.createTempFile(cache,"java-", ".part");
                try {
                    try (var src = open(url); var out = Files.newOutputStream(part)) {
                        if (!copy(src, out, length, cancelled).equals(hash) || Files.size(part) != length)
                            throw new IOException("Java 下载不完整或校验失败");
                    }
                    Path target = Files.move(part,cache.resolve(hash + ".zip"),StandardCopyOption.REPLACE_EXISTING);
                    return inspect(target,hash,major,cancelled);
                } finally { Files.deleteIfExists(part); }
            } catch (FileNotFoundException missing) {
                if (type.equals("jdk")) throw missing;
            }
        }
        throw new IOException("未找到 Windows x64 Temurin Java " + major);
    }

    void unpack(Path root) throws Exception {
        try (var source = Files.newInputStream(archive, LinkOption.NOFOLLOW_LINKS);
             var checked = new DigestInputStream(source, MessageDigest.getInstance("SHA-256"));
             var zip = new ZipInputStream(checked)) {
            long remaining = bytes;
            String prefix = null;
            for (ZipEntry entry; (entry = zip.getNextEntry()) != null;) {
                if (entry.isDirectory()) continue;
                String name = entry.getName();
                int slash = name.indexOf('/');
                if (slash <= 0 || name.contains("\\") || name.contains(":")) throw new IOException("Java 包路径异常");
                if (prefix == null) prefix = name.substring(0,slash+1);
                if (!name.startsWith(prefix)) throw new IOException("Java 包根目录不一致");
                String relative = name.substring(slash+1);
                CompatPackage.validatePath(relative);
                Path dest = root.resolve(relative).normalize();
                if (!dest.startsWith(root)) throw new IOException("Java 包路径越界");
                Files.createDirectories(dest.getParent());
                try (var out = Files.newOutputStream(dest, StandardOpenOption.CREATE_NEW)) {
                    copy(zip,out,remaining,Thread.currentThread()::isInterrupted);
                }
                remaining -= Files.size(dest);
            }
            checked.transferTo(OutputStream.nullOutputStream());
            if (remaining != 0 || !HexFormat.of().formatHex(checked.getMessageDigest().digest()).equals(hash))
                throw new IOException("Java 包已变更，无法继续");
        }
        Properties props = new Properties();
        try (var in = Files.newInputStream(root.resolve("release"))) { props.load(in); }
        String arch = props.getProperty("OS_ARCH","").replace("\"","");
        String version = props.getProperty("JAVA_VERSION","").replace("\"","");
        if (!Set.of("amd64","x86_64").contains(arch) || !props.getProperty("OS_NAME","").contains("Windows")
                || Runtime.Version.parse(version.replaceFirst("^1[.]8[.].*", "8")).feature() != major
                || !Files.isRegularFile(root.resolve("bin/java.exe")))
            throw new IOException("Java 版本或 Windows 架构不匹配");
    }
}
