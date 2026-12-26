// SPDX-License-Identifier: GPL-3.0-or-later
package org.jackhuang.hmcl.ui;

import javafx.application.Platform;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.Stage;
import org.jackhuang.hmcl.Launcher;
import org.jackhuang.hmcl.Metadata;
import org.jackhuang.hmcl.game.*;
import org.jackhuang.hmcl.setting.GameDirectoryManager;
import org.jackhuang.hmcl.task.*;
import org.jackhuang.hmcl.ui.construct.DialogCloseEvent;
import org.jackhuang.hmcl.ui.export.CompatPackage;
import org.jackhuang.hmcl.ui.versions.Versions;
import org.jetbrains.annotations.NotNullByDefault;
import java.nio.file.*;
import java.util.concurrent.atomic.AtomicBoolean;

/// One-shot player process. Does not construct the launcher decorator, root or account pages.
@NotNullByDefault
public final class InstanceSession {
    /// Exact package name selected during export.
    private static final String TITLE = System.getenv("HPCL_COMPAT_TITLE");
    /// Accept a single version refresh even if installation triggers another one.
    private static final AtomicBoolean STARTED = new AtomicBoolean();
    /// Current work, never a simulated percentage.
    private static final Label STATUS = new Label("正在检查游戏文件……");
    /// Creates only the progress scene.
    static VBox progress() {
        var bar = new ProgressBar();
        bar.setPrefWidth(360);
        var box = new VBox(14, new Label(TITLE), STATUS, bar);
        box.setPadding(new javafx.geometry.Insets(22));
        box.setPrefWidth(410);
        return box;
    }

    /// Display a real transition from the launch task.
    public static void step(String text) {
        Platform.runLater(() -> STATUS.setText(text));
    }

    /// Load packaged resources and wait for the selected repository.
    static void start(Stage stage) {
        stage.setTitle(TITLE);
        stage.setResizable(false);
        Path icon = Metadata.CURRENT_DIRECTORY.resolve("icon.png");
        if (Files.isRegularFile(icon)) stage.getIcons().setAll(new javafx.scene.image.Image(icon.toUri().toString()));
        stage.setOnCloseRequest(e -> Platform.exit());
        stage.show();
        GameDirectoryManager.registerVersionsListener(repo -> Platform.runLater(() -> {
            if (repo != GameDirectoryManager.getSelectedRepository() || !repo.isLoaded() || !STARTED.compareAndSet(false,true)) return;
            if (!org.jackhuang.hmcl.game.GameInstanceID.isValid(TITLE)) {
                error("无效的实例名称，请重新打包。");
                return;
            }
            if (repo.hasVersion(TITLE)) {
                launch(repo);
                return;
            }
            Path file = Metadata.CURRENT_DIRECTORY.resolve("modpack.mrpack");
            var install = Task.supplyAsync(() -> {
                CompatPackage.validatePack(file,TITLE);
                return ModpackHelper.readModpackManifest(file, java.nio.charset.StandardCharsets.UTF_8);
            }).thenComposeAsync(pack -> {
                step("正在安装游戏和加载依赖……");
                return ModpackHelper.getInstallTask(repo,file,TITLE,pack,null);
            }).executor();
            install.addTaskListener(new TaskListener() {
                /// Proceed once the installer has refreshed the repository.
                @Override public void onStop(boolean success, TaskExecutor task) {
                    Platform.runLater(() -> {
                        if (success && repo.hasVersion(TITLE)) launch(repo);
                        else error("安装失败，请检查整合包、网络和可用磁盘空间。");
                    });
                }
            });
            install.start();
        }));
    }

    /// Run the same verified launch path for a new or cached installation.
    private static void launch(HMCLGameRepository repo) {
        STATUS.setText("正在准备账户和游戏环境……");
        try { Versions.launchCompatible(repo,TITLE); }
        catch (RuntimeException ex) { error("无法启动指定实例，请检查版本和 Java。"); }
    }

    /// Only authentication, runtime choice or error controls belong in a separate window.
    static void dialog(Region content) {
        Stage popup = new Stage();
        popup.initOwner(Controllers.getStage());
        popup.initModality(javafx.stage.Modality.WINDOW_MODAL);
        popup.getIcons().setAll(Controllers.getStage().getIcons());
        popup.setTitle(TITLE);
        var pane = new StackPane(content);
        pane.setPadding(new javafx.geometry.Insets(14));
        var scene = new javafx.scene.Scene(pane);
        scene.getStylesheets().setAll(Controllers.getScene().getStylesheets());
        popup.setScene(scene);
        content.addEventHandler(DialogCloseEvent.CLOSE, e -> popup.hide());
        popup.setOnCloseRequest(e -> Platform.exit());
        popup.show();
        popup.sizeToScene();
    }

    /// No fallback to a launcher window on error.
    public static void error(String message) {
        var alert = new Alert(Alert.AlertType.ERROR,message,ButtonType.OK);
        alert.setTitle(TITLE);
        alert.setHeaderText("游戏启动失败");
        alert.initOwner(Controllers.getStage());
        alert.showAndWait();
        Launcher.stopApplication();
    }
}
