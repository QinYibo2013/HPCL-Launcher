package org.jackhuang.hmcl.auth.microsoft;

import org.jackhuang.hmcl.auth.AuthenticationException;
import org.jackhuang.hmcl.auth.CredentialExpiredException;
import org.jackhuang.hmcl.auth.OAuth;
import org.jackhuang.hmcl.auth.microsoft.MicrosoftService.MinecraftJavaEditionLicenseNotFoundException;
import org.jackhuang.hmcl.auth.microsoft.MicrosoftService.MinecraftLicense;
import org.jackhuang.hmcl.auth.microsoft.MicrosoftService.MinecraftLicenseItem;
import org.jetbrains.annotations.NotNullByDefault;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/// Exercises the launch checks without calling Microsoft or using real account data.
@NotNullByDefault
class MicrosoftOwnershipTest {
    /// A successful store response alone must never grant a license.
    @Test
    void rejectsMissingEmptyAndUnrelatedItems() {
        assertThrows(MinecraftJavaEditionLicenseNotFoundException.class, () -> MicrosoftService.requireOwnership(null));
        assertThrows(MinecraftJavaEditionLicenseNotFoundException.class,
                () -> MicrosoftService.requireOwnership(new MinecraftLicense(List.of(), "", "")));
        assertThrows(MinecraftJavaEditionLicenseNotFoundException.class,
                () -> MicrosoftService.requireOwnership(license("game_other")));
    }

    /// Verify an explicit Java Edition entitlement.
    @Test
    void acceptsJavaGame() throws AuthenticationException {
        MicrosoftService.requireOwnership(license("game_minecraft"));
    }

    /// A session that succeeded once still has to pass the next live check.
    @Test
    void rejectsRevokedOwnershipAndOfflineFallback() throws AuthenticationException {
        var account = new MicrosoftAccount(new RevokedService(), OAuth.GrantFlow.DEVICE);
        assertThrows(MinecraftJavaEditionLicenseNotFoundException.class, account::verifyForLaunch);
        assertThrows(CredentialExpiredException.class, account::playOffline);
    }

    /// Constructs a store fixture with one item.
    private static MinecraftLicense license(String name) {
        return new MinecraftLicense(List.of(new MinecraftLicenseItem(name, "")), "", "");
    }

    /// Simulates loss of access between login and launching.
    @NotNullByDefault
    private static final class RevokedService extends MicrosoftService {
        /// Authentication and validation are both supplied locally.
        RevokedService() {
            super(new DeviceCallback());
        }

        /// Provide a session whose expiration alone would otherwise allow play.
        @Override
        public MicrosoftSession authenticate(OAuth.GrantFlow flow) {
            return new MicrosoftSession("Bearer", "fixture", Long.MAX_VALUE, "fixture",
                    new MicrosoftSession.User("fixture"), new MicrosoftSession.GameProfile(UUID.randomUUID(), "Player"));
        }

        /// Deny launch even though the token has time left.
        @Override
        boolean validate(MicrosoftSession session) throws AuthenticationException {
            throw new MinecraftJavaEditionLicenseNotFoundException();
        }
    }
}
