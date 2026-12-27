/*
 * Hello Minecraft! Launcher
 * Copyright (C) 2026  HPCL contributors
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
package org.jackhuang.hmcl.ui.animation;

import com.jfoenix.controls.JFXRippler;
import javafx.geometry.Point2D;
import javafx.scene.Node;
import javafx.scene.control.ButtonBase;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;

/// Navigation tabs commit on primary press. A wave is just feedback, never a
/// timer or callback for navigation. Other controls retain release-to-activate.
public final class NavigationPress {
    private Runnable releaseWave;
    private boolean pressed;

    public static void install(Node tab, Runnable navigate) {
        new NavigationPress(tab, navigate);
    }

    private NavigationPress(Node tab, Runnable navigate) {
        tab.addEventFilter(MouseEvent.MOUSE_PRESSED, e -> {
            if (e.getButton() != MouseButton.PRIMARY) return;
            pressed = false;
            if (tab.isDisabled() || e.isPopupTrigger()) return;
            for (Node child = (Node) e.getTarget(); child != null && child != tab; child = child.getParent()) {
                if (child instanceof ButtonBase) return;
            }
            release();
            pressed = true;
            // Own this gesture, so ButtonBehavior cannot fire a second action
            // on release. Keyboard and accessibility still use the normal action.
            e.consume();
            try {
                if (AnimationUtils.isAnimationEnabled() && tab.lookup(".jfx-rippler") instanceof JFXRippler ripple) {
                    Point2D point = ripple.sceneToLocal(e.getSceneX(), e.getSceneY());
                    if (point != null) releaseWave = ripple.createManualRipple(point.getX(), point.getY());
                }
            } finally {
                navigate.run();
            }
        });
        tab.addEventFilter(MouseEvent.MOUSE_RELEASED, e -> {
            if (pressed && e.getButton() == MouseButton.PRIMARY) {
                release();
                e.consume();
            }
        });
        tab.addEventFilter(MouseEvent.MOUSE_CLICKED, e -> {
            if (pressed && e.getButton() == MouseButton.PRIMARY) {
                pressed = false;
                e.consume();
            }
        });
        tab.sceneProperty().addListener((o, old, scene) -> {
            if (scene == null) {
                release();
                pressed = false;
            }
        });
    }

    private void release() {
        if (releaseWave != null) {
            releaseWave.run();
            releaseWave = null;
        }
    }
}
