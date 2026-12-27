package org.jackhuang.hmcl.game;

import org.jackhuang.hmcl.Metadata;
import org.jackhuang.hmcl.setting.GameDirectoryID;
import org.jackhuang.hmcl.setting.GameDirectoryManager;
import org.jackhuang.hmcl.ui.Controllers;
import org.jackhuang.hmcl.ui.versions.Versions;
import org.jackhuang.hmcl.util.io.FileUtils;
import org.jackhuang.hmcl.util.io.JarUtils;
import org.jackhuang.hmcl.util.platform.OperatingSystem;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Base64;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.jackhuang.hmcl.util.i18n.I18n.i18n;

/// A launcher shortcut contains only the directory identifier, version and optional world.
/// Every invocation returns to the ordinary interactive launch path.
@NotNullByDefault
public record LaunchShortcut(GameDirectoryID directory, String version, @Nullable String world) {
    /// Reject paths even if the command line was supplied by another program.
    public LaunchShortcut {
        if (!HMCLGameRepository.isValidInstanceId(version) || !isChild(version)
                || world != null && !isChild(world))
            throw new IllegalArgumentException("Invalid launch target");
    }

    /// Both Windows and Unix path separators must be rejected on every platform.
    private static boolean isChild(String value) {
        return !value.isBlank() && !value.equals(".") && !value.equals("..")
                && !value.contains("/") && !value.contains("\\") && !value.contains(":")
                && value.chars().noneMatch(Character::isISOControl);
    }

    /// Encode names as data so no game or world name enters the shell grammar.
    String argument() {
        String target = directory + "\n" + version + (world == null ? "" : "\n" + world);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(target.getBytes(UTF_8));
    }

    /// Decode only a target with the exact field count.
    static LaunchShortcut parse(String value) {
        String[] parts = new String(Base64.getUrlDecoder().decode(value), UTF_8).split("\n", -1);
        if (parts.length != 2 && parts.length != 3) throw new IllegalArgumentException("Invalid launch target");
        return new LaunchShortcut(GameDirectoryID.parse(parts[0]), parts[1], parts.length == 3 ? parts[2] : null);
    }

    /// Start once after the matching repository has finished loading.
    public static void open(String value) {
        LaunchShortcut target;
        try {
            target = parse(value);
        } catch (IllegalArgumentException e) {
            Controllers.dialog(i18n("hpcl.login.script"));
            return;
        }
        var directory = GameDirectoryManager.getGameDirectories().stream()
                .filter(entry -> entry.getId().equals(target.directory())).findFirst();
        if (directory.isEmpty()) {
            Controllers.dialog(i18n("hpcl.login.script"));
            return;
        }
        GameDirectoryManager.setSelectedGameDirectory(directory.get());
        AtomicBoolean handled = new AtomicBoolean();
        GameDirectoryManager.registerVersionsListener(repository -> {
            if (!handled.compareAndSet(false, true)) return;
            if (!repository.getGameDirectory().getId().equals(target.directory()) || !repository.hasVersion(target.version())) {
                Controllers.dialog(i18n("hpcl.login.script"));
            } else if (target.world() == null) {
                Versions.launch(repository, target.version());
            } else if (Files.isDirectory(repository.require(target.version()).getSavesDirectory().resolve(target.world()), LinkOption.NOFOLLOW_LINKS)) {
                Versions.launchAndEnterWorld(repository, target.version(), target.world());
            } else {
                Controllers.dialog(i18n("hpcl.login.script"));
            }
        });
    }

    /// Shell paths are literal, including apostrophes, spaces and Windows percent signs.
    private static String quote(Path path, String format) {
        String value = path.toAbsolutePath().toString();
        if (value.chars().anyMatch(Character::isISOControl)) throw new IllegalArgumentException("Invalid path");
        return switch (format) {
            case "bat" -> {
                if (value.contains("\"")) throw new IllegalArgumentException("Invalid Windows path");
                yield "\"" + value.replace("%", "%%") + "\"";
            }
            case "ps1" -> "'" + value.replace("'", "''") + "'";
            default -> "'" + value.replace("'", "'\\''") + "'";
        };
    }

    /// Reopen HPCL with the same working directory. Never serialize a game command line.
    String script(String format, Path workingDirectory, Path java, Path jar) {
        String cwd = quote(workingDirectory, format);
        String command = quote(java, format) + " -jar " + quote(jar, format) + " --hpcl-launch=" + argument();
        return switch (format) {
            case "bat" -> "@echo off\r\nsetlocal DisableDelayedExpansion\r\nchcp 65001 >nul\r\ncd /d " + cwd + " || exit /b 1\r\n" + command + "\r\n";
            case "ps1" -> "\uFEFFSet-Location -ErrorAction Stop -LiteralPath " + cwd + "\r\n& " + command + "\r\n";
            case "sh", "bash", "command" -> "#!/bin/sh\ncd " + cwd + " || exit 1\nexec " + command + "\n";
            default -> throw new IllegalArgumentException("Unsupported script format");
        };
    }

    /// Create a new local shortcut, preserving existing files.
    public void save(Path output) throws IOException {
        @Nullable Path jar = JarUtils.thisJarPath();
        if (jar == null) throw new IOException("HPCL JAR unavailable");
        String format = FileUtils.getExtension(output).toLowerCase(Locale.ROOT);
        Path java = Path.of(System.getProperty("java.home"), "bin", OperatingSystem.CURRENT_OS.getJavaExecutable());
        String data = script(format, Metadata.CURRENT_DIRECTORY, java, jar);
        Path temporary = Files.createTempFile(output.toAbsolutePath().getParent(), ".hpcl-script-", ".tmp");
        try {
            Files.writeString(temporary, data, UTF_8);
            if (!format.equals("bat") && !format.equals("ps1") && !temporary.toFile().setExecutable(true, true))
                throw new IOException("Could not make shortcut executable");
            Files.move(temporary, output);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }
}
