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

/// Cross-fade in place. Both pages start on the same pulse, with only the new
/// page accepting input. TransitionPane owns interruption and cleanup.
@NotNullByDefault
public final class PCLAnimations {
    public static final Duration DURATION = Duration.millis(185);
    public static final Interpolator EASE = PCLTheme.OUT_MIDDLE;
    public static final AnimationProducer FORWARD = new AnimationProducer() {
        @Override
        public void init(TransitionPane container, Node previousNode, Node nextNode) {
            AnimationUtils.reset(nextNode, true);
            nextNode.setOpacity(0);
            nextNode.setTranslateY(5);
        }

        @Override
        public Animation animate(Pane container, Node previousNode, Node nextNode,
                                 Duration duration, Interpolator interpolator) {
            return new Timeline(
                    new KeyFrame(Duration.millis(145),
                            new KeyValue(previousNode.opacityProperty(), 0, Interpolator.EASE_BOTH)),
                    new KeyFrame(DURATION,
                            new KeyValue(nextNode.opacityProperty(), 1, EASE),
                            new KeyValue(nextNode.translateYProperty(), 0, EASE)));
        }

        @Override
        public AnimationProducer opposite() {
            return this;
        }
    };
    public static final AnimationProducer BACKWARD = FORWARD;
    public static final AnimationProducer FADE_SCALE = FORWARD;

    private PCLAnimations() {
    }
}
