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
package org.jackhuang.hmcl.game;

import javafx.scene.control.*;
import javafx.scene.layout.HBox;
import com.jfoenix.controls.*;
import org.jackhuang.hmcl.ui.construct.DialogPane;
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
            @Nullable String selected = System.getenv("HPCL_COMPAT_JAVA");
            if (selected != null && System.getenv("HPCL_COMPAT_TITLE") != null) {
                try {
                    JavaRuntime candidate = JavaManager.getJava(Path.of(selected));
                    if (!policy.equals("ask") && compatible(candidate, game, version))
                        return CompletableFuture.completedFuture(candidate);
                    if (!candidate.equals(bundled) && !local.contains(candidate)) local.add(0, candidate);
                } catch (java.io.IOException | InvalidPathException ignored) {
                    // A removed or replaced JVM must never bypass HPCL's own compatibility checks.
                }
            }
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
        VBox rows = new VBox(6);
        ToggleGroup group = new ToggleGroup();
        sources.forEach((runtime, source) -> {
            JFXRadioButton option = new JFXRadioButton(runtime.getVersion() + " · " + runtime.getBits().getBit()
                    + " 位 · " + source + "\n" + runtime.getBinary());
            option.setToggleGroup(group);
            option.setUserData(runtime);
            option.setDisable(runtime == unavailable || !compatible(runtime, game, version));
            if (!option.isDisabled() && group.getSelectedToggle() == null) option.setSelected(true);
            rows.getChildren().add(option);
        });
        Label hint = new Label(group.getSelectedToggle() == null
                ? "未找到兼容 Java，请选择便携 Java 文件夹或 java.exe。" : "选择此次运行使用的 Java");
        ScrollPane scroll = new ScrollPane(rows);
        scroll.setPrefViewportWidth(420);
        scroll.setPrefViewportHeight(Math.min(150, Math.max(40, sources.size() * 50)));
        JFXTextField path = new JFXTextField();
        path.setPromptText("外置 Java 文件夹或 java.exe 的完整路径");
        JFXButton folder = new JFXButton("选择文件夹");
        folder.setOnAction(e -> {
            @Nullable File selected = new DirectoryChooser().showDialog(Controllers.getStage());
            if (selected != null) path.setText(selected.getAbsolutePath());
        });
        JFXButton file = new JFXButton("选择 java.exe");
        file.setOnAction(e -> {
            FileChooser picker = new FileChooser();
            picker.getExtensionFilters().add(new FileChooser.ExtensionFilter("Java", "java.exe"));
            @Nullable File selected = picker.showOpenDialog(Controllers.getStage());
            if (selected != null) path.setText(selected.getAbsolutePath());
        });
        path.textProperty().addListener((obs, old, value) -> {
            if (!value.isBlank()) group.selectToggle(null);
        });
        group.selectedToggleProperty().addListener((obs, old, selected) -> {
            if (selected != null) path.clear();
        });
        DialogPane pane = new DialogPane() {
            @Override
            protected void onCancel() {
                result.completeExceptionally(new CancellationException());
                super.onCancel();
            }

            @Override
            protected void onAccept() {
                if (group.getSelectedToggle() != null) {
                    result.complete((JavaRuntime) group.getSelectedToggle().getUserData());
                    super.onAccept();
                    return;
                }
                String input = path.getText();
                setLoading();
                Task.supplyAsync(() -> {
                    Path selected = Path.of(input).toAbsolutePath();
                    Path binary = Files.isDirectory(selected) ? selected.resolve("bin/java.exe") : selected;
                    if (binary.getFileName() == null || !binary.getFileName().toString().equalsIgnoreCase("java.exe"))
                        throw new java.io.IOException("请选择 java.exe");
                    JavaRuntime runtime = JavaManager.getJava(binary);
                    if (!compatible(runtime, game, version)) throw new java.io.IOException("Java 版本或架构不兼容");
                    return runtime;
                }).whenComplete(Schedulers.javafx(), (runtime, error) -> {
                    if (result.isDone()) return;
                    if (error == null) {
                        result.complete(runtime);
                        onSuccess();
                    } else {
                        onFailure("请检查 Java 路径、版本和架构后重试");
                    }
                }).start();
            }
        };
        pane.setTitle("选择游戏 Java");
        pane.setBody(new VBox(10, hint, scroll, path, new HBox(8, folder, file)));
        pane.validProperty().bind(group.selectedToggleProperty().isNotNull()
                .or(path.textProperty().isNotEmpty()));
        Controllers.dialog(pane);
    }
}
