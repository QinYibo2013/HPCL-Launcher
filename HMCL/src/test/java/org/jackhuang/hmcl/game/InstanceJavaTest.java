package org.jackhuang.hmcl.game;

import org.jackhuang.hmcl.java.JavaInfo;
import org.jackhuang.hmcl.java.JavaRuntime;
import org.jackhuang.hmcl.util.platform.*;
import org.jackhuang.hmcl.util.versioning.GameVersionNumber;
import org.jetbrains.annotations.NotNullByDefault;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/// Verifies that instance Java selection honors version and architecture constraints.
@NotNullByDefault
class InstanceJavaTest {
    /// The chooser must reject an old or wrong-architecture JVM even when the path is present.
    @Test
    void checksRuntimeCompatibility() {
        var version = new GameInstanceManifest(new GameInstanceID("Fixture")).withJavaVersion(GameJavaVersion.JAVA_21);
        var game = GameVersionNumber.asGameVersion("1.21.1");
        Path binary = Path.of("Java Fixture", "bin", "java.exe");
        assertTrue(InstanceJava.compatible(JavaRuntime.of(binary,
                new JavaInfo(Platform.SYSTEM_PLATFORM, "21.0.1", "Fixture"), false), game, version));
        assertFalse(InstanceJava.compatible(JavaRuntime.of(binary,
                new JavaInfo(Platform.SYSTEM_PLATFORM, "1.8.0_401", "Fixture"), false), game, version));
        var other = Architecture.SYSTEM_ARCH == Architecture.X86 ? Architecture.X86_64 : Architecture.X86;
        assertFalse(InstanceJava.compatible(JavaRuntime.of(binary, new JavaInfo(
                Platform.getPlatform(OperatingSystem.CURRENT_OS, other), "21.0.1", "Fixture"), false), game, version));
    }
}
