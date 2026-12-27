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
package org.jackhuang.hmcl.ui.construct;

import javafx.css.PseudoClass;
import javafx.scene.control.SkinBase;
import javafx.scene.layout.BorderPane;
import org.jackhuang.hmcl.ui.FXUtils;

public class AdvancedListItemSkin extends SkinBase<AdvancedListItem> {
    private static final PseudoClass SELECTED = PseudoClass.getPseudoClass("selected");

    public AdvancedListItemSkin(AdvancedListItem skinnable) {
        super(skinnable);

        FXUtils.onChangeAndOperate(skinnable.activeProperty(), active -> {
            skinnable.pseudoClassStateChanged(SELECTED, active);
        });

        BorderPane root = new BorderPane();
        root.getStyleClass().add("container");
        root.setPickOnBounds(false);

        RipplerContainer container = new RipplerContainer(root);

        TwoLineListItem item = new TwoLineListItem();
        root.setCenter(item);
        if (skinnable.getStyleClass().contains("navigation-drawer-item")) {
            // Place the wave over the selected row's opaque background.
            container.setPosition(com.jfoenix.controls.JFXRippler.RipplerPos.FRONT);
            org.jackhuang.hmcl.ui.pcl.PCLTheme.animateSelectionFill(root);
            org.jackhuang.hmcl.ui.pcl.PCLTheme.animateInk(item);
            if (skinnable.getLeftGraphic() != null)
                org.jackhuang.hmcl.ui.pcl.PCLTheme.animateInk(skinnable.getLeftGraphic());
        }
        item.setMouseTransparent(true);
        item.titleProperty().bind(skinnable.titleProperty());
        item.subtitleProperty().bind(skinnable.subtitleProperty());

        root.leftProperty().bind(skinnable.leftGraphicProperty());
        root.rightProperty().bind(skinnable.rightGraphicProperty());

        getChildren().setAll(container);
    }
}
