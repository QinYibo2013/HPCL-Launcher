/*
 * Hello Minecraft! Launcher
 * Copyright (C) 2020  huangyuhui <huanghongxun2008@126.com> and contributors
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
package org.jackhuang.hmcl.ui.download;
import org.jackhuang.hmcl.game.GameInstanceID;
import org.jackhuang.hmcl.game.GameComponentType;
import org.jackhuang.hmcl.game.HMCLDependencyManager;

import javafx.scene.Node;

import org.jackhuang.hmcl.download.DownloadProvider;
import org.jackhuang.hmcl.download.GameBuilder;
import org.jackhuang.hmcl.download.ComponentRemoteVersion;
import org.jackhuang.hmcl.game.HMCLGameRepository;
import org.jackhuang.hmcl.setting.DownloadProviders;
import org.jackhuang.hmcl.task.Schedulers;
import org.jackhuang.hmcl.task.Task;
import org.jackhuang.hmcl.ui.wizard.WizardController;
import org.jackhuang.hmcl.ui.wizard.WizardProvider;
import org.jackhuang.hmcl.util.SettingsMap;

import static org.jackhuang.hmcl.util.i18n.I18n.i18n;

public final class VanillaInstallWizardProvider implements WizardProvider {
    private final HMCLGameRepository repository;
    private final HMCLDependencyManager dependencyManager;
    private final DownloadProvider downloadProvider;

    public VanillaInstallWizardProvider(HMCLGameRepository repository) {
        this.repository = repository;
        this.downloadProvider = DownloadProviders.getDownloadProvider();
        this.dependencyManager = repository.getDependency(downloadProvider);
    }

    @Override
    public void start(SettingsMap settings) {
        settings.put(ModpackPage.GAME_DIRECTORY, repository.getGameDirectory());
        settings.put(ModpackPage.REPOSITORY, repository);
    }

    private Task<?> finishVersionDownloadingAsync(SettingsMap settings) {
        var id = new GameInstanceID((String) settings.get("name"));
        var game = (ComponentRemoteVersion) settings.get("game");
        boolean modded = GameComponentType.MOD_LOADERS.stream()
                .anyMatch(type -> settings.get(type.getPatchId()) instanceof ComponentRemoteVersion);
        return Task.composeAsync(() -> {
            try (var builder = dependencyManager.newGameBuilder(id)) {
                builder.component(GameComponentType.GAME, game.getGameVersion().toString());
                settings.asStringMap().forEach((key, value) -> {
                    if (!"game".equals(key) && value instanceof ComponentRemoteVersion component)
                        builder.component(component);
                });
                if (repository.shouldIsolateNewInstance(modded)) builder.enableIsolation();
                return builder.buildAsync().thenRunAsync(Schedulers.javafx(), () ->
                        repository.setSelectedInstance(repository.getInstance(id)));
            }
        });
    }


    @Override
    public Object finish(SettingsMap settings) {
        settings.put("title", i18n("install.new_game.installation"));
        settings.put("hpcl_installed_repository", repository);
        settings.put("success_message", settings.get("name") + " · " + i18n("install.success"));
        settings.put(FailureCallback.KEY, (settings1, exception, next) -> UpdateInstallerWizardProvider.alertFailureMessage(exception, next));

        return finishVersionDownloadingAsync(settings);
    }

    @Override
    public Node createPage(WizardController controller, int step, SettingsMap settings) {
        switch (step) {
            case 0:
                return new VersionsPage(controller, i18n("install.installer.choose", i18n("install.installer.game")), "", downloadProvider, "game",
                        () -> controller.onNext(new InstallersPage(controller, repository, ((ComponentRemoteVersion) controller.getSettings().get("game")).getGameVersion().toString(), downloadProvider)));
            default:
                throw new IllegalStateException("error step " + step + ", settings: " + settings + ", pages: " + controller.getPages());
        }
    }

    @Override
    public boolean cancel() {
        return true;
    }
}
