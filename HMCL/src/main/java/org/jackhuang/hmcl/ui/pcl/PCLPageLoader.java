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
package org.jackhuang.hmcl.ui.pcl;

import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.PauseTransition;
import javafx.animation.Timeline;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.util.Duration;
import org.jackhuang.hmcl.ui.animation.AnimationUtils;

/// PCL2 `MyPageRight.PageLoaderInit` / `PageDownloadInstall.PanLoad`.
///
/// PCL2 shows a centred white `MyCard` with a `MyLoading` pickaxe whenever a
/// right-hand page has a background loader. It waits 400ms before entering,
/// holds at least 400ms, then fades out while the content enters. The install
/// page uses the same card with `ShowProgress=True` ("正在加载 - NN%").
///
/// This is a reusable HPCL counterpart: [show] / [hide] play PCL's entrance
/// and exit, [setProgress] drives the caption, and [showError] keeps the card
/// on screen with the retry affordance (`MyLoading` click to reload).
public final class PCLPageLoader extends StackPane {

    private final VBox card = new VBox();
    private final PCLLoading loading;
    private Timeline current;
    private Runnable onRetry;
    /// PCL `MyPageRight.LoaderWait`: the loader
    /// appears only when work takes longer than 400 ms.
    private static final int LOADER_WAIT = 400;
    private PauseTransition pendingShow;
    private boolean hiding;
    private long shownAt = -1;

    public PCLPageLoader(String text, boolean showProgress) {
        getStyleClass().add("hpcl-page-loader");
        setAlignment(Pos.CENTER);
        setPickOnBounds(false);
        // As a child of a StackPane this layer is stretched to the whole pane;
        // that is fine (it is transparent), but keep a reference so the card
        // itself is never stretched: it is fixed pref-size and centred.
        setMaxSize(Double.MAX_VALUE, Double.MAX_VALUE);

        loading = new PCLLoading(text);
        loading.setShowProgress(showProgress);
        loading.setOnRetry(() -> {
            if (onRetry != null) onRetry.run();
        });

        // PCL `PanLoad`: a centred MyCard with the loader inset 20/20/20/17.
        card.getStyleClass().addAll("hpcl-flow-card", "hpcl-page-loader-card");
        card.setAlignment(Pos.CENTER);
        card.setPadding(new Insets(20, 20, 17, 20));
        card.getChildren().setAll(loading);
        // Prevent StackPane from stretching the white card across the pane.
        card.setMinWidth(220);
        card.setPrefWidth(240);
        card.setMaxWidth(280);
        card.setMaxHeight(Region.USE_PREF_SIZE);
        StackPane.setAlignment(card, Pos.CENTER);

        getChildren().setAll(card);
        setVisible(false);
        setManaged(false);
        setOpacity(0);
    }

    public void setOnRetry(Runnable retry) {
        this.onRetry = retry;
    }

    public void setText(String text) {
        loading.setText(text);
    }

    public void setProgress(double value) {
        loading.setProgress(value);
    }

    public PCLLoading getLoading() {
        return loading;
    }

    /// PCL `PageLoaderState` -> LoaderEnter: card fades in and slides down
    /// from -16px, pickaxe starts swinging.
    public void show() {
        if (hiding) {
            doShow();
            return;
        }
        if (shownAt >= 0 || pendingShow != null) return;
        if (!AnimationUtils.isAnimationEnabled()) {
            doShow();
            return;
        }
        pendingShow = new PauseTransition(Duration.millis(LOADER_WAIT));
        pendingShow.setOnFinished(e -> {
            pendingShow = null;
            doShow();
        });
        pendingShow.play();
    }

    /// For pages that deliberately show the pickaxe card (the "更多" hub and
    /// the version list) rather than waiting on a real background loader.
    /// `LoaderWait` only exists to avoid flashing on fast real loads.
    public void showImmediately() {
        if (pendingShow != null) {
            pendingShow.stop();
            pendingShow = null;
        }
        if (hiding) {
            doShow();
            return;
        }
        if (shownAt >= 0) return;
        doShow();
    }

    private void doShow() {
        if (current != null) current.pause();
        boolean resume = hiding;
        hiding = false;
        setMouseTransparent(false);
        shownAt = System.currentTimeMillis();
        setManaged(true);
        setVisible(true);
        loading.start();
        if (!AnimationUtils.isAnimationEnabled()) {
            setOpacity(1);
            card.setTranslateY(0);
            return;
        }
        if (!resume) {
            card.setTranslateY(-16);
            setOpacity(0);
        }
        current = new Timeline(
                new KeyFrame(Duration.millis(115), new KeyValue(opacityProperty(), 1, PCLTheme.OUT_WEAK)),
                new KeyFrame(Duration.millis(265), new KeyValue(card.translateYProperty(), 0, PCLTheme.OUT_MIDDLE)));
        current.setOnFinished(e -> current = null);
        current.play();
    }

    /// Reveal ready content on this pulse. The outgoing loader can never
    /// delay a navigation or consume a click while fading away.
    public void hide(Runnable ready) {
        if (pendingShow != null) {
            pendingShow.stop();
            pendingShow = null;
        }
        if (current != null) current.pause();
        hiding = true;
        setMouseTransparent(true);
        if (shownAt < 0 || !AnimationUtils.isAnimationEnabled()) {
            finish();
        } else {
            current = new Timeline(new KeyFrame(Duration.millis(110),
                    new KeyValue(opacityProperty(), 0, PCLTheme.IN_WEAK),
                    new KeyValue(card.translateYProperty(), -6, PCLTheme.IN_WEAK)));
            current.setOnFinished(e -> {
                if (e.getSource() == current && hiding) finish();
            });
            current.play();
        }
        if (ready != null) ready.run();
    }

    private void finish() {
        current = null;
        hiding = false;
        setVisible(false);
        setManaged(false);
        setOpacity(0);
        shownAt = -1;
        loading.stop();
    }

    /// PCL `MyLoading` error state: keep the card and show a clickable cross.
    public void showError(String message, Runnable retry) {
        onRetry = retry;
        // An error must be visible even if the 400 ms LoaderWait has not
        // elapsed yet.
        if (pendingShow != null) {
            pendingShow.stop();
            pendingShow = null;
        }
        if (shownAt < 0 || hiding) doShow();
        loading.setError(message);
    }

    /// PCL `MyPageRight.TriggerEnterAnimation` on the freshly built content
    /// container: collect the card/TextBlock level blocks and stagger them.
    public static void reveal(Node content) {
        if (content == null) return;
        PCLTheme.playPageEnter(content);
    }
}
