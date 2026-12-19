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
import javafx.animation.Timeline;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Cursor;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Rectangle;
import javafx.util.Duration;
import org.jackhuang.hmcl.ui.SVG;
import org.jackhuang.hmcl.ui.animation.AnimationUtils;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/// PCL2 `Controls/MyCard.vb` port of the `CanSwap` / `IsSwapped` behaviour.
///
/// A `MyCard` is a white 5px-radius panel with a bold 13px heading at (15,12)
/// and a chevron at the top-right. Clicking the heading toggles `IsSwapped`:
/// the card collapses to `SwapedHeight = 40` and the chevron rotates from
/// 180deg to 0 over 250ms with `AniEaseOutFluent(ExtraStrong)`.
///
/// `StartHeightAnimation` uses a 150ms OutFluent(ExtraStrong) ease for short
/// distances (<= 800px), otherwise a constant-velocity segment followed by a
/// deceleration segment. This port animates the viewport's `maxHeight` (which
/// drives the VBox's layout height) with an equivalent two-phase curve; the
/// body is clipped so its content does not overflow while collapsing.
///
/// PCL2 uses this heavily on `PageDownloadInstall.xaml.vb` (the Forge /
/// Fabric / OptiFine cards) and on `PageLaunchRight.xaml` for the log card.
@NotNullByDefault
public class PCLCollapsibleCard extends VBox {

    /// PCL heading occupies (15,12) -> (..,28); the swap hit area is
    /// `SwapedHeight - 6 = 34`, so the whole heading row is clickable.
    private static final double HEADER_HEIGHT = 28;
    private static final Insets EXPANDED_PADDING = new Insets(12, 15, 13, 15);
    /// Keep the content at its natural height and animate only its visible area.
    private final StackPane viewport = new StackPane();

    private final StackPane titleBar = new StackPane();
    private final HBox titleAccessories = new HBox(8);
    private final VBox body = new VBox(4);
    private final Node arrow;
    private final Label titleLabel;

    private boolean swapped;
    private @Nullable Timeline heightAnimation;
    private @Nullable Timeline arrowAnimation;

    /// Builds an expanded, collapsible `MyCard`.
    ///
    /// @param title   the `MyCard.Title` heading.
    /// @param content the `SwapControl` children.
    public PCLCollapsibleCard(String title, Node... content) {
        getStyleClass().addAll("hpcl-flow-card", "hpcl-collapsible-card");
        setMaxWidth(Double.MAX_VALUE);
        setPadding(EXPANDED_PADDING);
        setSpacing(0);

        titleLabel = PCLTheme.createCardTitle(title);
        titleLabel.setMaxWidth(Double.MAX_VALUE);
        StackPane.setAlignment(titleLabel, Pos.CENTER_LEFT);

        arrow = SVG.ARROW_DROP_DOWN.createIcon(10);
        arrow.getStyleClass().add("hpcl-collapsible-arrow");
        // PCL `MainSwap` starts at RotateTransform(180) for an expanded card.
        arrow.setRotate(180);
        arrow.setMouseTransparent(true);
        StackPane arrowHost = new StackPane(arrow);
        titleAccessories.setAlignment(Pos.CENTER_RIGHT);
        titleAccessories.getChildren().setAll(arrowHost);
        StackPane.setAlignment(titleAccessories, Pos.CENTER_RIGHT);

        titleBar.getChildren().setAll(titleLabel, titleAccessories);
        titleBar.setMinHeight(HEADER_HEIGHT);
        titleBar.setPrefHeight(HEADER_HEIGHT);
        titleBar.setMaxHeight(HEADER_HEIGHT);
        titleBar.getStyleClass().add("hpcl-collapsible-title-bar");
        titleBar.setCursor(Cursor.HAND);
        // PCL checks `Mouse.GetPosition(Me).Y <= SwapedHeight - 6`; the whole
        // header row (28px) is inside that threshold.
        titleBar.setOnMouseClicked(e -> setSwapped(!swapped));

        body.getStyleClass().add("hpcl-flow-card-body");
        body.getChildren().setAll(content);
        body.setMinHeight(USE_PREF_SIZE);
        viewport.setMinHeight(0);
        viewport.setAlignment(Pos.TOP_LEFT);
        viewport.getChildren().add(body);
        Rectangle clip = new Rectangle();
        clip.widthProperty().bind(viewport.widthProperty());
        clip.heightProperty().bind(viewport.heightProperty());
        viewport.setClip(clip);
        getChildren().setAll(titleBar, viewport);
    }

    /// Puts a small control (e.g. PCL's tip-refresh `MyIconButton`) to the
    /// left of the chevron. Its clicks are consumed so pressing it does not
    /// also toggle the card, matching PCL's `PanClick` separation.
    public void setTitleAccessory(Node node) {
        node.addEventFilter(MouseEvent.MOUSE_CLICKED, event -> event.consume());
        Node arrowHost = titleAccessories.getChildren().isEmpty()
                ? null : titleAccessories.getChildren().get(titleAccessories.getChildren().size() - 1);
        if (arrowHost == null) titleAccessories.getChildren().setAll(node);
        else titleAccessories.getChildren().setAll(node, arrowHost);
    }

    /// PCL `MyCard.IsSwapped`.
    public boolean isSwapped() {
        return swapped;
    }

    /// Sets the collapsed state with PCL's height + chevron animation.
    public void setSwapped(boolean value) {
        setSwapped(value, true);
    }

    /// Sets the collapsed state. `animate = false` is PCL's `Loaded` path,
    /// which applies the collapsed height without a height animation.
    public void setSwapped(boolean value, boolean animate) {
        if (swapped == value) return;
        // stop() rewinds a Timeline. Capture the rendered frame before reversing.
        double from = viewport.isManaged() ? viewport.getHeight() : 0;
        double rotation = arrow.getRotate();
        if (heightAnimation != null) {
            heightAnimation.stop();
            heightAnimation = null;
        }
        if (arrowAnimation != null) {
            arrowAnimation.stop();
            arrowAnimation = null;
        }
        swapped = value;
        viewport.setManaged(true);
        viewport.setVisible(true);
        double width = getWidth() - snappedLeftInset() - snappedRightInset();
        double to = value ? 0 : body.prefHeight(width > 0 ? width : -1);
        double angle = value ? 0 : 180;
        if (!animate || !AnimationUtils.isAnimationEnabled() || getScene() == null) {
            arrow.setRotate(angle);
            finishHeight();
            return;
        }

        viewport.setMaxHeight(from);
        arrow.setRotate(rotation);
        double duration = Math.abs(to - from) <= 800 ? 150 : 300;
        heightAnimation = new Timeline(new KeyFrame(Duration.millis(duration),
                new KeyValue(viewport.maxHeightProperty(), to, PCLTheme.OUT_EXTRA_STRONG)));
        heightAnimation.setOnFinished(e -> {
            if (e.getSource() == heightAnimation) finishHeight();
        });
        arrowAnimation = new Timeline(new KeyFrame(Duration.millis(250),
                new KeyValue(arrow.rotateProperty(), angle, PCLTheme.OUT_EXTRA_STRONG)));
        arrowAnimation.setOnFinished(e -> arrowAnimation = null);
        heightAnimation.play();
        arrowAnimation.play();
    }

    /// The terminal frame and the final layout occupy exactly the same space.
    private void finishHeight() {
        heightAnimation = null;
        viewport.setMaxHeight(swapped ? 0 : Double.MAX_VALUE);
        viewport.setVisible(!swapped);
        viewport.setManaged(!swapped);
    }
}
