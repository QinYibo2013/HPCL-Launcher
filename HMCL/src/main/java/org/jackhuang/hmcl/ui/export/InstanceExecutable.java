package org.jackhuang.hmcl.ui.export;

import com.jfoenix.controls.*;
import javafx.beans.binding.Bindings;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.Region;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import org.jackhuang.hmcl.ui.construct.MessageDialogPane.MessageType;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.stage.DirectoryChooser;
import org.jackhuang.hmcl.game.HMCLGameRepository;
import org.jackhuang.hmcl.modpack.ModpackExportInfo;
import org.jackhuang.hmcl.modpack.modrinth.ModrinthModpackExportTask;
import org.jackhuang.hmcl.task.Task;
import org.jackhuang.hmcl.ui.Controllers;
import org.jackhuang.hmcl.ui.wizard.WizardController;
import org.jackhuang.hmcl.ui.wizard.WizardPage;
import org.jackhuang.hmcl.ui.wizard.WizardProvider;
import org.jackhuang.hmcl.util.SettingsMap;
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
            Controllers.dialog("请从构建好的 HPCL 启动器打开此向导。", "打包为单个文件", MessageType.WARNING);
            return;
        }
        Controllers.getDecorator().startWizard(new InstanceWizard(repository, version, launcher), "打包为单个文件");
    }

    private static final class InstanceWizard implements WizardProvider {
        private final HMCLGameRepository repository;
        private final String version;
        private final Path launcher;
        private final JFXCheckBox mods = new JFXCheckBox("模组（mods）");
        private final JFXCheckBox packs = new JFXCheckBox("资源包（resourcepacks）");
        private final JFXCheckBox shaders = new JFXCheckBox("光影（shaderpacks）");
        private final JFXCheckBox settings = new JFXCheckBox("显示与声音设置");
        private final JFXCheckBox save = new JFXCheckBox("加入一个可公开的存档");
        private final JFXCheckBox bundle = new JFXCheckBox("内置 Windows 便携 Java");
        private final JFXCheckBox permission = new JFXCheckBox("我确认所选文件允许再分发，且不含私人数据");
        private final JFXComboBox<String> policy = new JFXComboBox<>();
        private final JFXTextField world = new JFXTextField();
        private final JFXTextField runtime = new JFXTextField();
        private final JFXTextField location = new JFXTextField();
        private final WizardStep[] pages = new WizardStep[3];
        private @Nullable Path selectedOutput;

        InstanceWizard(HMCLGameRepository repository, String version, Path launcher) {
            this.repository = repository;
            this.version = version;
            this.launcher = launcher;
            policy.getItems().setAll("优先包内 Java", "每次询问", "优先本机 Java");
            policy.getSelectionModel().selectFirst();
            location.setText(Path.of(System.getProperty("user.home"), version + ".exe").toString());
        }

        @Override public void start(SettingsMap map) { }
        @Override public boolean cancel() { return true; }

        @Override
        public Node createPage(WizardController controller, int step, SettingsMap map) {
            if (pages[step] != null) return pages[step];
            JFXButton next = new JFXButton(step == 2 ? "开始打包" : "下一步");
            JFXButton previous = new JFXButton("上一步");
            previous.setVisible(step != 0);
            previous.setManaged(step != 0);
            previous.setOnAction(event -> controller.onPrev(false));
            JFXButton cancel = new JFXButton("取消");
            cancel.setOnAction(event -> controller.onCancel());
            Region gap = new Region();
            HBox.setHgrow(gap, Priority.ALWAYS);
            Label validation = new Label();
            validation.setWrapText(true);
            validation.visibleProperty().bind(validation.textProperty().isNotEmpty());
            validation.managedProperty().bind(validation.visibleProperty());
            HBox navigation = new HBox(10, cancel, gap, previous, next);
            navigation.setAlignment(Pos.CENTER_RIGHT);
            navigation.setPadding(new Insets(12, 20, 14, 20));

            VBox content = new VBox(12);
            content.setPadding(new Insets(16, 24, 14, 24));
            Label heading = new Label(version + " · Windows x64");
            heading.setStyle("-fx-font-size: 17px;");
            content.getChildren().add(heading);
            String title;
            if (step == 0) {
                title = "1 / 3  选择打包内容";
                var worldRow = directoryRow(world, "选择当前实例中确认可公开的存档",
                        repository.getRunDirectory(version).resolve("saves"));
                worldRow.disableProperty().bind(save.selectedProperty().not());
                content.getChildren().addAll(new Label("默认使用整合包下载清单，不复制账号信息。"),
                        mods, packs, shaders, settings, save, worldRow);
                next.setOnAction(event -> {
                    if (save.isSelected() && !isDirectory(world.getText())) {
                        validation.setText("请选择当前实例中的有效存档目录。");
                        return;
                    }
                    validation.setText("");
                    controller.onNext();
                });
            } else if (step == 1) {
                title = "2 / 3  配置 Java";
                var runtimeRow = directoryRow(runtime, "选择包含 bin/java.exe 和 release 的便携 Java", null);
                runtimeRow.disableProperty().bind(bundle.selectedProperty().not());
                content.getChildren().addAll(new Label("游戏 Java 启动策略"), policy, bundle, runtimeRow);
                next.setOnAction(event -> {
                    if (bundle.isSelected() && !validRuntime(runtime.getText())) {
                        validation.setText("请选择包含 bin/java.exe 和 release 的 Windows 便携 Java 目录。");
                        return;
                    }
                    validation.setText("");
                    controller.onNext();
                });
            } else {
                title = "3 / 3  确认并保存";
                Label summary = new Label();
                summary.setWrapText(true);
                summary.textProperty().bind(Bindings.createStringBinding(this::summary, mods.selectedProperty(), packs.selectedProperty(),
                        shaders.selectedProperty(), settings.selectedProperty(), save.selectedProperty(), bundle.selectedProperty(), policy.valueProperty()));
                JFXButton browse = new JFXButton("浏览…");
                browse.setOnAction(event -> {
                    FileChooser chooser = new FileChooser();
                    chooser.setTitle("保存实例 EXE");
                    chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Windows EXE", "*.exe"));
                    chooser.setInitialFileName(version + ".exe");
                    @Nullable File chosen = chooser.showSaveDialog(Controllers.getStage());
                    if (chosen != null) location.setText(chosen.getAbsolutePath());
                });
                var needsPermission = mods.selectedProperty().or(packs.selectedProperty()).or(shaders.selectedProperty())
                        .or(bundle.selectedProperty()).or(save.selectedProperty());
                permission.visibleProperty().bind(needsPermission);
                permission.managedProperty().bind(needsPermission);
                next.disableProperty().bind(needsPermission.and(permission.selectedProperty().not()));
                content.getChildren().addAll(summary, permission, new Label("输出位置"), pathRow(location, browse));
                next.setOnAction(event -> {
                    try {
                        Path output = Path.of(location.getText().trim()).toAbsolutePath();
                        if (output.getFileName() == null || !output.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".exe"))
                            throw new IllegalArgumentException("文件名应以 .exe 结尾");
                        if (Files.exists(output, LinkOption.NOFOLLOW_LINKS))
                            throw new IllegalArgumentException("输出文件已存在，请选择其他文件名");
                        if (!Files.isDirectory(output.getParent()))
                            throw new IllegalArgumentException("输出目录不存在");
                        selectedOutput = output;
                    } catch (RuntimeException error) {
                        validation.setText(error.getMessage());
                        return;
                    }
                    controller.onFinish();
                    controller.onEnd();
                });
            }
            content.getChildren().add(validation);
            ScrollPane scroll = new ScrollPane(content);
            scroll.setFitToWidth(true);
            return pages[step] = new WizardStep(title, scroll, navigation);
        }

        private String summary() {
            List<String> selected = new ArrayList<>(List.of("整合包下载清单"));
            if (mods.isSelected()) selected.add("模组");
            if (packs.isSelected()) selected.add("资源包");
            if (shaders.isSelected()) selected.add("光影");
            if (settings.isSelected()) selected.add("显示与声音设置");
            if (save.isSelected()) selected.add("一个存档");
            return "打包内容：" + String.join("、", selected) + "\nJava：" + policy.getValue()
                    + (bundle.isSelected() ? "（内置便携 Java）" : "（不内置 Java）");
        }

        @Override
        public @Nullable Object finish(SettingsMap map) {
            Map<String,String> categories = new LinkedHashMap<>();
            if (mods.isSelected()) categories.put("mods", ".jar");
            if (packs.isSelected()) categories.put("resourcepacks", ".zip");
            if (shaders.isSelected()) categories.put("shaderpacks", ".zip");
            @Nullable Path javaDir = bundle.isSelected() ? Path.of(runtime.getText().trim()) : null;
            @Nullable Path worldDir = save.isSelected() ? Path.of(world.getText().trim()) : null;
            Path output = Objects.requireNonNull(selectedOutput);
            String strategy = List.of("bundled", "ask", "local").get(policy.getSelectionModel().getSelectedIndex());
            boolean includeSettings = settings.isSelected();
            javafx.application.Platform.runLater(() -> startExport(repository, version, launcher, categories,
                    javaDir, strategy, includeSettings, worldDir, output));
            return null;
        }
    }

    private static boolean isDirectory(String text) {
        try {
            return !text.isBlank() && Files.isDirectory(Path.of(text.trim()));
        } catch (InvalidPathException error) {
            return false;
        }
    }

    private static boolean validRuntime(String text) {
        if (!isDirectory(text)) return false;
        Path dir = Path.of(text.trim());
        return Files.isRegularFile(dir.resolve("bin/java.exe")) && Files.isRegularFile(dir.resolve("release"));
    }

    private static HBox directoryRow(JFXTextField field, String title, @Nullable Path initial) {
        field.setPromptText("选择或输入目录");
        JFXButton button = new JFXButton("浏览…");
        button.setOnAction(event -> {
            DirectoryChooser chooser = new DirectoryChooser();
            chooser.setTitle(title);
            if (initial != null && Files.isDirectory(initial)) chooser.setInitialDirectory(initial.toFile());
            @Nullable File selected = chooser.showDialog(Controllers.getStage());
            if (selected != null) field.setText(selected.getAbsolutePath());
        });
        return pathRow(field, button);
    }

    private static HBox pathRow(JFXTextField field, JFXButton button) {
        HBox.setHgrow(field, Priority.ALWAYS);
        HBox row = new HBox(8, field, button);
        row.setAlignment(Pos.CENTER_LEFT);
        return row;
    }

    private static final class WizardStep extends BorderPane implements WizardPage {
        private final String title;

        private WizardStep(String title, Node content, Node navigation) {
            this.title = title;
            setCenter(content);
            setBottom(navigation);
        }

        @Override public String getTitle() { return title; }
    }

    /// Uses the same task progress and message surfaces as other version management operations.
    private static void startExport(HMCLGameRepository repository, String version, Path launcher,
                                    Map<String,String> categories, @Nullable Path runtime, String strategy,
                                    boolean includeSettings, @Nullable Path world, Path output) {
        Controllers.taskDialog(Task.runAsync(() -> export(repository, version, launcher, categories, runtime, strategy, includeSettings, world, output))
                .whenComplete(org.jackhuang.hmcl.task.Schedulers.javafx(), error -> {
                    if (error == null) {
                        Controllers.dialog(output + "\n" + output.toFile().length() + " B", "实例导出完成", MessageType.SUCCESS);
                    } else {
                        Controllers.dialog(error.toString(), "实例导出失败", MessageType.ERROR);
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
            InstanceOverrides.add(pack, repository.getVersionRoot(version), root, includeSettings, world);
            Path temporary = Files.createTempFile(output.getParent(), ".hpcl-", ".tmp");
            try {
                write(launcher, pack, runtime, strategy, temporary);
                try {
                    Files.createLink(output, temporary);
                } catch (FileAlreadyExistsException conflict) {
                    throw conflict;
                } catch (UnsupportedOperationException | FileSystemException unsupported) {
                    // FAT and some network drives do not support hard links.
                    var created = Files.newOutputStream(output, StandardOpenOption.CREATE_NEW);
                    try (created) {
                        Files.copy(temporary, created);
                    } catch (IOException failure) {
                        try {
                            Files.deleteIfExists(output);
                        } catch (IOException cleanup) {
                            failure.addSuppressed(cleanup);
                        }
                        throw failure;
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
                zip.setLevel(Deflater.BEST_SPEED);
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
