// SPDX-License-Identifier: GPL-3.0-or-later
package org.jackhuang.hmcl.ui.export;

import org.jetbrains.annotations.NotNullByDefault;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.zip.*;
import static org.junit.jupiter.api.Assertions.*;

/// Contract tests for the Win32 reader, independent of the build host.
@NotNullByDefault
class CompatPackageTest {
    /// Exercise real Go and MinGW PE images and the bundled ICO.
    @Test void patchBothBootstraps(@TempDir Path dir) throws Exception {
        var png = new java.awt.image.BufferedImage(96,48,java.awt.image.BufferedImage.TYPE_INT_ARGB);
        var g = png.createGraphics();
        g.setColor(java.awt.Color.RED);
        g.fillRect(0,0,96,48);
        g.dispose();
        Path src = dir.resolve("图标.png");
        javax.imageio.ImageIO.write(png,"png",src.toFile());
        var icon = new ExeIcon(src,false);
        var original = new ExeIcon(getClass().getResourceAsStream("/assets/default-game.ico"),false);
        assertEquals(7,original.frames.length);
        assertEquals(0,javax.imageio.ImageIO.read(new ByteArrayInputStream(icon.frames[6])).getRGB(0,0));
        for (String name : List.of("instance-bootstrap.exe","hpcl-compat.exe")) {
            try (var input=getClass().getResourceAsStream("/assets/"+name)) {
                if (input == null && name.equals("hpcl-compat.exe")) continue;
                byte[] stub = input.readAllBytes();
                byte[] modified = icon.apply(stub);
                assertTrue(modified.length>stub.length);
                if (System.getenv("GITHUB_ACTIONS") != null) {
                    Path dest = Path.of("build","icon-test",name);
                    Files.createDirectories(dest.getParent());
                    Files.write(dest,modified);
                }
            }
        }
    }

    /// The native cursor consumes byte lengths and big-endian numbers.
    private static String field(DataInputStream input) throws IOException {
        return new String(input.readNBytes(input.readInt()), StandardCharsets.UTF_8);
    }

    /// Verify each payload digest, its offset, and the complete directory trailer.
    @Test void roundTrip(@TempDir Path dir) throws Exception {
        Path data = Files.writeString(dir.resolve("数据 & 空格"), "中文");
        var files = new LinkedHashMap<String, Path>();
        files.put("HPCL.jar", data);
        files.put("modpack.mrpack", data);
        var spec = new CompatPackage("测试 & 实例", "1.20.1", "Forge 47", 17, null, "-Xmx2G", "--width 1280");
        for (String policy : List.of("local", "ask", "bundled")) {
            var output = new ByteArrayOutputStream();
            spec.stream(new ByteArrayInputStream(new byte[1024]), new DataOutputStream(output), files, policy, true);
            byte[] bytes = output.toByteArray();
            var end = ByteBuffer.wrap(bytes, bytes.length - 48, 48);
            var hash = new byte[32];
            end.get(hash);
            int offset = Math.toIntExact(bytes.length - 48 - end.getLong());
            assertEquals(1024 + 2 * Files.size(data), offset);
            assertEquals(0x4850434c57373121L, end.getLong());
            var digest = MessageDigest.getInstance("SHA-256");
            byte[] table = Arrays.copyOfRange(bytes, offset, bytes.length - 48);
            assertArrayEquals(hash, digest.digest(table));
            var in = new DataInputStream(new ByteArrayInputStream(table));
            assertEquals(spec.title(), field(in));
            assertEquals(spec.minecraft(), field(in));
            assertEquals(spec.loader(), field(in));
            assertEquals(policy, field(in));
            assertEquals(":-Xmx2G", field(in));
            assertEquals(":--width 1280", field(in));
            assertEquals(1, in.readInt());
            assertEquals(17, in.readInt());
            assertEquals(2, in.readInt());
            assertEquals(1024L, in.readLong());
            for (String name : files.keySet()) {
                assertEquals(name, field(in));
                assertEquals(Files.size(data), in.readLong());
                assertArrayEquals(digest.digest(Files.readAllBytes(data)), in.readNBytes(32));
            }
            assertEquals(-1, in.read());
        }
    }

    /// Invalid Windows paths must also fail on macOS and Linux.
    @Test void badPaths() throws IOException {
        for (String bad : List.of("../foo", "C:/game", "a/b:ads", "a//b", "a\\b", "a/.", "con.txt",
                "a/COM1", "LPT².txt", "aux /foo", "trailing.", "/absolute", "a/../b"))
            assertThrows(IOException.class, () -> CompatPackage.validatePath(bad));
        assertEquals("", CompatPackage.shareable("--username Player", false));
        assertEquals("", CompatPackage.shareable("-Xmx2G -javaagent:other.jar", true));
        assertEquals("", CompatPackage.shareable("--accessToken dummy", false));
        CompatPackage.validatePath("runtime/中文 路径 & 资料/bin/java.exe");
    }

    /// Check the nested Modrinth archive as well as the outer format.
    @Test void manifest(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("测试包.mrpack");
        for (String path : List.of("mods/ok.jar", "../bad.jar")) {
            try (var out = new ZipOutputStream(Files.newOutputStream(file))) {
                out.putNextEntry(new ZipEntry("modrinth.index.json"));
                out.write(("{\"game\":\"minecraft\",\"name\":\"Test\",\"files\":[{\"path\":\"" +
                        path + "\",\"downloads\":[],\"fileSize\":8}]}").getBytes(StandardCharsets.UTF_8));
                out.closeEntry();
            }
            if (path.startsWith("mods/")) CompatPackage.validatePack(file, "Test");
            else assertThrows(IOException.class, () -> CompatPackage.validatePack(file, "Test"));
        }
    }
}
