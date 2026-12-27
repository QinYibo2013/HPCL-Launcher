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
package org.jackhuang.hmcl.ui.animation;

import javafx.animation.Animation;
import javafx.animation.Interpolator;
import javafx.application.Platform;
import javafx.scene.CacheHint;
import javafx.scene.Node;
import javafx.scene.layout.Pane;
import javafx.scene.layout.StackPane;
import javafx.util.Duration;
import org.jackhuang.hmcl.ui.FXUtils;
import org.jetbrains.annotations.Nullable;

public class TransitionPane extends StackPane {

    private Node currentNode;

    /// Invalidates starts deferred by an earlier navigation.
    private long navigation;

    /// The running transition, if the deferred start has executed.
    private @Nullable Animation activeAnimation;

    /// Restores temporary cache settings when a transition ends or is interrupted.
    private @Nullable Runnable restoreCache;

    public TransitionPane() {
        FXUtils.setOverflowHidden(this);
    }

    public Node getCurrentNode() {
        return currentNode;
    }

    public final void setContent(Node newView, AnimationProducer transition) {
        setContent(newView, transition, Motion.SHORT4);
    }

    public final void setContent(Node newView, AnimationProducer transition, Duration duration) {
        setContent(newView, transition, duration, Motion.EASE);
    }

    public void setContent(Node newView, AnimationProducer transition,
                           Duration duration, Interpolator interpolator) {
        long request = ++navigation;
        if (activeAnimation != null) {
            activeAnimation.stop();
            if (currentNode != null) AnimationUtils.reset(currentNode, true);
            activeAnimation = null;
        }
        if (restoreCache != null) {
            restoreCache.run();
            restoreCache = null;
        }
        setMouseTransparent(false);
        Node previousNode = currentNode != newView && getWidth() > 0 && getHeight() > 0 ? currentNode : null;
        currentNode = newView;

        if (!AnimationUtils.isAnimationEnabled() || previousNode == null || transition == ContainerAnimations.NONE) {
            AnimationUtils.reset(newView, true);
            getChildren().setAll(newView);
            return;
        }

        if (transition == PCLAnimations.FORWARD) {
            getChildren().setAll(newView);
            transition.init(this, previousNode, newView);
            Animation fade = transition.animate(this, previousNode, newView, duration, interpolator);
            activeAnimation = fade;
            fade.setOnFinished(e -> {
                if (navigation == request) activeAnimation = null;
            });
            fade.play();
            return;
        }

        getChildren().setAll(previousNode, newView);

        setMouseTransparent(true);
        transition.init(this, previousNode, newView);

        CacheHint cacheHint = newView instanceof Cacheable cacheable
                ? cacheable.getCacheHint(transition)
                : null;

        if (cacheHint != null) {
            boolean cached = newView.isCache();
            CacheHint originalHint = newView.getCacheHint();
            restoreCache = () -> {
                newView.setCache(cached);
                newView.setCacheHint(originalHint);
            };
            newView.setCache(true);
            newView.setCacheHint(cacheHint);
        }

        // runLater or "init" will not work
        Platform.runLater(() -> {
            if (request != navigation) return;
            Animation newAnimation = transition.animate(
                    this,
                    previousNode,
                    newView,
                    duration, interpolator);
            newAnimation.setOnFinished(e -> {
                setMouseTransparent(false);
                if (previousNode != currentNode) {
                    getChildren().remove(previousNode);
                }

                activeAnimation = null;
                if (restoreCache != null) {
                    restoreCache.run();
                    restoreCache = null;
                }
            });
            activeAnimation = newAnimation;
            newAnimation.play();
        });

    }

    public interface AnimationProducer {
        default void init(TransitionPane container, Node previousNode, Node nextNode) {
            AnimationUtils.reset(previousNode, true);
            AnimationUtils.reset(nextNode, false);
        }

        Animation animate(Pane container, Node previousNode, Node nextNode,
                          Duration duration, Interpolator interpolator);

        default @Nullable TransitionPane.AnimationProducer opposite() {
            return null;
        }
    }

    /// Marks a node as cacheable as a bitmap during animation.
    public interface Cacheable {
        /// @return the [cache hint][CacheHint] to use when caching this node during the given animation,
        ///         or `null` to not cache it.
        default @Nullable CacheHint getCacheHint(AnimationProducer animationProducer) {
            // https://github.com/HMCL-dev/HMCL/issues/4789
            return animationProducer == ContainerAnimations.SLIDE_UP_FADE_IN ? CacheHint.SPEED : null;
        }
    }
}
