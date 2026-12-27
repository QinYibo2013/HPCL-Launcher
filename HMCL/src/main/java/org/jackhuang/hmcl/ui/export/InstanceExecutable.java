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

import com.jfoenix.controls.*;
import javafx.beans.property.SimpleIntegerProperty;
import org.jackhuang.hmcl.ui.pcl.PCLTheme;
import org.jackhuang.hmcl.ui.pcl.PCLCollapsibleCard;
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
import org.jackhuang.hmcl.Metadata;
import org.jackhuang.hmcl.game.HMCLGameRepository;
import org.jackhuang.hmcl.modpack.ModpackExportInfo;
import org.jackhuang.hmcl.modpack.modrinth.ModrinthModpackExportTask;
import org.jackhuang.hmcl.ui.construct.MessageDialogPane;
import org.jackhuang.hmcl.ui.Controllers;
import org.jackhuang.hmcl.ui.wizard.WizardController;
import org.jackhuang.hmcl.ui.wizard.WizardPage;
import org.jackhuang.hmcl.ui.wizard.WizardProvider;
import org.jackhuang.hmcl.util.SettingsMap;
import org.jackhuang.hmcl.ui.FXUtils;
import org.jackhuang.hmcl.util.io.JarUtils;
import org.jackhuang.hmcl.util.platform.OperatingSystem;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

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

    /// Single-page export form; selections are captured before the background task starts.
    @NotNullByDefault
    private static final class InstanceWizard implements WizardProvider {
        private final HMCLGameRepository repository;
        private final String version;
        private final Path launcher;
        /// Maps each visible file row to its exact relative path.
        private final Map<String, JFXCheckBox> files = new LinkedHashMap<>();
        /// Counts opted-in files so redistributable content requires confirmation.
        private final SimpleIntegerProperty count = new SimpleIntegerProperty();
        /// Name saved into the instance manifest.
        private final JFXTextField name = new JFXTextField();
        /// Release identifier saved into the instance manifest.
        private final JFXTextField release = new JFXTextField("1.0.0");
        /// Opt in to sharing only server names and addresses.
        private final JFXCheckBox servers = new JFXCheckBox("服务器列表（名称与地址）");
        /// Opt in to recognized Sodium configuration values.
        private final JFXCheckBox sodium = new JFXCheckBox("Sodium 性能设置");
        private final JFXCheckBox settings = new JFXCheckBox("显示与声音设置");
        private final JFXCheckBox save = new JFXCheckBox("单人游戏存档（导出 ZIP）");
        private final JFXCheckBox bundle = new JFXCheckBox("在包内添加对应版本的 Java");
        /// Immutable, metadata-free icon snapshot captured before the export starts.
        private @Nullable ExeIcon exeIcon;
        /// Ignore obsolete preview results.
        private int previewGeneration;
        private final JFXCheckBox permission = new JFXCheckBox("我已检查所选内容，确认可以分享");
        /// Packaging is independent from Java selection and never resets the form.
        private final JFXComboBox<String> mode = new JFXComboBox<>();
        /// World choices stay within the first recognized saves directory.
        private final JFXComboBox<String> world = new JFXComboBox<>();
        /// Parent directory of the displayed worlds, if any.
        private @Nullable Path saves;
        private @Nullable PortableJava portable;
        private volatile int request;
        private final JFXTextField location = new JFXTextField();

        private @Nullable Path selectedOutput;
        private @Nullable String language;

        InstanceWizard(HMCLGameRepository repository, String version, Path launcher) {
            this.repository = repository;
            this.version = version;
            this.launcher = launcher;
            name.setText(version);
            mode.getItems().setAll("标准模式（Go，打开 HPCL）", "Windows 兼容模式（独立直启）");
            mode.getSelectionModel().select(1);
            mode.setAccessibleText("EXE 打包模式");
            location.setText(Path.of(System.getProperty("user.home"), version + ".exe").toString());
        }

        @Override public void start(SettingsMap map) { }

        @Override public boolean cancel() { return true; }

        @Override
        public Node createPage(WizardController controller, int step, SettingsMap map) {
            Path game = repository.getInstance(new org.jackhuang.hmcl.game.GameInstanceID(version)).getRunDirectory();
            JFXButton next = new JFXButton("开始打包");
            next.getStyleClass().add("dialog-accept");
            JFXButton cancel = new JFXButton("取消");
            cancel.getStyleClass().add("dialog-cancel");
            cancel.setOnAction(event -> controller.onCancel());
            Region gap = new Region();
            HBox.setHgrow(gap, Priority.ALWAYS);
            Label validation = new Label();
            validation.setWrapText(true);
            validation.setMaxWidth(360);
            HBox navigation = new HBox(10, validation, gap, cancel, next);
            navigation.setAlignment(Pos.CENTER_RIGHT);
            navigation.setPadding(new Insets(10, 22, 12, 22));
            next.setMinWidth(110);
            next.setDefaultButton(true);
            cancel.setCancelButton(true);
            HBox identity = new HBox(10, new Label("整合包名称"), name, new Label("整合包版本"), release);
            identity.setAlignment(Pos.CENTER_LEFT);
            HBox.setHgrow(name, Priority.ALWAYS);
            release.setPrefColumnCount(6);
            name.setAccessibleText("整合包名称");
            release.setAccessibleText("整合包版本");
            location.setAccessibleText("输出位置");
            String minecraft = repository.getInstance(new org.jackhuang.hmcl.game.GameInstanceID(version)).getVersion().toString();
            var analyzer = repository.getInstance(new org.jackhuang.hmcl.game.GameInstanceID(version)).getAnalyzer();
            List<String> components = new ArrayList<>(List.of("Minecraft " + minecraft));
            for (var mark : analyzer) {
                if (mark.componentType().getPatchId().equals("game")) continue;
                String component = switch (mark.componentType().getPatchId()) {
                    case "fabric" -> "Fabric";
                    case "quilt" -> "Quilt";
                    case "forge" -> "Forge";
                    case "neoforge" -> "NeoForge";
                    default -> mark.componentType().getPatchId();
                };
                components.add(component + " " + mark.version());
            }
            JFXCheckBox base = new JFXCheckBox("游戏本体    " + String.join(" · ", components));
            base.setSelected(true);
            base.setDisable(true);
            Label privacy = new Label("不会导出启动器账号、登录令牌或命令历史。");
            privacy.setWrapText(true);
            VBox gameOptions = indent(settings, privacy);
            sodium.setDisable(!Files.isRegularFile(game.resolve("config/sodium-options.json"), LinkOption.NOFOLLOW_LINKS));
            servers.setDisable(!Files.isRegularFile(game.resolve("servers.dat"), LinkOption.NOFOLLOW_LINKS));
            for (Path candidate : List.of(Metadata.CURRENT_DIRECTORY.resolve(".minecraft/saves"),
                    launcher.toAbsolutePath().getParent().resolve(".minecraft/saves"), game.resolve("saves"))) {
                List<String> worlds = discoverWorlds(candidate);
                if (!worlds.isEmpty()) {
                    saves = candidate;
                    world.getItems().setAll(worlds);
                    break;
                }
            }
            save.setDisable(saves == null);
            Label worldFolder = new Label(saves == null ? "没有找到单人游戏存档" : "存档来源：" + saves);
            worldFolder.setWrapText(true);
            world.setPromptText("选择要导出的存档");
            world.setAccessibleText("单人游戏存档");
            world.setMaxWidth(Double.MAX_VALUE);
            VBox worldRow = new VBox(6, worldFolder, world);
            worldRow.visibleProperty().bind(save.selectedProperty());
            worldRow.managedProperty().bind(worldRow.visibleProperty());
            if (saves == null) save.setTooltip(new javafx.scene.control.Tooltip("未在 .minecraft/saves 或当前实例中找到存档"));
            save.selectedProperty().addListener((observable, old, selected) -> {
                String value = location.getText();
                String previous = selected ? ".exe" : ".zip";
                if (value.toLowerCase(Locale.ROOT).endsWith(previous))
                    location.setText(value.substring(0, value.length() - previous.length()) + outputSuffix(selected));
            });
            VBox choices = new VBox(8, base, gameOptions, fileGroup(game, "模组", "mods", ".jar"),
                    indent(sodium), fileGroup(game, "资源包", "resourcepacks", ".zip"),
                    fileGroup(game, "光影包", "shaderpacks", ".zip"),
                    fileGroup(game, "截图", "screenshots", ".png"), save, indent(worldRow), servers);
            Label runtimeRow = new Label();
            runtimeRow.setWrapText(true);
            Label javaHint = new Label("自动添加适合当前游戏版本的 Java 运行环境，使目标电脑无需额外安装 Java。启用后将增加导出文件体积。");
            javaHint.setWrapText(true);
            var waiting = new javafx.beans.property.SimpleBooleanProperty();
            bundle.selectedProperty().addListener((o, before, enabled) -> {
                int ticket = ++request;
                portable = null;
                waiting.set(enabled);
                if (!enabled) return;
                runtimeRow.setText("正在检查 Windows x64 便携 Java…");
                java.util.concurrent.CompletableFuture.supplyAsync(() -> {
                    try {
                        int major = CompatPackage.requiredJava(repository, version, minecraft);
                        return PortableJava.find(major,
                            msg -> javafx.application.Platform.runLater(() -> {
                                if (ticket == request) runtimeRow.setText(msg);
                            }), () -> ticket != request);
                    } catch (Exception ex) {
                        throw new java.util.concurrent.CompletionException(ex);
                    }
                }).whenCompleteAsync((result, failure) -> {
                    if (ticket != request) return;
                    if (failure != null) {
                        runtimeRow.setText("无法准备便携 Java，取消勾选后可重试。" + failure.getCause().getMessage());
                        return;
                    }
                    portable = result;
                    runtimeRow.setText("Temurin Java " + result.major() + "（Windows x64），预计增加约 "
                            + ((result.bytes() + 1048575) >> 20) + " MiB（压缩前）");
                    waiting.set(false);
                }, javafx.application.Platform::runLater);
            });
            runtimeRow.visibleProperty().bind(bundle.selectedProperty());
            runtimeRow.managedProperty().bind(runtimeRow.visibleProperty());
            Label hint = new Label("使用原生 Windows 启动程序，提高对 Windows 7 等旧版系统的兼容性。实际游戏兼容性仍取决于 Java、Minecraft、模组及显卡驱动。");
            hint.setWrapText(true);
            Label argumentHint = new Label("兼容模式仅传递可共享的内存、GC、窗口尺寸和全屏选项。含其他参数的整组设置将省略。仅本地用户名直启，不使用 HPCL 或 JavaFX。需要已安装完整游戏和 Windows x64 依赖；缺失时请先补全。请仅在有权使用与复制游戏文件时制作个人副本。");
            argumentHint.setWrapText(true);
            argumentHint.visibleProperty().bind(hint.visibleProperty());
            argumentHint.managedProperty().bind(hint.visibleProperty());
            hint.visibleProperty().bind(mode.getSelectionModel().selectedIndexProperty().isEqualTo(1));
            hint.managedProperty().bind(hint.visibleProperty());
            var languages = new LanguagePicker(repository, version);
            PCLCollapsibleCard advanced = new PCLCollapsibleCard("高级选项", new VBox(10,
                    bundle, javaHint, runtimeRow, languages));
            JFXButton browse = new JFXButton("浏览…");
            browse.setOnAction(event -> {
                FileChooser chooser = new FileChooser();
                String suffix = outputSuffix(save.isSelected());
                chooser.setTitle(save.isSelected() ? "保存含存档的 ZIP" : "保存实例 EXE");
                chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter(save.isSelected() ? "ZIP 压缩包" : "Windows EXE", "*" + suffix));
                String proposed = name.getText().strip();
                chooser.setInitialFileName((safeName(proposed) ? proposed : version) + suffix);
                @Nullable File chosen = chooser.showSaveDialog(Controllers.getStage());
                if (chosen != null) location.setText(chosen.getAbsolutePath());
            });
            var needsPermission = mode.getSelectionModel().selectedIndexProperty().isEqualTo(1).or(count.greaterThan(0)).or(servers.selectedProperty())
                    .or(bundle.selectedProperty()).or(save.selectedProperty());
            mode.valueProperty().addListener((o, old, value) -> {
                permission.setSelected(false);
                permission.setText(mode.getSelectionModel().getSelectedIndex() == 1 ?
                        "我有权复制所选游戏和依赖，仅供个人使用，不公开分发" : "我已检查所选内容，确认可以分享");
            });
            permission.setText("我有权复制所选游戏和依赖，仅供个人使用，不公开分发");
            permission.visibleProperty().bind(needsPermission);
            permission.managedProperty().bind(needsPermission);
            var confirmRequired = needsPermission.and(permission.selectedProperty().not());
            next.disableProperty().bind(confirmRequired);
            confirmRequired.addListener((observable, old, required) ->
                    validation.setText(required ? "请在输出位置下方确认所选内容可分享。" : ""));
            var iconMode = new JFXComboBox<String>();
            iconMode.getItems().setAll("使用默认 HPCL 图标", "使用当前游戏实例图标", "选择本地自定义图片");
            iconMode.getSelectionModel().selectFirst();
            var crop = new JFXCheckBox("居中裁剪（不选则透明填充）");
            var preview = new javafx.scene.image.ImageView();
            preview.setFitWidth(48);
            preview.setFitHeight(48);
            var chooseIcon = new JFXButton("选择图片…");
            var resetIcon = new JFXButton("恢复默认");
            var chosen = new javafx.beans.property.SimpleObjectProperty<Path>();
            var pending = new javafx.beans.property.SimpleBooleanProperty();
            next.disableProperty().unbind();
            next.disableProperty().bind(confirmRequired.or(pending).or(waiting));
            Runnable refresh = () -> {
                boolean cropValue = crop.isSelected();
                int generation = ++previewGeneration;
                int kind = iconMode.getSelectionModel().getSelectedIndex();
                @Nullable Path file = kind == 1 ? repository.getInstance(new org.jackhuang.hmcl.game.GameInstanceID(version)).getIconFile() : chosen.get();
                exeIcon = null;
                preview.setImage(null);
                pending.set(true);
                validation.setText("");
                if (kind == 2 && file == null) {
                    validation.setText(kind == 1 ? "实例未设置本地图标，请选择图片或恢复默认。" : "请选择图标文件。");
                    return;
                }
                @Nullable javafx.scene.image.Image fallback = kind == 1 && file == null ? repository.getInstance(new org.jackhuang.hmcl.game.GameInstanceID(version)).getIconImage() : null;
                int width = fallback == null ? 0 : (int)fallback.getWidth();
                int height = fallback == null ? 0 : (int)fallback.getHeight();
                int[] pixels = new int[width * height];
                if (fallback != null && fallback.getPixelReader() != null)
                    fallback.getPixelReader().getPixels(0,0,width,height,javafx.scene.image.PixelFormat.getIntArgbInstance(),pixels,0,width);
                java.util.concurrent.CompletableFuture.supplyAsync(() -> {
                    if (fallback != null) {
                        try { return ExeIcon.fromPixels(width,height,pixels,cropValue); }
                        catch (IOException e) { throw new UncheckedIOException(e); }
                    }
                    try {
                        if (kind == 0) {
                            try (var in = Objects.requireNonNull(ExeIcon.class.getResourceAsStream("/assets/default-game.ico"))) {
                                return new ExeIcon(in, false);
                            }
                        }
                        return new ExeIcon(Objects.requireNonNull(file), cropValue);
                    } catch (IOException ex) { throw new UncheckedIOException(ex); }
                }).whenCompleteAsync((image, error) -> {
                    if (generation != previewGeneration) return;
                    if (error != null) {
                        validation.setText("无法读取图标，请选择其他图片。");
                        return;
                    }
                    preview.setImage(new javafx.scene.image.Image(new ByteArrayInputStream(image.frames[4])));
                    exeIcon = image;
                    pending.set(false);
                }, javafx.application.Platform::runLater);
            };
            iconMode.setOnAction(event -> refresh.run());
            crop.setOnAction(event -> refresh.run());
            resetIcon.setOnAction(event -> {
                crop.setSelected(false);
                iconMode.getSelectionModel().selectFirst();
                refresh.run();
            });
            chooseIcon.setOnAction(event -> {
                FileChooser picker = new FileChooser();
                picker.getExtensionFilters().add(new FileChooser.ExtensionFilter("图片", "*.png","*.jpg","*.jpeg","*.bmp","*.ico","*.PNG","*.JPG","*.JPEG","*.BMP","*.ICO"));
                @Nullable File selected = picker.showOpenDialog(Controllers.getStage());
                if (selected != null) {
                    chosen.set(selected.toPath());
                    iconMode.getSelectionModel().select(2);
                    refresh.run();
                }
            });
            refresh.run();
            var icons = new javafx.scene.layout.FlowPane(10,8,preview,iconMode,chooseIcon,resetIcon,crop);
            VBox content = new VBox(12, PCLTheme.createFlowCard("基本信息", identity), PCLTheme.createFlowCard("导出内容列表", choices),
                    PCLTheme.createFlowCard("EXE 打包模式", mode, hint, argumentHint),
                    PCLTheme.createFlowCard("自定义 EXE 图标", icons), advanced,
                    PCLTheme.createFlowCard("输出位置", pathRow(location, browse), permission));
            content.setPadding(new Insets(16, 22, 14, 22));
            next.setOnAction(event -> {
                    try {
                        String id = name.getText().strip();
                        if (id.length() > 100 || !HMCLGameRepository.isValidInstanceId(id) || !safeName(id))
                            throw new IllegalArgumentException("请输入有效的包名");
                        String packVersion = release.getText().strip();
                        if (packVersion.isEmpty() || packVersion.length() > 64 || packVersion.chars().anyMatch(Character::isISOControl))
                            throw new IllegalArgumentException("请输入有效的整合包版本");
                        if (mode.getSelectionModel().getSelectedIndex() < 0)
                            throw new IllegalArgumentException("请选择 EXE 打包模式");
                        if (bundle.isSelected() && portable == null)
                            throw new IllegalArgumentException("请等待便携 Java 准备完成");
                        if (save.isSelected() && (saves == null || world.getValue() == null))
                            throw new IllegalArgumentException("请从列表中选择一个单人存档");
                        Path output = Path.of(location.getText().trim()).toAbsolutePath().normalize();
                        String suffix = outputSuffix(save.isSelected());
                        if (output.getFileName() == null || !output.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(suffix))
                            throw new IllegalArgumentException("文件名应以 " + suffix + " 结尾");
                        if (Files.exists(output, LinkOption.NOFOLLOW_LINKS))
                            throw new IllegalArgumentException("输出文件已存在，请选择其他文件名");
                        if (!Files.isDirectory(output.getParent()))
                            throw new IllegalArgumentException("输出目录不存在");
                        language = languages.code();
                    selectedOutput = output;
                    } catch (RuntimeException error) {
                        validation.setText(error.getMessage());
                        return;
                    }
                    Runnable confirmed = () -> {
                        controller.onFinish();
                        controller.onEnd();
                    };
                    if (save.isSelected())
                        Controllers.confirm(saveNotice(), "含单人存档的 ZIP", MessageType.QUESTION, confirmed, () -> {});
                    else confirmed.run();
                });
            ScrollPane scroll = new ScrollPane(content);
            scroll.setFitToWidth(true);
            return new WizardStep(version, scroll, navigation);
        }

        /// Displays only supported top-level files; the parent checkbox toggles these exact children.
        private VBox fileGroup(Path game, String label, String folder, String suffix) {
            JFXCheckBox all = new JFXCheckBox(label);
            VBox children = indent();
            Path dir = game.resolve(folder);
            List<JFXCheckBox> group = new ArrayList<>();
            if (Files.isDirectory(dir, LinkOption.NOFOLLOW_LINKS)) {
                try (var list = Files.list(dir)) {
                    for (Path file : list.sorted().toList()) {
                        String filename = file.getFileName().toString();
                        if (!safeName(filename) || !filename.toLowerCase(Locale.ROOT).endsWith(suffix)
                                || !Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) continue;
                        JFXCheckBox child = new JFXCheckBox(filename);
                        child.setWrapText(true);
                        child.setMaxWidth(Double.MAX_VALUE);
                        group.add(child);
                        files.put(folder + "/" + filename, child);
                        children.getChildren().add(child);
                    }
                } catch (IOException | UncheckedIOException failure) {
                    children.getChildren().add(new Label("无法读取目录：" + folder));
                }
            }
            SimpleIntegerProperty selected = new SimpleIntegerProperty();
            for (var child : group) child.selectedProperty().addListener((o, old, value) -> {
                int delta = value ? 1 : -1;
                count.set(count.get() + delta);
                selected.set(selected.get() + delta);
                all.setSelected(selected.get() == group.size());
                all.setIndeterminate(selected.get() > 0 && selected.get() < group.size());
            });
            all.setDisable(group.isEmpty());
            all.setTooltip(new javafx.scene.control.Tooltip(group.isEmpty() ? "没有可打包的文件" : "切换这一组中的所有文件"));
            all.setOnAction(e -> {
                boolean enable = selected.get() != group.size();
                group.forEach(child -> child.setSelected(enable));
            });
            return new VBox(5, all, children);
        }

        @Override
        public @Nullable Object finish(SettingsMap map) {
            Set<String> selected = new LinkedHashSet<>();
            files.forEach((key, box) -> { if (box.isSelected()) selected.add(key); });
            var contents = new Contents(name.getText().strip(), release.getText().strip(), Set.copyOf(selected),
                    sodium.isSelected(), servers.isSelected());
            @Nullable PortableJava javaDir = bundle.isSelected() ? Objects.requireNonNull(portable) : null;
            @Nullable Path worldDir = save.isSelected() ? Objects.requireNonNull(saves).resolve(
                    Objects.requireNonNull(world.getValue())) : null;
            Path output = Objects.requireNonNull(selectedOutput);
            String strategy = javaDir == null ? "local" : "bundled";
            boolean includeSettings = settings.isSelected();
            boolean compat = switch (mode.getSelectionModel().getSelectedIndex()) {
                case 0 -> false;
                case 1 -> true;
                default -> throw new IllegalStateException("请选择 EXE 打包模式");
            };
            javafx.application.Platform.runLater(() -> startExport(repository, version, launcher, contents,
                    javaDir, strategy, includeSettings, worldDir, output, compat, Objects.requireNonNull(exeIcon), language));
            return null;
        }
    }

    /// Exact file choices captured on the UI thread before export.
    @NotNullByDefault
    record Contents(String name, String release, @Unmodifiable Set<String> files, boolean sodium, boolean servers) {}

    private static VBox indent(Node... nodes) {
        VBox box = new VBox(6, nodes);
        box.setPadding(new Insets(0, 0, 0, 24));
        return box;
    }

    static boolean safeName(String name) {
        return !name.isBlank() && !name.endsWith(".") && !name.endsWith(" ")
                && !name.matches("(?i)(con|prn|aux|nul|com[1-9]|lpt[1-9])([.].*)?")
                && name.chars().noneMatch(c -> c < 32 || "<>:\"/\\|?*".indexOf(c) >= 0);
    }

    /// Lists real worlds, rather than treating unrelated folders or symlinks as saves.
    static @Unmodifiable List<String> discoverWorlds(Path folder) {
        if (!Files.isDirectory(folder.getParent(), LinkOption.NOFOLLOW_LINKS)
                || !Files.isDirectory(folder, LinkOption.NOFOLLOW_LINKS)) return List.of();
        try (var paths = Files.list(folder)) {
            return paths.filter(path -> Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)
                            && safeName(path.getFileName().toString()) && path.getFileName().toString().length() <= 100
                            && Files.isRegularFile(path.resolve("level.dat"), LinkOption.NOFOLLOW_LINKS))
                    .map(path -> path.getFileName().toString()).sorted(String.CASE_INSENSITIVE_ORDER).toList();
        } catch (IOException | UncheckedIOException error) {
            return List.of();
        }
    }

    /// Chooses ZIP only when a world will be included.
    private static String outputSuffix(boolean hasSave) {
        return hasSave ? ".zip" : ".exe";
    }

    /// Explains the portable layout before any output is written.
    private static String saveNotice() {
        String detail = switch (OperatingSystem.CURRENT_OS) {
            case MACOS -> "\n\nmacOS：在 Finder 中按 ⌘ + Shift + . 显示隐藏文件。";
            case LINUX, FREEBSD -> "\n\nLinux：GNOME 文件按 Ctrl + H；KDE Dolphin 按 Alt + .，或在菜单中选择「显示隐藏文件」。";
            default -> "";
        };
        return "请完整解压 ZIP。单人存档放在启动文件同一文件夹下的 .minecraft 中。"
                + "请勿删除 .minecraft 文件夹，也不要只把启动文件单独移走。\n\n"
                + "请关闭游戏后再导出。此包包含 Windows x64 启动文件；存档副本不包含玩家背包等个人数据。"
                + detail;
    }

    private static HBox pathRow(JFXTextField field, JFXButton button) {
        HBox.setHgrow(field, Priority.ALWAYS);
        HBox row = new HBox(8, field, button);
        row.setAlignment(Pos.CENTER_LEFT);
        return row;
    }

    /// Keeps the action bar outside the scrolling form.
    @NotNullByDefault
    private static final class WizardStep extends BorderPane implements WizardPage {
        private final String title;

        private WizardStep(String title, Node content, Node navigation) {
            this.title = title;
            setCenter(content);
            setBottom(navigation);
        }

        @Override public String getTitle() { return title; }
    }

    /// Poll bounded progress snapshots on the FX thread while the exporter owns temporary files.
    private static void startExport(HMCLGameRepository repository, String version, Path launcher,
                                    Contents contents, @Nullable PortableJava runtime, String strategy,
                                    boolean includeSettings, @Nullable Path world, Path output, boolean compat, ExeIcon icon,
                                    @Nullable String language) {
        var progress = new ExportProgress(runtime != null, language != null, world != null, compat);
        var heading = new Label("正在导出游戏 · " + contents.name());
        heading.getStyleClass().add("jfx-layout-heading");
        heading.setWrapText(true);
        var phase = new Label("正在分析游戏实例");
        var bar = new javafx.scene.control.ProgressBar(0);
        bar.setMaxWidth(Double.MAX_VALUE);
        var details = new Label();
        details.setWrapText(true);
        var file = new Label();
        file.setMinWidth(0);
        file.setTextOverrun(javafx.scene.control.OverrunStyle.CENTER_ELLIPSIS);
        var log = new javafx.scene.control.TextArea();
        log.setEditable(false);
        log.setPrefRowCount(5);
        var history = new javafx.scene.control.TitledPane("详细日志", log);
        history.setExpanded(false);
        var cancel = new JFXButton("取消导出");
        cancel.getStyleClass().add("hpcl-pcl-button");
        cancel.setCancelButton(true);
        cancel.setOnAction(e -> progress.cancel());
        var actions = new HBox(cancel);
        actions.setAlignment(Pos.CENTER_RIGHT);
        var dialog = new VBox(10, heading, phase, bar, details, file, history, actions);
        dialog.getStyleClass().addAll("jfx-dialog-layout", "hpcl-themed-message", "hpcl-export-progress");
        dialog.setPrefWidth(480);
        dialog.setMaxSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);
        dialog.setPadding(new Insets(20));
        var timer = new javafx.animation.Timeline(new javafx.animation.KeyFrame(javafx.util.Duration.millis(150), e -> {
            var state = progress.snapshot();
            phase.setText(state.phase());
            details.setText(state.details());
            file.setText(state.file());
            bar.setProgress(state.overall());
            cancel.setDisable(!state.canCancel());
            if (!log.getText().equals(state.log())) {
                log.setText(state.log());
                log.positionCaret(log.getLength());
            }
        }));
        timer.setCycleCount(javafx.animation.Animation.INDEFINITE);
        Controllers.dialog(dialog);
        timer.play();
        java.util.concurrent.CompletableFuture.runAsync(() -> {
            try {
                export(repository, version, launcher, contents, runtime, strategy, includeSettings, world, output,
                        compat, icon, language, progress);
            } catch (Exception e) {
                throw new java.util.concurrent.CompletionException(e);
            }
        }, runnable -> {
            var thread = new Thread(runnable, "HPCL-Instance-Export");
            thread.setDaemon(true);
            thread.start();
        }).whenCompleteAsync((ignored, error) -> {
            timer.stop();
            dialog.fireEvent(new org.jackhuang.hmcl.ui.construct.DialogCloseEvent());
            if (progress.cancelled()) return;
            if (error == null) {
                bar.setProgress(1);
                Controllers.dialog(new MessageDialogPane.Builder(output.toString(), "实例导出完成", MessageType.SUCCESS)
                        .addAction("打开文件夹", () -> FXUtils.openFolder(output.getParent())).ok(null).build());
            } else {
                var cause = error.getCause() == null ? error : error.getCause();
                Controllers.dialog(progress.snapshot().phase() + "\n" + cause, "实例导出失败", MessageType.ERROR);
            }
        }, javafx.application.Platform::runLater);
    }

    /// Whitelists individual top-level content files and delegates dependency resolution to the pack exporter.
    private static void export(HMCLGameRepository repository, String version, Path launcher,
                               Contents contents, @Nullable PortableJava javaPack, String strategy, boolean includeSettings, @Nullable Path world, Path output, boolean compat, ExeIcon icon,
                               @Nullable String language, ExportProgress progress) throws Exception {
        progress.phase("正在分析游戏实例");
        if (Files.exists(output, LinkOption.NOFOLLOW_LINKS)) throw new FileAlreadyExistsException(output.toString());
        var analyzer = repository.getInstance(new org.jackhuang.hmcl.game.GameInstanceID(version)).getAnalyzer();
        if (!compat) for (var component : analyzer) {
            if (!Set.of("game", "forge", "neoforge", "fabric", "quilt").contains(component.componentType().getPatchId()))
                throw new IOException("Modrinth 清单无法重建此组件：" + component.componentType().getPatchId());
        }
        progress.phase("正在检查游戏文件");
        List<String> allowed = new ArrayList<>();
        // An empty whitelist means "include everything" to the legacy exporter.
        allowed.add("/");
        Path root = repository.getInstance(new org.jackhuang.hmcl.game.GameInstanceID(version)).getRunDirectory();
        for (String relative : contents.files()) {
            progress.file(relative);
            String[] parts = relative.split("/", -1);
            if (parts.length != 2 || !safeName(parts[1]) || !Set.of("mods", "resourcepacks", "shaderpacks", "screenshots").contains(parts[0]))
                throw new IOException("不支持的文件：" + relative);
            if (!Files.isDirectory(root.resolve(parts[0]), LinkOption.NOFOLLOW_LINKS)
                    || !Files.isRegularFile(root.resolve(relative), LinkOption.NOFOLLOW_LINKS))
                throw new IOException("所选文件已变更：" + relative);
            if (parts[0].equals("screenshots")) continue;
            if (!allowed.contains(parts[0])) allowed.add(parts[0]);
            allowed.add(relative);
        }
        ModpackExportInfo info = new ModpackExportInfo().setName(contents.name()).setVersion(contents.release()).setWhitelist(allowed);
        Path pack = Files.createTempFile("hpcl-instance-", ".mrpack");
        Path runtime = null;
        try {
            if (javaPack != null) {
                progress.phase("正在准备 Java 运行环境");
                runtime = Files.createTempDirectory("hpcl-temurin-");
                javaPack.unpack(runtime);
            }
            progress.phase(compat ? "正在准备实例文件容器" : "正在检查依赖并压缩整合包");
            if (compat) {
                try (var empty = new ZipOutputStream(Files.newOutputStream(pack))) { empty.finish(); }
            } else new ModrinthModpackExportTask(repository.getInstance(new org.jackhuang.hmcl.game.GameInstanceID(version)), info, pack).execute();
            progress.phase(compat ? "正在处理所选配置和附加文件" : "正在处理模组、资源包及所选文件");
            InstanceOverrides.add(pack, repository.getInstanceRoot(new org.jackhuang.hmcl.game.GameInstanceID(version)), root, includeSettings, world, contents, !compat, language, progress);
            Path temporary = Files.createTempFile(output.getParent(), ".hpcl-", ".tmp");
            try {
                @Nullable CompatPackage spec = null;
                if (compat) {
                    progress.phase("正在检查模组、资源包及游戏依赖，生成启动配置");
                    var settings = repository.getEffectiveGameSettings(new org.jackhuang.hmcl.game.GameInstanceID(version));
                    spec = CompatPackage.describe(repository, version, contents,
                            settings.getInheritable(org.jackhuang.hmcl.setting.GameSettings::jvmOptionsProperty),
                            settings.getInheritable(org.jackhuang.hmcl.setting.GameSettings::gameArgumentsProperty),
                            settings.getInheritable(org.jackhuang.hmcl.setting.GameSettings::maxMemoryProperty));
                    spec.progress = progress;
                }
                if (world != null) writePortableZip(launcher, pack, runtime, strategy, contents.name(), temporary, spec, icon, progress);
                else if (spec != null) spec.write(pack, runtime, strategy, false, temporary, icon);
                else write(launcher, pack, runtime, strategy, false, temporary, icon, progress);
                progress.phase("正在校验导出文件");
                ExportProgress.verify(temporary, compat, world != null ? contents.name() : null);
                progress.publish();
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
            if (runtime != null) {
                try (var paths = Files.walk(runtime)) {
                    for (var file : paths.sorted(java.util.Comparator.reverseOrder()).toList())
                        Files.deleteIfExists(file);
                }
            }
        }
    }

    /// Builds a portable bundle containing a launcher, a human-readable guide and a sibling world copy.
    private static void writePortableZip(Path launcher, Path pack, @Nullable Path runtime,
                                         String strategy, String name, Path output, @Nullable CompatPackage spec, ExeIcon icon, ExportProgress progress) throws IOException {
        Path executable = Files.createTempFile(output.getParent(), ".hpcl-launch-", ".exe");
        try {
            if (spec == null) write(launcher, pack, runtime, strategy, true, executable, icon, progress);
            else spec.write(pack, runtime, strategy, true, executable, icon);
            ExportProgress.verify(executable, spec != null, null);
            try (var zip = new ZipOutputStream(new BufferedOutputStream(Files.newOutputStream(output)));
                 var archive = FileSystems.newFileSystem(pack)) {
                zip.setLevel(Deflater.BEST_SPEED);
                Path saves = archive.getPath("/client-overrides/saves");
                try (var paths = Files.walk(saves)) {
                    var entries = paths.filter(Files::isRegularFile).toList();
                    long size = Files.size(executable);
                    for (Path path : entries) size += Files.size(path);
                    progress.begin("正在压缩 EXE 和存档", entries.size() + 1, size);
                    zip.putNextEntry(new ZipEntry(name + ".exe"));
                    progress.copy(name + ".exe", executable, zip);
                    zip.closeEntry();
                    for (Path file : entries) {
                        String relative = ".minecraft/saves/" + saves.relativize(file);
                        zip.putNextEntry(new ZipEntry(relative));
                        progress.copy(relative, file, zip);
                        zip.closeEntry();
                    }
                }
                zip.putNextEntry(new ZipEntry("解压和存档说明.txt"));
                zip.write(("请完整解压后在 Windows x64 上打开 " + name + ".exe。\r\n"
                        + "不要删除与 EXE 同目录的 .minecraft，也不要单独移动 EXE。\r\n"
                        + (spec != null ? "游戏进度保存在 .minecraft/saves。\r\n" : ".minecraft/saves 中是随包提供的存档副本。启动器安装后从实例内读取存档；"
                        + "之后的进度保存在 .minecraft/versions 下。\r\n")
                        + "macOS Finder 显示隐藏文件：Command + Shift + .\r\n"
                        + "Linux GNOME 文件：Ctrl + H；KDE Dolphin：Alt + .。\r\n")
                        .getBytes(java.nio.charset.StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        } finally {
            Files.deleteIfExists(executable);
        }
    }

    /// Appends a fixed-name archive to the native bootstrap. A JAR receives HPCL's normal native launcher prefix.
    private static void write(Path launcher, Path pack, @Nullable Path runtime, String strategy, boolean portable, Path output, ExeIcon icon, ExportProgress progress) throws IOException {
        progress.phase("正在处理 EXE 图标");
        try (var raw = new BufferedOutputStream(Files.newOutputStream(output))) {
            try (var stub = Objects.requireNonNull(ExeIcon.class.getResourceAsStream("/assets/instance-bootstrap.exe"))) {
                raw.write(icon.apply(stub.readAllBytes()));
            }
            Map<String, Path> files = new LinkedHashMap<>();
            files.put("HPCL.exe", launcher);
            files.put("modpack.mrpack", pack);
            if (runtime != null) writeRuntime(runtime, files);
            progress.writing(files.values());
            try (var zip = new ZipOutputStream(raw); var input = new BufferedInputStream(Files.newInputStream(launcher))) {
                zip.setLevel(Deflater.BEST_SPEED);
                zip.putNextEntry(new ZipEntry("HPCL.exe"));
                input.mark(2);
                boolean nativeExe = input.read() == 'M' && input.read() == 'Z';
                input.reset();
                long prefix = nativeExe ? 0 : copyResource("/assets/HMCLauncher.exe", zip);
                if (prefix + Files.size(launcher) > 2L << 30 || Files.size(pack) > 2L << 30)
                    throw new IOException("单项超过 2 GiB");
                progress.copy("HPCL.exe", input, zip);
                zip.closeEntry();
                zip.putNextEntry(new ZipEntry("modpack.mrpack"));
                progress.copy("modpack.mrpack", pack, zip);
                zip.closeEntry();
                zip.putNextEntry(new ZipEntry("java-policy.txt"));
                zip.write(strategy.getBytes(java.nio.charset.StandardCharsets.US_ASCII));
                zip.closeEntry();
                if (portable) {
                    zip.putNextEntry(new ZipEntry("portable-world.txt"));
                    zip.write('1');
                    zip.closeEntry();
                }
                for (var entry : files.entrySet()) {
                    if (entry.getValue().equals(launcher) || entry.getValue().equals(pack)) continue;
                    zip.putNextEntry(new ZipEntry(entry.getKey()));
                    progress.copy(entry.getKey(), entry.getValue(), zip);
                    zip.closeEntry();
                }
            }
        }
    }

    /// Copies only the runtime layout and licensing notices of an explicitly approved Windows distribution.
    private static void writeRuntime(Path runtime, Map<String, Path> files) throws IOException {
        if (!Files.isRegularFile(runtime.resolve("release"), LinkOption.NOFOLLOW_LINKS))
            throw new IOException("缺少 Java release 文件");
        try (var java = Files.newInputStream(runtime.resolve("bin/java.exe"))) {
            if (java.read() != 'M' || java.read() != 'Z') throw new IOException("需要 Windows Java");
        }
        visitRuntime(runtime, files::put);
    }

    /// Streams only files permitted by both exporters.
    interface RuntimeVisitor {
        /// Receives a slash-separated relative path and its source.
        void accept(String name, Path file) throws IOException;
    }

    /// Shares the original distribution and licence allowlist.
    static void visitRuntime(Path runtime, RuntimeVisitor visitor) throws IOException {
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
                        "jmods", "include", "man", "demo", "sample", "DISCLAIMER", "ASSEMBLY_EXCEPTION", "THIRD_PARTY_README").contains(top)
                        && !(relative.getNameCount() == 1 && top.toLowerCase(Locale.ROOT)
                        .matches("(license|notice|readme|third.party.*|copying|disclaimer)([.].*)?"))) continue;
                long length = Files.size(file);
                size += length;
                if (++entries > 19000 || size > 1L << 30 || length > 1L << 30)
                    throw new IOException("Java 目录过大");
                visitor.accept("runtime/" + relative.toString().replace(File.separatorChar, '/'), file);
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
