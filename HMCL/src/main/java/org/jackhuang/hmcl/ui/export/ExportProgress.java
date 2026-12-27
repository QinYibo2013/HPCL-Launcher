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

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.ZipFile;

/// Worker-owned counters. The UI polls a snapshot instead of queuing a callback per file.
final class ExportProgress {
    private final long start = System.nanoTime();
    private final List<String> log = new ArrayList<>();
    private final int steps;
    private long since, bytes, total;
    private int files, count, started;
    private String current = "", phase = "";
    private volatile boolean cancelled;
    private boolean publishing;
    private Thread worker;

    ExportProgress(boolean runtime, boolean language, boolean world, boolean compat) {
        // analysis, selection, dependencies, overrides, icon, size, write, verify, publish
        steps = 9 + (runtime ? 1 : 0) + (language ? 1 : 0) + (world ? 1 : 0) + (compat ? 1 : 0);
    }

    synchronized void cancel() {
        if (publishing) return;
        cancelled = true;
        if (worker != null) worker.interrupt();
    }

    boolean cancelled() {
        return cancelled;
    }

    void check() throws InterruptedIOException {
        if (cancelled || Thread.currentThread().isInterrupted()) throw new InterruptedIOException("已取消导出");
    }

    synchronized void phase(String name) throws InterruptedIOException {
        check();
        worker = Thread.currentThread();
        if (count > 0) log.add("    " + files + " 个文件 · " + size(bytes) + " · " + clock(System.nanoTime() - since));
        since = System.nanoTime();
        started++;
        phase = name;
        log.add(clock(since - start) + "  " + name);
        bytes = total = files = count = 0;
        current = "";
    }

    synchronized void publish() throws InterruptedIOException {
        phase("正在保存导出文件");
        publishing = true;
        worker = null;
    }

    void writing(Collection<Path> paths) throws IOException {
        phase("正在计算文件大小");
        long size = 0;
        for (Path path : paths) {
            check();
            size += Files.size(path);
        }
        begin("正在写入 EXE", paths.size(), size);
    }

    synchronized void begin(String name, int entries, long size) throws InterruptedIOException {
        phase(name);
        count = entries;
        total = size;
    }

    synchronized void file(String name) throws InterruptedIOException {
        check();
        current = name;
    }

    synchronized void advance(int length) throws InterruptedIOException {
        check();
        bytes += length;
    }

    synchronized void done() {
        files++;
    }

    void copy(String name, Path path, OutputStream dest) throws IOException {
        try (var in = Files.newInputStream(path)) {
            copy(name, in, dest);
        }
    }

    void copy(String name, InputStream in, OutputStream dest) throws IOException {
        file(name);
        byte[] buf = new byte[131072];
        for (int n; (n = in.read(buf)) >= 0;) {
            dest.write(buf, 0, n);
            advance(n);
        }
        done();
    }

    private static String clock(long nanos) {
        long seconds = nanos / 1_000_000_000L;
        return "%02d:%02d".formatted(seconds / 60, seconds % 60);
    }

    private static String size(double value) {
        int unit = 0;
        while (value >= 1024 && unit < 3) {
            value /= 1024;
            unit++;
        }
        return "%.1f %s".formatted(value, List.of("B", "KiB", "MiB", "GiB").get(unit));
    }

    record Snapshot(String phase, String details, String file, String log, double overall, boolean canCancel) {}

    synchronized Snapshot snapshot() {
        long now = System.nanoTime();
        double seconds = (now - since) / 1e9;
        double part = total > 0 ? Math.min(1, (double) bytes / total) : 0;
        double overall = Math.max(0, (started - 1 + part) / steps);
        String detail = "按步骤 %.1f%%    已用 %s".formatted(100 * overall, clock(now - start));
        if (count > 0) detail += "\n文件 " + files + " / " + count + "    " + size(bytes) + " / " + size(total);
        if (seconds > .4 && bytes > 0 && total > 0) {
            detail += "    " + size(bytes / seconds) + "/s";
            if (part > 0 && part < 1) detail += "    本阶段约剩 " + (long) Math.ceil(seconds * (1 - part) / part) + " 秒";
        }
        return new Snapshot(cancelled ? "正在取消并清理临时文件…" : phase, detail, current,
                String.join("\n", log), overall, !publishing && !cancelled);
    }

    static void verify(Path output, boolean compat, String worldName) throws IOException {
        if (worldName != null || !compat) {
            try (var zip = new ZipFile(output.toFile())) {
                for (String name : worldName != null ? List.of(worldName + ".exe") : List.of("HPCL.exe", "modpack.mrpack")) {
                    var entry = zip.getEntry(name);
                    if (entry == null || entry.getSize() <= 0) throw new IOException("导出文件缺少 " + name);
                }
            }
            return;
        }
        try (var file = new RandomAccessFile(output.toFile(), "r")) {
            file.seek(file.length() - 16);
            long length = file.readLong();
            if (length <= 0 || length > (16 << 20) || length + 48 >= file.length()
                    || file.readLong() != 0x4850434c44303321L) throw new IOException("兼容模式清单损坏");
            file.seek(file.length() - 48 - length);
            byte[] data = new byte[(int) length], hash = new byte[32];
            file.readFully(data);
            file.readFully(hash);
            try {
                if (!Arrays.equals(hash, java.security.MessageDigest.getInstance("SHA-256").digest(data)))
                    throw new IOException("导出清单校验失败");
            } catch (java.security.NoSuchAlgorithmException impossible) {
                throw new AssertionError(impossible);
            }
        }
    }
}
