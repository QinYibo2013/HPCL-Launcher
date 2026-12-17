package org.jackhuang.hmcl.auth.microsoft;

import org.jetbrains.annotations.NotNullByDefault;
import org.jackhuang.hmcl.auth.AuthenticationException;
import org.jackhuang.hmcl.auth.OAuth;
import org.jackhuang.hmcl.auth.microsoft.MicrosoftService.MinecraftJavaEditionLicenseNotFoundException;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/// Tests fail-closed behavior with synthetic service replies, without a real account or AppID.
@NotNullByDefault
final class ReviewOwnershipTest {
    /// A profile identifier used only in these test fixtures.
    private static final UUID PROFILE = UUID.fromString("1b2c3d4e-12a1-43ee-87bf-ccd11223aabb");

    /// A successful HTTP response is insufficient without the explicit entitlement.
    @Test
    void requiresJavaEntitlement() {
        assertThrows(MinecraftJavaEditionLicenseNotFoundException.class, () -> MicrosoftService.requireJavaOwnership(null));
        assertThrows(MinecraftJavaEditionLicenseNotFoundException.class, () -> MicrosoftService.requireJavaOwnership(license("game_minecraft_bedrock")));
        assertThrows(MinecraftJavaEditionLicenseNotFoundException.class, () -> MicrosoftService.requireJavaOwnership(new MicrosoftService.MinecraftLicense(List.of(), "", "")));
        assertDoesNotThrow(() -> MicrosoftService.requireJavaOwnership(license("game_minecraft")));
    }

    /// Cached credentials cannot authorize a launch when the network or entitlement check fails.
    @Test
    void refusesCachedSessionOnCheckFailure() {
        Fixture service = new Fixture();
        MicrosoftSession cached = session(PROFILE);
        service.online = false;
        assertThrows(AuthenticationException.class, () -> MicrosoftAccount.refreshVerifiedSession(service, cached, PROFILE));
        service.online = true;
        service.ownsJava = false;
        assertThrows(MinecraftJavaEditionLicenseNotFoundException.class, () -> MicrosoftAccount.refreshVerifiedSession(service, cached, PROFILE));
    }

    /// The verified profile must match, and each launch needs a new online result.
    @Test
    void checksProfileAndRechecksEveryLaunch() throws AuthenticationException {
        Fixture service = new Fixture();
        MicrosoftSession cached = session(PROFILE);
        assertEquals(PROFILE, MicrosoftAccount.refreshVerifiedSession(service, cached, PROFILE).profile().id());
        service.profile = UUID.randomUUID();
        assertThrows(AuthenticationException.class, () -> MicrosoftAccount.refreshVerifiedSession(service, cached, PROFILE));
        service.profile = PROFILE;
        assertNotNull(MicrosoftAccount.refreshVerifiedSession(service, cached, PROFILE));
        assertEquals(3, service.checks);
    }

    /// Produces an in-memory license document with one named entitlement.
    private static MicrosoftService.MinecraftLicense license(String name) {
        return new MicrosoftService.MinecraftLicense(List.of(new MicrosoftService.MinecraftLicenseItem(name, "")), "", "");
    }

    /// Makes a short-lived synthetic session with no external token.
    private static MicrosoftSession session(UUID profile) {
        return new MicrosoftSession("Bearer", "review-test-token", System.currentTimeMillis() + 60_000, "review-test-refresh",
                new MicrosoftSession.User("review-test"), new MicrosoftSession.GameProfile(profile, "ReviewTest"));
    }

    /// A minimal test double for the network refresh boundary.
    @NotNullByDefault
    private static final class Fixture extends MicrosoftService {
        private boolean online = true;
        private boolean ownsJava = true;
        private UUID profile = PROFILE;
        private int checks;

        /// Uses a callback only to satisfy the constructor; test code performs no OAuth requests.
        private Fixture() {
            super((OAuth.Callback) java.lang.reflect.Proxy.newProxyInstance(
                    OAuth.Callback.class.getClassLoader(), new Class<?>[]{OAuth.Callback.class},
                    (proxy, method, args) -> { throw new UnsupportedOperationException(method.getName()); }));
        }

        /// Emulates the online refresh and entitlement outcomes.
        @Override
        public MicrosoftSession refresh(MicrosoftSession oldSession) throws AuthenticationException {
            checks++;
            if (!online) throw new AuthenticationException("Offline test fixture");
            requireJavaOwnership(license(ownsJava ? "game_minecraft" : "other"));
            return session(profile);
        }
    }
}
