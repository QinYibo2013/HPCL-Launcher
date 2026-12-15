package org.jackhuang.hmcl.ui.export;

import javafx.scene.control.*;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.stage.DirectoryChooser;
import org.jackhuang.hmcl.game.HMCLGameRepository;
import org.jackhuang.hmcl.modpack.ModpackExportInfo;
import org.jackhuang.hmcl.modpack.modrinth.ModrinthModpackExportTask;
import org.jackhuang.hmcl.task.Task;
import org.jackhuang.hmcl.ui.Controllers;
import org.jackhuang.hmcl.util.TaskCancellationAction;
import org.jackhuang.hmcl.util.io.JarUtils;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

/// Builds a Windows x64 bootstrap containing HPCL and a Modrinth instance.
@NotNullByDefault
public final class InstanceExecutable {
    /// Utility class for the management menu action.
    private InstanceExecutable() {}

    /// Selects distributable content and the destination before starting the export.
    public static void show(HMCLGameRepository repository, String version) {
        @Nullable Path launcher = JarUtils.thisJarPath();
        if (launcher == null) {
            new Alert(Alert.AlertType.WARNING, "请从构建好的 HPCL 启动器打开此向导。").showAndWait();
            return;
        }
        CheckBox mods = new CheckBox("模组（mods）");
        CheckBox packs = new CheckBox("资源包（resourcepacks）");
        CheckBox shaders = new CheckBox("光影（shaderpacks）");
        CheckBox permission = new CheckBox("我确认所选内容可以再分发，且不含私人数据");
        CheckBox settings = new CheckBox("显示与声音设置（仅已知的数值和开关）");
        CheckBox save = new CheckBox("一个已检查可公开的存档（地形可含告示牌或书中文字）");
        CheckBox bundle = new CheckBox("内置可再分发的 Windows Java（原版便携发行目录）");
        ChoiceBox<String> policy = new ChoiceBox<>();
        policy.getItems().setAll("优先包内 Java", "每次询问", "优先本机 Java");
        policy.getSelectionModel().selectFirst();
        Dialog<ButtonType> options = new Dialog<>();
        options.initOwner(Controllers.getStage());
        options.setTitle("打包为单个文件");
        options.setHeaderText(version + " · Windows x64");
        options.getDialogPane().setContent(new VBox(10,
                new Label("默认导出版本、加载器和可验证的整合包下载清单。"),
                mods, packs, shaders, settings, save, bundle, permission, new Label("游戏 Java 启动策略"), policy));
        options.getDialogPane().getButtonTypes().setAll(ButtonType.NEXT, ButtonType.CANCEL);
        options.getDialogPane().lookupButton(ButtonType.NEXT).disableProperty().bind(
                mods.selectedProperty().or(packs.selectedProperty()).or(shaders.selectedProperty()).or(bundle.selectedProperty()).or(save.selectedProperty())
                        .and(permission.selectedProperty().not()));
        if (options.showAndWait().orElse(ButtonType.CANCEL) != ButtonType.NEXT) return;
        Map<String,String> categories = new LinkedHashMap<>();
        if (mods.isSelected()) categories.put("mods", ".jar");
        if (packs.isSelected()) categories.put("resourcepacks", ".zip");
        if (shaders.isSelected()) categories.put("shaderpacks", ".zip");
        @Nullable Path runtime;
        if (bundle.isSelected()) {
            DirectoryChooser picker = new DirectoryChooser();
            picker.setTitle("选择包含 bin/java.exe 和 release 的原版 Java 目录");
            @Nullable File folder = picker.showDialog(Controllers.getStage());
            if (folder == null) return;
            runtime = folder.toPath();
        } else {
            runtime = null;
        }
        @Nullable Path world;
        if (save.isSelected()) {
            DirectoryChooser picker = new DirectoryChooser();
            File saves = repository.getRunDirectory(version).resolve("saves").toFile();
            if (!saves.isDirectory()) {
                new Alert(Alert.AlertType.WARNING, "当前实例没有 saves 目录").showAndWait();
                return;
            }
            picker.setInitialDirectory(saves);
            picker.setTitle("选择当前实例中确认可公开的单个存档");
            @Nullable File selected = picker.showDialog(Controllers.getStage());
            if (selected == null) return;
            world = selected.toPath();
        } else {
            world = null;
        }
        boolean includeSettings = settings.isSelected();
        String strategy = List.of("bundled", "ask", "local").get(policy.getSelectionModel().getSelectedIndex());
        TextField location = new TextField(Path.of(System.getProperty("user.home"), version + ".exe").toString());
        Button browse = new Button("浏览…");
        browse.setOnAction(event -> {
            FileChooser chooser = new FileChooser();
            chooser.setTitle("保存实例 EXE");
            chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Windows EXE", "*.exe"));
            chooser.setInitialFileName(version + ".exe");
            @Nullable File chosen = chooser.showSaveDialog(Controllers.getStage());
            if (chosen != null) location.setText(chosen.getAbsolutePath());
        });
        Dialog<ButtonType> destination = new Dialog<>();
        destination.initOwner(Controllers.getStage());
        destination.setTitle("保存实例 EXE");
        destination.setHeaderText("输出位置");
        location.setPrefColumnCount(40);
        destination.getDialogPane().setContent(new VBox(8, location, browse,
                new Label("请选择新的文件名。生成后会显示实际大小。")));
        destination.getDialogPane().getButtonTypes().setAll(ButtonType.OK, ButtonType.CANCEL);
        if (destination.showAndWait().orElse(ButtonType.CANCEL) != ButtonType.OK) return;
        Path output;
        try {
            output = Path.of(location.getText()).toAbsolutePath();
            if (!output.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".exe"))
                throw new IllegalArgumentException("文件名应以 .exe 结尾");
        } catch (RuntimeException error) {
            new Alert(Alert.AlertType.WARNING, error.toString()).showAndWait();
            return;
        }
        Controllers.taskDialog(Task.runAsync(() -> export(repository, version, launcher, categories, runtime, strategy, includeSettings, world, output))
                .whenComplete(org.jackhuang.hmcl.task.Schedulers.javafx(), error -> {
                    if (error == null) {
                        new Alert(Alert.AlertType.INFORMATION, output + "\n" + output.toFile().length() + " B").show();
                    } else {
                        new Alert(Alert.AlertType.ERROR, error.toString()).show();
                    }
                }), "打包为单个文件", TaskCancellationAction.NO_CANCEL);
    }

    /// Whitelists individual top-level content files and delegates dependency resolution to the pack exporter.
    private static void export(HMCLGameRepository repository, String version, Path launcher,
                               Map<String,String> categories, @Nullable Path runtime, String strategy, boolean includeSettings, @Nullable Path world, Path output) throws Exception {
        if (Files.exists(output, LinkOption.NOFOLLOW_LINKS)) throw new FileAlreadyExistsException(output.toString());
        var analyzer = org.jackhuang.hmcl.download.LibraryAnalyzer.analyze(
                repository.getResolvedPreservingPatchesVersion(version), repository.getGameVersion(version).orElse(null));
        for (var component : analyzer) {
            if (!Set.of("game", "forge", "neoforge", "fabric", "quilt").contains(component.getLibraryId()))
                throw new IOException("Modrinth 清单无法重建此组件：" + component.getLibraryId());
        }
        List<String> allowed = new ArrayList<>();
        // An empty whitelist means "include everything" to the legacy exporter.
        allowed.add("/");
        Path root = repository.getRunDirectory(version);
        for (var category : categories.entrySet()) {
            Path dir = root.resolve(category.getKey());
            if (!Files.isDirectory(dir, LinkOption.NOFOLLOW_LINKS)) continue;
            allowed.add(category.getKey());
            try (var files = Files.newDirectoryStream(dir)) {
                for (Path file : files) {
                    String name = file.getFileName().toString();
                    if (Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)
                            && name.toLowerCase(Locale.ROOT).endsWith(category.getValue())
                            && name.chars().noneMatch(c -> c < 32 || "<>:\"/\\|?*".indexOf(c) >= 0))
                        allowed.add(category.getKey() + "/" + name);
                }
            }
        }
        ModpackExportInfo info = new ModpackExportInfo().setName(version).setVersion("1.0").setWhitelist(allowed);
        Path pack = Files.createTempFile("hpcl-instance-", ".mrpack");
        try {
            new ModrinthModpackExportTask(repository, version, info, pack).execute();
            InstanceOverrides.includePublicDownloads(pack, repository.getVersionRoot(version), root);
            if (includeSettings || world != null)
                InstanceOverrides.add(pack, root, includeSettings, world);
            Path temporary = Files.createTempFile(output.getParent(), ".hpcl-", ".tmp");
            try {
                write(launcher, pack, runtime, strategy, temporary);
                try {
                    Files.createLink(output, temporary);
                } catch (FileAlreadyExistsException conflict) {
                    throw conflict;
                } catch (UnsupportedOperationException | FileSystemException unsupported) {
                    // FAT and some network drives do not support hard links.
                    try (var dest = Files.newOutputStream(output, StandardOpenOption.CREATE_NEW)) {
                        Files.copy(temporary, dest);
                    }
                }
            } finally {
                Files.deleteIfExists(temporary);
            }
        } finally {
            Files.deleteIfExists(pack);
        }
    }

    /// Appends a fixed-name archive to the native bootstrap. A JAR receives HPCL's normal native launcher prefix.
    private static void write(Path launcher, Path pack, @Nullable Path runtime, String strategy, Path output) throws IOException {
        try (var raw = new BufferedOutputStream(Files.newOutputStream(output))) {
            copyResource("/assets/instance-bootstrap.exe", raw);
            try (var zip = new ZipOutputStream(raw); var input = new BufferedInputStream(Files.newInputStream(launcher))) {
                zip.putNextEntry(new ZipEntry("HPCL.exe"));
                input.mark(2);
                boolean nativeExe = input.read() == 'M' && input.read() == 'Z';
                input.reset();
                long prefix = nativeExe ? 0 : copyResource("/assets/HMCLauncher.exe", zip);
                if (prefix + Files.size(launcher) > 2L << 30 || Files.size(pack) > 2L << 30)
                    throw new IOException("单项超过 2 GiB");
                input.transferTo(zip);
                zip.closeEntry();
                zip.putNextEntry(new ZipEntry("modpack.mrpack"));
                Files.copy(pack, zip);
                zip.closeEntry();
                zip.putNextEntry(new ZipEntry("java-policy.txt"));
                zip.write(strategy.getBytes(java.nio.charset.StandardCharsets.US_ASCII));
                zip.closeEntry();
                if (runtime != null) writeRuntime(runtime, zip);
            }
        }
    }

    /// Copies only the runtime layout and licensing notices of an explicitly approved Windows distribution.
    private static void writeRuntime(Path runtime, ZipOutputStream zip) throws IOException {
        if (!Files.isRegularFile(runtime.resolve("release"), LinkOption.NOFOLLOW_LINKS))
            throw new IOException("缺少 Java release 文件");
        try (var java = Files.newInputStream(runtime.resolve("bin/java.exe"))) {
            if (java.read() != 'M' || java.read() != 'Z') throw new IOException("需要 Windows Java");
        }
        try (var paths = Files.walk(runtime)) {
            var iterator = paths.iterator();
            long size = 0;
            int entries = 3;
            while (iterator.hasNext()) {
                Path file = iterator.next();
                if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) continue;
                Path relative = runtime.relativize(file);
                String top = relative.getName(0).toString();
                if (!Set.of("bin", "lib", "conf", "legal", "jre", "release", "LICENSE", "NOTICE",
                        "DISCLAIMER", "ASSEMBLY_EXCEPTION", "THIRD_PARTY_README").contains(top)
                        && !(relative.getNameCount() == 1 && top.toLowerCase(Locale.ROOT)
                        .matches("(license|notice|readme|third.party.*|copying|disclaimer)([.].*)?"))) continue;
                long length = Files.size(file);
                size += length;
                if (++entries > 19000 || size > 1L << 30 || length > 1L << 30)
                    throw new IOException("Java 目录过大");
                zip.putNextEntry(new ZipEntry("runtime/" + relative.toString().replace(File.separatorChar, '/')));
                Files.copy(file, zip);
                zip.closeEntry();
            }
        }
    }

    /// Streams a bundled native launcher resource.
    private static long copyResource(String name, OutputStream output) throws IOException {
        try (var input = InstanceExecutable.class.getResourceAsStream(name)) {
            if (input == null) throw new FileNotFoundException(name);
            return input.transferTo(output);
        }
    }
}
