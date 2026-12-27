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
package org.jackhuang.hmcl.ui.animation;

import javafx.animation.Animation;
import javafx.animation.Interpolator;
import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.Timeline;
import javafx.scene.Node;
import javafx.scene.layout.Pane;
import javafx.util.Duration;
import org.jackhuang.hmcl.ui.animation.TransitionPane.AnimationProducer;
import org.jackhuang.hmcl.ui.pcl.PCLTheme;
import org.jetbrains.annotations.NotNullByDefault;

/// PCL starts the two panels separately. Only the new page is interactive
/// from the first pulse. Back mirrors forward without waiting for a separate exit phase.
@NotNullByDefault
public final class PCLAnimations {
    public static final Duration DURATION = Duration.millis(205);
    public static final Interpolator EASE = PCLTheme.OUT_MIDDLE;
    public static final AnimationProducer FORWARD = new PageMotion(1);
    public static final AnimationProducer BACKWARD = new PageMotion(-1);
    public static final AnimationProducer FADE_SCALE = FORWARD;

    private record PageMotion(int direction) implements AnimationProducer {
        @Override
        public void init(TransitionPane container, Node previousNode, Node nextNode) {
            AnimationUtils.reset(nextNode, false);
            nextNode.setTranslateY(direction * 9);
        }

        @Override
        public Animation animate(Pane container, Node previous, Node next, Duration duration, Interpolator interpolator) {
            // Don't yank a partially visible, interrupted page across its resting position.
            double exit = previous.getTranslateY() == 0 ? -6 * direction : previous.getTranslateY();
            return new Timeline(
                    new KeyFrame(Duration.millis(140),
                            new KeyValue(previous.opacityProperty(), 0, Interpolator.EASE_BOTH),
                            new KeyValue(previous.translateYProperty(), exit, Interpolator.EASE_OUT)),
                    new KeyFrame(Duration.millis(155), new KeyValue(next.opacityProperty(), 1, PCLTheme.OUT_WEAK)),
                    new KeyFrame(duration, new KeyValue(next.translateYProperty(), 0, interpolator)));
        }

        @Override public AnimationProducer opposite() {
            return direction > 0 ? BACKWARD : FORWARD;
        }
    }

    private PCLAnimations() {
    }
}
