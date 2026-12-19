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

import com.jfoenix.controls.JFXComboBox;
import com.jfoenix.controls.JFXListCell;
import javafx.scene.control.ListCell;
import javafx.scene.text.Font;
import javafx.util.StringConverter;
import org.jackhuang.hmcl.util.javafx.BindingMapping;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import static javafx.collections.FXCollections.emptyObservableList;
import static javafx.collections.FXCollections.observableList;
import static javafx.collections.FXCollections.singletonObservableList;
import static org.jackhuang.hmcl.util.i18n.I18n.i18n;

/// Lazily lists installed fonts and labels the implicit default without changing the setting.
@NotNullByDefault
public final class FontComboBox extends JFXComboBox<String> {

    /// The popup is populated only on first use, including keyboard access.
    private boolean loaded;

    /// Keep the selected value visible even when the backing preference is null.
    public FontComboBox() {
        setMinWidth(260);
        // A null value is rendered directly by the skin, bypassing ListCell.updateItem.
        // Using promptText would also draw JFoenix's floating prompt over the same text.
        setConverter(new StringConverter<>() {
            @Override
            public String toString(@Nullable String family) {
                return family == null || family.isBlank() ? i18n("message.default") : family;
            }

            @Override
            public String fromString(String family) {
                return family;
            }
        });
        setButtonCell(new ListCell<>() {
            @Override
            protected void updateItem(@Nullable String item, boolean empty) {
                super.updateItem(item, empty);
                setText(getConverter().toString(item));
                setGraphic(null);
            }
        });

        setCellFactory(listView -> new JFXListCell<>() {
            @Override
            public void updateItem(@Nullable String item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty ? null : item);
                setGraphic(null);
                setStyle(empty || item == null ? "" : "-fx-font-family: \"" + item + "\"");
            }
        });

        itemsProperty().bind(BindingMapping.of(valueProperty())
                .map(value -> value == null ? emptyObservableList() : singletonObservableList(value)));
        setOnShowing(event -> {
            if (!loaded) {
                itemsProperty().unbind();
                setItems(observableList(Font.getFamilies()));
                loaded = true;
            }
        });
    }
}
