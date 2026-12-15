package org.jackhuang.hmcl.game;

import javafx.scene.control.*;
import javafx.scene.layout.VBox;
import javafx.stage.DirectoryChooser;
import javafx.stage.FileChooser;
import org.jackhuang.hmcl.java.JavaManager;
import org.jackhuang.hmcl.java.JavaInfo;
import org.jackhuang.hmcl.java.JavaRuntime;
import org.jackhuang.hmcl.task.Schedulers;
import org.jackhuang.hmcl.task.Task;
import org.jackhuang.hmcl.ui.Controllers;
import org.jackhuang.hmcl.util.versioning.GameVersionNumber;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;

/// Selects the actual game JVM for a session started by the instance bootstrap.
@NotNullByDefault
final class InstanceJava {
    /// Stateless launch integration.
    private InstanceJava() {}

    /// Resolves candidates off the UI thread using the launcher's own compatibility rules.
    static Task<JavaRuntime> select(String policy, @Nullable GameVersionNumber game, Version version) {
        return Task.supplyAsync(() -> {
            Path executable = Path.of("runtime", "bin", "java.exe").toAbsolutePath();
            @Nullable JavaRuntime bundled = null;
            @Nullable JavaRuntime failedProbe = null;
            if (Files.isRegularFile(executable)) {
                try {
                    bundled = JavaManager.getJava(executable);
                } catch (java.io.IOException ignored) {
                    // A foreign-architecture JVM cannot be probed. Its release file is display-only.
                    try (var metadata = Files.newBufferedReader(executable.getParent().getParent().resolve("release"))) {
                        failedProbe = JavaRuntime.of(executable, JavaInfo.fromReleaseFile(metadata), false);
                    } catch (java.io.IOException | RuntimeException invalidMetadata) {
                        // Missing metadata cannot establish a candidate's identity.
                    }
                }
            }
            List<JavaRuntime> local = new ArrayList<>(JavaManager.getAllJava());
            if (bundled != null) local.remove(bundled);
            @Nullable JavaRuntime best = JavaManager.findSuitableJava(local, game, version);
            @Nullable JavaRuntime compatibleBundle = bundled != null && compatible(bundled, game, version) ? bundled : null;
            @Nullable JavaRuntime automatic = policy.equals("local") ? (best != null ? best : compatibleBundle)
                    : compatibleBundle != null ? compatibleBundle : best;
            if (!policy.equals("ask") && automatic != null)
                return CompletableFuture.completedFuture(automatic);
            Map<JavaRuntime,String> sources = new LinkedHashMap<>();
            if (failedProbe != null) sources.put(failedProbe, "包内（无法运行）");
            if (bundled != null) sources.put(bundled, "包内");
            local.forEach(item -> sources.put(item, "本机"));
            CompletableFuture<JavaRuntime> future = new CompletableFuture<>();
            @Nullable JavaRuntime unavailable = failedProbe;
            javafx.application.Platform.runLater(() -> choose(sources, unavailable, game, version, future));
            return future;
        }).thenComposeAsync(Task::fromCompletableFuture);
    }

    /// Applies the same architecture and mandatory game constraints as automatic selection.
    static boolean compatible(JavaRuntime java, @Nullable GameVersionNumber game, Version version) {
        return JavaManager.findSuitableJava(List.of(java), game, version) != null;
    }

    /// Offers compatible runtimes and explicit, cancellable recovery through a folder or executable.
    private static void choose(Map<JavaRuntime,String> sources, @Nullable JavaRuntime unavailable, @Nullable GameVersionNumber game, Version version,
                               CompletableFuture<JavaRuntime> result) {
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.initOwner(Controllers.getStage());
        dialog.setTitle("选择游戏 Java");
        VBox rows = new VBox(6);
        ToggleGroup group = new ToggleGroup();
        sources.forEach((runtime, source) -> {
            RadioButton option = new RadioButton(runtime.getVersion() + " · " + runtime.getBits().getBit()
                    + " 位 · " + source + "\n" + runtime.getBinary());
            option.setToggleGroup(group);
            option.setUserData(runtime);
            option.setDisable(runtime == unavailable || !compatible(runtime, game, version));
            if (!option.isDisabled() && group.getSelectedToggle() == null) option.setSelected(true);
            rows.getChildren().add(option);
        });
        dialog.setHeaderText(group.getSelectedToggle() == null
                ? "未找到兼容 Java，请选择便携 Java 文件夹或 java.exe。" : "选择此次运行使用的 Java");
        ButtonType folder = new ButtonType("选择文件夹");
        ButtonType file = new ButtonType("选择 java.exe");
        ScrollPane scroll = new ScrollPane(rows);
        scroll.setPrefViewportWidth(470);
        scroll.setPrefViewportHeight(Math.min(260, Math.max(45, sources.size() * 52)));
        dialog.getDialogPane().setContent(scroll);
        ButtonType manual = new ButtonType("输入路径");
        dialog.getDialogPane().getButtonTypes().setAll(folder, file, manual, ButtonType.OK, ButtonType.CANCEL);
        dialog.getDialogPane().lookupButton(ButtonType.OK).disableProperty().bind(group.selectedToggleProperty().isNull());
        ButtonType action = dialog.showAndWait().orElse(ButtonType.CANCEL);
        if (action == ButtonType.OK) {
            result.complete((JavaRuntime) group.getSelectedToggle().getUserData());
            return;
        }
        if (action == ButtonType.CANCEL) {
            result.completeExceptionally(new CancellationException());
            return;
        }
        @Nullable File selection;
        if (action == manual) {
            TextInputDialog entry = new TextInputDialog();
            entry.initOwner(Controllers.getStage());
            entry.setTitle("便携 Java");
            entry.setHeaderText("输入 Java 文件夹或 java.exe 的完整路径");
            selection = entry.showAndWait().filter(path -> !path.isBlank()).map(File::new).orElse(null);
        } else if (action == folder) {
            selection = new DirectoryChooser().showDialog(Controllers.getStage());
        } else {
            FileChooser picker = new FileChooser();
            picker.getExtensionFilters().add(new FileChooser.ExtensionFilter("Java", "java.exe"));
            selection = picker.showOpenDialog(Controllers.getStage());
        }
        if (selection == null) {
            result.completeExceptionally(new CancellationException());
            return;
        }
        Path binary = selection.isDirectory() ? selection.toPath().resolve("bin/java.exe") : selection.toPath();
        Task.supplyAsync(() -> {
            if (!binary.getFileName().toString().equalsIgnoreCase("java.exe"))
                throw new java.io.IOException("请选择 java.exe");
            JavaRuntime runtime = JavaManager.getJava(binary);
            if (!compatible(runtime, game, version)) throw new java.io.IOException("Java 版本或架构不兼容");
            return runtime;
        }).whenComplete(Schedulers.javafx(), (runtime, error) -> {
            if (error == null) {
                result.complete(runtime);
            } else {
                Alert retry = new Alert(Alert.AlertType.WARNING, error.toString(), ButtonType.NEXT, ButtonType.CANCEL);
                retry.setHeaderText("无法使用所选 Java，是否重新选择？");
                if (retry.showAndWait().orElse(ButtonType.CANCEL) == ButtonType.NEXT)
                    javafx.application.Platform.runLater(() -> choose(sources, unavailable, game, version, result));
                else result.completeExceptionally(new CancellationException());
            }
        }).start();
    }
}
