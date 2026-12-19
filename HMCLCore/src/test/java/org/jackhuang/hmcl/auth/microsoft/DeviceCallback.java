package org.jackhuang.hmcl.auth.microsoft;

import org.jackhuang.hmcl.auth.OAuth;
import org.jetbrains.annotations.NotNullByDefault;

/// Records device-flow events without opening a real browser.
@NotNullByDefault
final class DeviceCallback implements OAuth.Callback {
    /// The address presented for manual code entry.
    String verification = "";
    /// The address supplied to the browser.
    String browser = "";
    /// Whether the token exchange succeeded.
    boolean completed;

    /// Device authorization must not request a browser callback server.
    @Override
    public OAuth.Session startServer() {
        throw new AssertionError();
    }

    /// Capture the verification URL issued by the fixture.
    @Override
    public void grantDeviceCode(String code, String uri) {
        verification = uri;
    }

    /// Capture successful authorization.
    @Override
    public void loginCompletedDeviceCode() {
        completed = true;
    }

    /// Capture the browser target.
    @Override
    public void openBrowser(OAuth.GrantFlow flow, String url) {
        browser = url;
    }

    /// Synthetic value for the loopback test server.
    @Override
    public String getClientId() {
        return "fixture";
    }
}
