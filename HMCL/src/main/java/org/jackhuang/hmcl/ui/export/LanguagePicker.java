/*
 * Hello Minecraft! Launcher
 * Copyright (C) 2026  huangyuhui <huanghongxun2008@126.com> and contributors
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
package org.jackhuang.hmcl.ui.export;

import com.jfoenix.controls.JFXCheckBox;
import com.jfoenix.controls.JFXTextField;
import javafx.application.Platform;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import org.jackhuang.hmcl.game.GameRepository;
import org.jackhuang.hmcl.setting.SettingsManager;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

final class LanguagePicker extends HBox {
    private final JFXCheckBox enabled = new JFXCheckBox("自动设置语言");
    private final MenuButton menu = new MenuButton("正在读取游戏语言…");
    private GameLanguages.Language selected;

    LanguagePicker(GameRepository repo, String version) {
        super(12);
        setAlignment(Pos.CENTER_LEFT);
        getChildren().addAll(enabled, menu);
        var preferences = SettingsManager.userState();
        enabled.setSelected(preferences.exportSetLanguageProperty().get());
        enabled.selectedProperty().addListener((o, old, on) -> preferences.exportSetLanguageProperty().set(on));
        menu.setPrefWidth(260);
        menu.setDisable(true);
        CompletableFuture.supplyAsync(() -> {
            try {
                return GameLanguages.load(repo, version);
            } catch (IOException ex) {
                throw new CompletionException(ex);
            }
        }).whenCompleteAsync((choices, error) -> {
            if (error != null || choices.isEmpty()) {
                menu.setText("缺少语言资源，请补全游戏或取消勾选");
                menu.setTooltip(new Tooltip(menu.getText()));
                return;
            }
            selected = choices.stream().filter(c -> c.code().equalsIgnoreCase(preferences.exportLanguageProperty().get()))
                    .findFirst().orElseGet(() -> choices.stream().filter(c -> c.code().equalsIgnoreCase("zh_cn"))
                            .findFirst().orElse(choices.get(0)));
            menu.setText(selected.toString());
            menu.disableProperty().bind(enabled.selectedProperty().not());
            var search = new JFXTextField();
            search.setPromptText("搜索语言、地区或代码");
            var list = new ListView<GameLanguages.Language>();
            list.setPrefSize(294, 200);
            list.setPlaceholder(new Label("没有匹配的语言"));
            list.getItems().setAll(choices);
            search.textProperty().addListener((o, old, value) -> {
                String keyword = value.strip().toLowerCase(Locale.ROOT);
                list.getItems().setAll(choices.stream().filter(c ->
                        c.toString().toLowerCase(Locale.ROOT).contains(keyword)).toList());
                list.getSelectionModel().selectFirst();
            });
            Runnable choose = () -> {
                var item = list.getSelectionModel().getSelectedItem();
                if (item == null) return;
                selected = item;
                preferences.exportLanguageProperty().set(item.code());
                menu.setText(item.toString());
                menu.hide();
            };
            list.setCellFactory(view -> new ListCell<>() {
                {
                    setOnMouseClicked(e -> {
                        if (!isEmpty() && e.isStillSincePress()) {
                            view.getSelectionModel().select(getItem());
                            choose.run();
                        }
                    });
                }
                @Override protected void updateItem(GameLanguages.Language item, boolean empty) {
                    super.updateItem(item, empty);
                    setText(empty || item == null ? null : item.toString());
                }
            });
            list.setOnKeyPressed(e -> { if (e.getCode() == KeyCode.ENTER) choose.run(); });
            search.setOnAction(e -> choose.run());
            search.setOnKeyPressed(e -> { if (e.getCode() == KeyCode.DOWN) list.requestFocus(); });
            menu.getItems().add(new CustomMenuItem(new VBox(8, search, list), false));
            menu.setOnShown(e -> {
                search.clear();
                list.getSelectionModel().select(selected);
                list.scrollTo(selected);
                search.requestFocus();
            });
        }, Platform::runLater);
    }

    @Nullable String code() {
        if (!enabled.isSelected()) return null;
        if (selected == null) throw new IllegalArgumentException(menu.getText());
        return selected.code();
    }
}
