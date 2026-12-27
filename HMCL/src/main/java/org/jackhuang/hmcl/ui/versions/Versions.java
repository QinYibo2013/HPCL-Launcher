/*
 * Hello Minecraft! Launcher
 * Copyright (C) 2021  huangyuhui <huanghongxun2008@126.com> and contributors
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
package org.jackhuang.hmcl.ui.versions;
import org.jackhuang.hmcl.util.gson.JsonUtils;
import java.util.concurrent.atomic.AtomicReference;
import org.jackhuang.hmcl.util.i18n.I18n;

import org.jackhuang.hmcl.setting.GameDirectoryManager;

import com.jfoenix.controls.JFXButton;
import javafx.application.Platform;
import javafx.stage.FileChooser;
import org.jackhuang.hmcl.util.platform.OperatingSystem;
import org.jetbrains.annotations.Nullable;
import org.jackhuang.hmcl.auth.Account;
import org.jackhuang.hmcl.auth.microsoft.MicrosoftAccount;
import org.jackhuang.hmcl.download.DefaultDependencyManager;
import org.jackhuang.hmcl.download.DownloadProvider;
import org.jackhuang.hmcl.download.game.GameAssetDownloadTask;
import org.jackhuang.hmcl.download.game.GameDownloadTask;
import org.jackhuang.hmcl.download.game.GameLibrariesTask;
import org.jackhuang.hmcl.game.*;
import org.jackhuang.hmcl.addon.RemoteAddon;
import org.jackhuang.hmcl.setting.*;
import org.jackhuang.hmcl.task.FileDownloadTask;
import org.jackhuang.hmcl.task.Schedulers;
import org.jackhuang.hmcl.task.Task;
import org.jackhuang.hmcl.task.TaskExecutor;
import org.jackhuang.hmcl.ui.Controllers;
import org.jackhuang.hmcl.ui.FXUtils;
import org.jackhuang.hmcl.ui.account.MicrosoftAccountLoginPane;
import org.jackhuang.hmcl.ui.construct.MessageDialogPane;
import org.jackhuang.hmcl.ui.construct.PromptDialogPane;
import org.jackhuang.hmcl.ui.construct.Validator;
import org.jackhuang.hmcl.ui.download.ModpackInstallWizardProvider;
import org.jackhuang.hmcl.ui.export.ExportWizardProvider;
import org.jackhuang.hmcl.util.StringUtils;
import org.jackhuang.hmcl.util.TaskCancellationAction;
import org.jackhuang.hmcl.util.io.FileUtils;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

import static org.jackhuang.hmcl.util.i18n.I18n.i18n;
import static org.jackhuang.hmcl.util.logging.Logger.LOG;

public final class Versions {
    private Versions() {
    }

    public static void addNewGame() {
        Controllers.getDownloadPage().showGameDownloads();
        Controllers.navigate(Controllers.getDownloadPage());
    }

    public static void importModpack() {
        HMCLGameRepository repository = GameDirectoryManager.getSelectedRepository();
        if (repository.isLoaded()) {
            Controllers.getDecorator().startWizard(new ModpackInstallWizardProvider(repository), i18n("install.modpack"));
        }
    }

    public static void downloadModpackImpl(DownloadProvider downloadProvider, HMCLGameRepository repository, String version, RemoteAddon mod, RemoteAddon.Version file) {
        Path modpack;
        org.jackhuang.hmcl.download.DownloadCandidates downloadURLs;
        try {
            downloadURLs = downloadProvider.getDownloadCandidates(file.file().url());
            modpack = Files.createTempFile("modpack", ".zip");
        } catch (IOException | IllegalArgumentException e) {
            Controllers.dialog(
                    i18n("install.failed.downloading.detail", file.file().url()) + "\n" + StringUtils.getStackTrace(e),
                    i18n("download.failed.no_code"), MessageDialogPane.MessageType.ERROR);
            return;
        }
        Controllers.taskDialog(
                new FileDownloadTask(downloadURLs, modpack)
                        .whenComplete(Schedulers.javafx(), e -> {
                            if (e == null) {
                                ModpackInstallWizardProvider installWizardProvider;
                                if (version != null)
                                    installWizardProvider = new ModpackInstallWizardProvider(repository, modpack, version);
                                else
                                    installWizardProvider = new ModpackInstallWizardProvider(repository, modpack);
                                if (StringUtils.isNotBlank(mod.iconUrl()))
                                    installWizardProvider.setIconUrl(mod.iconUrl());
                                Controllers.getDecorator().startWizard(installWizardProvider);
                            } else if (e instanceof CancellationException) {
                                Controllers.showToast(i18n("message.cancelled"));
                            } else {
                                Controllers.dialog(
                                        i18n("install.failed.downloading.detail", file.file().url()) + "\n" + StringUtils.getStackTrace(e),
                                        i18n("download.failed.no_code"), MessageDialogPane.MessageType.ERROR);
                            }
                        }),
                i18n("message.downloading"),
                TaskCancellationAction.NORMAL
        );
    }

    public static void deleteVersion(HMCLGameRepository repository, String version) {
        boolean isIndependent = repository.require(version).getRunDirectory().toAbsolutePath().normalize()
                .equals(repository.getVersionRoot(version).toAbsolutePath().normalize());
        String message = isIndependent ? i18n("version.manage.remove.confirm.independent", version) :
                i18n("version.manage.remove.confirm.trash", version, version + "_removed");

        JFXButton deleteButton = new JFXButton(i18n("button.delete"));
        deleteButton.getStyleClass().add("dialog-error");
        deleteButton.setOnAction(e -> {
            Task.supplyAsync(Schedulers.io(), () -> repository.removeInstanceFromDisk(new GameInstanceID(version)))
                    .whenComplete(Schedulers.javafx(), (result, exception) -> {
                        if (exception != null || !Boolean.TRUE.equals(result)) {
                            Controllers.dialog(i18n("version.manage.remove.failed"), i18n("message.error"), MessageDialogPane.MessageType.ERROR);
                        }
                    }).start();
        });

        Controllers.confirmAction(message, i18n("message.warning"), MessageDialogPane.MessageType.WARNING, deleteButton);
    }

    public static CompletableFuture<String> renameVersion(HMCLGameRepository repository, String version) {
        return Controllers.prompt(i18n("version.manage.rename.message"), (newName, handler) -> {
            if (newName.equals(version)) {
                handler.resolve();
                return;
            }
            if (repository.renameInstance(new GameInstanceID(version), new GameInstanceID(newName))) {
                handler.resolve();
                repository.refreshAsync()
                        .thenRunAsync(Schedulers.javafx(), () -> {
                            if (repository.hasVersion(newName)) {
                                repository.selectId(newName);
                            }
                        }).start();
            } else {
                handler.reject(i18n("version.manage.rename.fail"));
            }
        }, version,
            new Validator(i18n("install.new_game.malformed"), HMCLGameRepository::isValidInstanceId),
            new Validator(i18n("install.new_game.already_exists"), newVersionName -> !repository.instanceIdConflicts(newVersionName) || newVersionName.equals(version)));
    }

    public static void exportVersion(HMCLGameRepository repository, String version) {
        Controllers.getDecorator().startWizard(new ExportWizardProvider(repository, version), i18n("modpack.wizard"));
    }

    public static void openFolder(HMCLGameRepository repository, String version) {
        FXUtils.openFolder(repository.require(version).getRunDirectory());
    }

    public static void installFromJson(HMCLGameRepository repository, Path file) {
        GameInstanceManifest manifest;
        try {
            manifest = JsonUtils.fromJsonFile(file, GameInstanceManifest.class);
            if (manifest == null)
                throw new IllegalArgumentException("Missing game manifest");
            if (manifest.inheritsFrom() != null)
                throw new IllegalArgumentException("Game manifest inherits from another manifest");
        } catch (Exception e) {
            LOG.warning("Failed to read game manifest from " + file, e);
            Controllers.dialog(i18n("install.new_game.malformed_json"), i18n("message.error"), MessageDialogPane.MessageType.ERROR);
            return;
        }

        Controllers.prompt(i18n("version.manage.duplicate.prompt"), (result, handler) -> {
            handler.resolve();

            GameInstanceID instanceId = new GameInstanceID(result);

            DefaultDependencyManager dependencyManager = repository.getDependency();
            GameInstanceManifest newManifest = manifest.withId(instanceId).withJar(instanceId);
            GameDownloadTask gameDownloadTask = new GameDownloadTask(
                    dependencyManager,
                    newManifest);
            AtomicReference<GameRepositoryDraft> activeDraft = new AtomicReference<>();

            Controllers.taskDialog(
                    Task.supplyAsync(() -> {
                                GameRepositoryDraft draft = repository.openDraft();
                                activeDraft.set(draft);
                                return draft;
                            })
                            .thenComposeAsync(draft -> Task.allOf(
                                    gameDownloadTask,
                                    Task.allOf(
                                            new GameAssetDownloadTask(
                                                    dependencyManager,
                                                    newManifest,
                                                    GameAssetDownloadTask.DOWNLOAD_INDEX_FORCIBLY,
                                                    true),
                                            new GameLibrariesTask(dependencyManager, newManifest, true))
                                            .withRunAsync(() -> {
                                                // ignore failure
                                            })))
                            .thenAcceptAsync(ignored -> {
                                GameRepositoryDraft draft = activeDraft.get();
                                if (draft == null) {
                                    throw new IllegalStateException("Game repository draft is unavailable");
                                }
                                draft.put(newManifest);
                                draft.putPrimaryJar(instanceId, gameDownloadTask.getResult());
                                draft.commit();
                            })
                            .whenComplete(exception -> {
                                GameRepositoryDraft draft = activeDraft.getAndSet(null);
                                if (draft != null && draft.isOpen()) {
                                    draft.abort();
                                }
                            })
                            .whenComplete(Schedulers.javafx(), (exception) -> {
                                if (exception == null) {
                                    repository.setSelectedInstance(repository.getInstance(instanceId));
                                } else {
                                    Controllers.dialog(
                                            I18n.localizeErrorMessage(exception), i18n("install.failed"), MessageDialogPane.MessageType.ERROR);
                                }
                            }), i18n("install.new_game"), TaskCancellationAction.NORMAL);
        }, FileUtils.getNameWithoutExtension(file), new Validator(i18n("install.new_game.malformed"), HMCLGameRepository::isValidInstanceId), new Validator(i18n("install.new_game.already_exists"), newVersionName -> !repository.instanceIdConflicts(newVersionName)));
    }

    public static void duplicateVersion(HMCLGameRepository repository, String version) {
        Controllers.prompt(
                new PromptDialogPane.Builder(i18n("version.manage.duplicate.prompt"), (res, handler) -> {
                    String newVersionName = ((PromptDialogPane.Builder.StringQuestion) res.get(1)).getValue();
                    boolean copySaves = ((PromptDialogPane.Builder.BooleanQuestion) res.get(2)).getValue();
                    Task.runAsync(() -> repository.duplicateInstance(new GameInstanceID(version), new GameInstanceID(newVersionName), copySaves))
                            .thenComposeAsync(repository.refreshAsync())
                            .whenComplete(Schedulers.javafx(), (result, exception) -> {
                                if (exception == null) {
                                    handler.resolve();
                                } else {
                                    handler.reject(StringUtils.getStackTrace(exception));
                                    if (!repository.instanceIdConflicts(newVersionName)) {
                                        repository.removeInstanceFromDisk(new GameInstanceID(newVersionName));
                                    }
                                }
                            }).start();
                })
                        .addQuestion(new PromptDialogPane.Builder.HintQuestion(i18n("version.manage.duplicate.confirm")))
                        .addQuestion(new PromptDialogPane.Builder.StringQuestion(null, version,
                                new Validator(i18n("install.new_game.malformed"), HMCLGameRepository::isValidInstanceId),
                                new Validator(i18n("install.new_game.already_exists"), newVersionName -> !repository.instanceIdConflicts(newVersionName))))
                        .addQuestion(new PromptDialogPane.Builder.BooleanQuestion(i18n("version.manage.duplicate.duplicate_save"), false)));
    }

    public static void updateVersion(HMCLGameRepository repository, String version) {
        Controllers.getDecorator().startWizard(new ModpackInstallWizardProvider(repository, version));
    }

    public static void updateGameAssets(HMCLGameRepository repository, String version) {
        TaskExecutor executor = new GameAssetDownloadTask(repository.getDependency(), repository.require(version).getResolvedManifest(), GameAssetDownloadTask.DOWNLOAD_INDEX_FORCIBLY, true)
                .executor();
        Controllers.taskDialog(executor, i18n("version.manage.redownload_assets_index"), TaskCancellationAction.NO_CANCEL);
        executor.start();
    }

    public static void cleanVersion(HMCLGameRepository repository, String id) {
        try {
            repository.clean(new GameInstanceID(id));
        } catch (IOException e) {
            LOG.warning("Unable to clean game directory", e);
        }
    }

    /// Export a shortcut to the authenticated launcher.
    public static void generateLaunchScript(HMCLGameRepository repository, String id) {
        saveShortcut(repository, id, null);
    }

    /// Use the native chooser for scripts, including quick play for a specific world.
    private static void saveShortcut(HMCLGameRepository repository, String id, @Nullable String world) {
        if (!checkVersionForLaunching(repository, id)) return;
        FileChooser chooser = new FileChooser();
        chooser.setTitle(i18n("version.launch_script.save"));
        if (Files.isDirectory(repository.require(id).getRunDirectory()))
            chooser.setInitialDirectory(repository.require(id).getRunDirectory().toFile());
        String ext = switch (OperatingSystem.CURRENT_OS) {
            case WINDOWS -> "bat";
            case MACOS -> "command";
            default -> "sh";
        };
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter(i18n("extension." + ext), "*." + ext));
        if (OperatingSystem.CURRENT_OS == OperatingSystem.MACOS)
            chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter(i18n("extension.sh"), "*.sh"));
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter(i18n("extension.ps1"), "*.ps1"));
        chooser.setSelectedExtensionFilter(chooser.getExtensionFilters().get(0));
        chooser.setInitialFileName(id);
        var chosen = chooser.showSaveDialog(Controllers.getStage());
        if (chosen == null) return;
        Path file = chosen.toPath();
        String suffix = chooser.getSelectedExtensionFilter().getExtensions().get(0).substring(1);
        String typed = FileUtils.getExtension(file).toLowerCase(java.util.Locale.ROOT);
        boolean shell = OperatingSystem.CURRENT_OS != OperatingSystem.WINDOWS && List.of("sh", "bash", "command").contains(typed);
        if (!shell && !typed.equals("ps1") && !typed.equals(ext))
            file = file.resolveSibling(file.getFileName() + suffix);
        try {
            new LaunchShortcut(repository.getGameDirectory().getId(), id, world).save(file);
            Controllers.dialog(i18n("version.launch_script.success", file.toAbsolutePath()));
        } catch (IOException | IllegalArgumentException failure) {
            Controllers.dialog(failure.toString(), i18n("version.launch_script.failed"), MessageDialogPane.MessageType.ERROR);
        }
    }

    @SafeVarargs
    public static void launch(HMCLGameRepository repository, String id, Consumer<LauncherHelper>... injecters) {
        if (!checkVersionForLaunching(repository, id))
            return;
        ensureSelectedAccount(account -> {
            LauncherHelper launcherHelper = new LauncherHelper(repository.require(id), account);
            for (Consumer<LauncherHelper> injecter : injecters) {
                injecter.accept(launcherHelper);
            }
            launcherHelper.launch();
        });
    }

    public static void testGame(HMCLGameRepository repository, String id) {
        launch(repository, id, LauncherHelper::setTestMode);
    }

    public static void launchAndEnterWorld(HMCLGameRepository repository, String id, String worldFolderName) {
        launch(repository, id, launcherHelper ->
                launcherHelper.setQuickPlayOption(new QuickPlayOption.SinglePlayer(worldFolderName)));
    }

    public static void generateLaunchScriptForQuickEnterWorld(HMCLGameRepository repository, String id, String worldFolderName) {
        saveShortcut(repository, id, worldFolderName);
    }

    private static boolean checkVersionForLaunching(HMCLGameRepository repository, String id) {
        if (id == null || !repository.isLoaded() || !repository.hasVersion(id)) {
            JFXButton gotoDownload = new JFXButton(i18n("version.empty.launch.goto_download"));
            gotoDownload.getStyleClass().add("dialog-accept");
            gotoDownload.setOnAction(e -> Controllers.navigate(Controllers.getDownloadPage()));

            Controllers.confirmAction(i18n("version.empty.launch"), i18n("launch.failed"),
                    MessageDialogPane.MessageType.ERROR,
                    gotoDownload,
                    null);
            return false;
        } else {
            return true;
        }
    }

    /// Launch with the selected account; offline and external accounts are allowed.
    private static void ensureSelectedAccount(Consumer<Account> action) {
        Account account = Accounts.getSelectedAccount();
        if (account != null) {
            action.accept(account);
            return;
        }
        Controllers.dialog(new MicrosoftAccountLoginPane(null, auth -> {
            Account selected = Accounts.getSelectedAccount();
            if (selected != null) Platform.runLater(() -> action.accept(selected));
        }, null, false));
    }

    public static void modifyGlobalSettings(HMCLGameRepository repository) {
        Controllers.getSettingsPage().showGameSettings(repository);
        Controllers.navigate(Controllers.getSettingsPage());
    }

    public static void modifyGameSettings(HMCLGameRepository repository, String version) {
        Controllers.getVersionPage().setVersion(version, repository);
        Controllers.getVersionPage().showInstanceSettings();
        // VersionPage.loadVersion will be invoked after navigation
        Controllers.navigate(Controllers.getVersionPage());
    }
}
