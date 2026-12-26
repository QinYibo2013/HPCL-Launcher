// SPDX-License-Identifier: GPL-3.0-or-later
package org.jackhuang.hmcl.game;

import org.jackhuang.hmcl.util.platform.Platform;
import org.jackhuang.hmcl.util.versioning.GameVersionNumber;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Optional;

/// Snapshot for a launch attempt, retaining HPCL directory isolation and launch-time patches.
public final class LaunchGameInstance implements GameInstance, GameRepositoryLayout {
    private final GameRepository repository;
    private final Version effective;
    private final GameInstanceManifest stored;
    private final GameInstanceManifest resolved;
    private final GameVersionNumber number;
    private final GameComponentAnalyzer analyzer;

    public LaunchGameInstance(GameRepository repository, Version effective) {
        this.repository = repository;
        this.effective = effective;
        resolved = effective.toManifest();
        stored = repository.hasVersion(effective.getId())
                ? repository.getVersion(effective.getId()).toManifest() : resolved;
        number = GameVersionNumber.asGameVersion(repository.getGameVersion(effective));
        analyzer = GameComponentAnalyzer.analyze(resolved, number);
    }

    public GameRepository getRepository() { return repository; }
    public GameRepositoryLayout getLayout() { return this; }
    public GameInstanceID getId() { return resolved.id(); }
    public GameInstanceManifest getManifest() { return stored; }
    public GameInstanceManifest getResolvedManifest() { return resolved; }
    public GameComponentAnalyzer getAnalyzer() { return analyzer; }
    public GameVersionNumber getVersion() { return number; }
    public Path getInstanceRoot() { return getInstanceRoot(getId()); }
    public Path getManifestFile() { return getInstanceRoot().resolve(getId().id() + ".json"); }
    public Path getModpackConfigurationFile() { return getInstanceRoot().resolve("modpack.json"); }
    public Path getInstanceJarFile() { return repository.getVersionJar(effective); }
    public Path getRunDirectory() { return repository.getRunDirectory(getId().id()); }
    public Path getNativeDirectory(Platform platform) { return repository.getNativeDirectory(getId().id(), platform); }
    public AssetIndex getAssetIndex(String assetId) throws IOException {
        return repository.getAssetIndex(getId().id(), assetId);
    }
    public Path getActualAssetDirectory(String assetId) {
        return repository.getActualAssetDirectory(getId().id(), assetId);
    }
    public Optional<Path> getAssetObject(String assetId, String name) throws IOException {
        return repository.getAssetObject(getId().id(), assetId, name);
    }

    public Path getBaseDirectory() { return getInstanceRoot().getParent().getParent(); }
    public Path getInstanceRoot(GameInstanceID id) { return repository.getVersionRoot(id.id()); }
    public Path getLibrariesDirectory() { return repository.getLibrariesDirectory(effective); }
    public Path getLibraryFile(GameInstanceID owner, Library library) {
        return repository.getLibraryFile(owner.equals(getId()) ? effective : repository.getVersion(owner.id()), library);
    }
    public Path getAssetDirectory() { return repository.getAssetDirectory(getId().id(), resolved.getAssetIndex().getId()); }
    public Path getAssetIndexFile(String assetId) { return repository.getIndexFile(getId().id(), assetId); }
    public Path getAssetObject(AssetObject object) {
        return repository.getAssetObject(getId().id(), resolved.getAssetIndex().getId(), object);
    }
    public Path getLoggingObject(String assetId, LoggingInfo info) {
        return repository.getLoggingObject(getId().id(), assetId, info);
    }
}
