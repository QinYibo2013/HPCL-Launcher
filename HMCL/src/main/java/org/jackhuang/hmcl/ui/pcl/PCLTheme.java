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

import com.jfoenix.controls.JFXButton;
import javafx.animation.Animation;
import javafx.animation.Interpolator;
import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.PauseTransition;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.Label;
import javafx.scene.transform.Scale;
import javafx.scene.layout.Background;
import javafx.scene.layout.BackgroundFill;
import javafx.scene.layout.HBox;
import javafx.scene.paint.Color;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Circle;
import javafx.util.Duration;
import org.jackhuang.hmcl.Metadata;
import org.jackhuang.hmcl.ui.SVG;
import org.jackhuang.hmcl.ui.animation.AnimationUtils;
import org.jetbrains.annotations.NotNullByDefault;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.jackhuang.hmcl.util.i18n.I18n.i18n;

/// PCL-style visual language for HPCL, implemented with JavaFX.
///
/// The palette, easing curves and durations below are transcribed from PCL's
/// open-source implementation (`ModSecret.vb`, `ModAnimation.vb`,
/// `MyPageRight.vb`, `MyButton.xaml.vb`, `MyCard.vb`):
/// `Meloong-Git/PCL` on GitHub. Only the design parameters are reused; all
/// code here is an original JavaFX implementation.
@NotNullByDefault
public final class PCLTheme {

    // region Palette (PCL ModSecret.vb Color1..Color8, HSL hue 210 / sat 85)

    /// Deep slate used for text and idle card shadows.
    public static final String C1 = "#343D4A";
    /// Deep blue, used for pressed states and borders.
    public static final String C2 = "#0B5BCB";
    /// Primary PCL blue.
    public static final String C3 = "#1370F3";
    /// Bright blue, used for active highlights.
    public static final String C4 = "#4890F5";
    /// Light blue.
    public static final String C5 = "#96C0F9";
    /// Very light blue.
    public static final String C6 = "#D5E6FD";
    /// Hover background.
    public static final String C7 = "#DEECFD";
    /// Page/sidebar background.
    public static final String C8 = "#EAF2FE";

    // endregion

    // region Easing (PCL ModAnimation.vb)

    /// Returns PCL's `AniEaseOutFluent`: `1 - (1 - t)^power`.
    public static Interpolator outFluent(int power) {
        return new Interpolator() {
            @Override
            protected double curve(double t) {
                return 1 - Math.pow(1 - t, power);
            }
        };
    }

    /// Returns PCL's `AniEaseInFluent`: `t^power`.
    public static Interpolator inFluent(int power) {
        return new Interpolator() {
            @Override
            protected double curve(double t) {
                return Math.pow(t, power);
            }
        };
    }

    /// Returns PCL's `AniEaseOutBack`: `1 - (1-t)^p * cos(1.5*pi*t)`,
    /// where `p = 3 - power * 0.5` and power follows `AniEasePower`.
    public static Interpolator outBack(int power) {
        final double p = 3 - power * 0.5;
        return new Interpolator() {
            @Override
            protected double curve(double t) {
                return 1 - Math.pow(1 - t, p) * Math.cos(1.5 * Math.PI * t);
            }
        };
    }

    /// Returns PCL's `AniEaseOutElastic`: `p = power + 4`,
    /// `1 - (1-t)^((p-1)/4) * cos((p-3.5)*pi*t^1.5)`.
    /// PCL uses `AniEasePower.Weak` (2 -> p=6) for toast cards.
    public static Interpolator outElastic(int power) {
        final double p = power + 4;
        return new Interpolator() {
            @Override
            protected double curve(double t) {
                double u = 1 - t;
                return 1 - Math.pow(u, (p - 1) * 0.25)
                        * Math.cos((p - 3.5) * Math.PI * Math.pow(t, 1.5));
            }
        };
    }

    /// Returns PCL's `AniEaseInBack`: `t^p * cos(1.5*pi*(1-t))`,
    /// where `p = 3 - power * 0.5`. Used by the `MyLoading` pickaxe wind-up.
    public static Interpolator inBack(int power) {
        final double p = 3 - power * 0.5;
        return new Interpolator() {
            @Override
            protected double curve(double t) {
                return Math.pow(t, p) * Math.cos(1.5 * Math.PI * (1 - t));
            }
        };
    }

    /// PCL `AniEaseInoutFluent`: slow in / slow out, symmetric around 0.5.
    public static Interpolator inoutFluent(int power) {
        return inoutFluent(power, 0.5);
    }

    /// PCL `AniEaseInoutFluent(Power, MidPoint)`: `MyExtraButton.Ribble`
    /// uses Strong with a 0.3 mid point, so the expansion accelerates later.
    public static Interpolator inoutFluent(int power, double mid) {
        final double pivot = Math.min(0.95, Math.max(0.05, mid));
        return new Interpolator() {
            @Override
            protected double curve(double t) {
                return t < pivot
                        ? Math.pow(t / pivot, power) * pivot
                        : 1 - (1 - pivot) * Math.pow((1 - t) / (1 - pivot), power);
            }
        };
    }

    /// PCL `AniEaseOutFluentWithInitial`: an ease that starts with a non-zero
    /// velocity (`InitialPixelPerSecond`) and settles smoothly. `initial` is
    /// the normalised initial speed; PCL clamps it so it never goes backwards.
    public static Interpolator outFluentWithInitial(int power, double initial) {
        final double alpha = Math.max(0, initial - 1);
        return new Interpolator() {
            @Override
            protected double curve(double t) {
                if (t >= 1) return 1;
                // PCL `AniEaseOutFluentWithInitial.GetValue` (ModAnimation.vb:652):
                // (alpha + 1) * p / (1 + alpha * p). The earlier HPCL blend
                // mixed a fluent tail into a linear head, which had a different
                // velocity profile and made the sidebar slide feel heavy.
                return (alpha + 1) * t / (1 + alpha * t);
            }
        };
    }

    /// PCL `AniEaseInCar`: accelerate like a car pulling away.
    public static Interpolator inCar(int power) {
        return new Interpolator() {
            @Override
            protected double curve(double t) {
                return Math.pow(t, power);
            }
        };
    }

    /// PCL `AniEaseOutCar`: decelerate like a car braking to a stop.
    public static Interpolator outCar(int power) {
        return new Interpolator() {
            @Override
            protected double curve(double t) {
                return 1 - Math.pow(1 - t, power);
            }
        };
    }

    /// PCL `AniEaseInElastic`: overshoot at the start.
    public static Interpolator inElastic(int power) {
        final double p = power + 4;
        return new Interpolator() {
            @Override
            protected double curve(double t) {
                if (t <= 0) return 0;
                if (t >= 1) return 1;
                return Math.pow(t, (p - 1) * 0.25)
                        * Math.cos((p - 3.5) * Math.PI * Math.pow(1 - t, 1.5));
            }
        };
    }

    /// PCL `AniEasePower.Weak` = 2, `Middle` = 3, `Strong` = 4, `ExtraStrong` = 5.
    public static final Interpolator OUT_WEAK = outFluent(2);
    public static final Interpolator OUT_MIDDLE = outFluent(3);
    public static final Interpolator OUT_STRONG = outFluent(4);
    public static final Interpolator OUT_EXTRA_STRONG = outFluent(5);
    public static final Interpolator IN_WEAK = inFluent(2);
    public static final Interpolator IN_MIDDLE = inFluent(3);
    public static final Interpolator IN_STRONG = inFluent(4);
    public static final Interpolator BACK_WEAK = outFluent(2);
    public static final Interpolator BACK_MIDDLE = outFluent(3);
    public static final Interpolator BACK_STRONG = outFluent(4);
    public static final Interpolator IN_BACK_WEAK = inFluent(2);
    public static final Interpolator ELASTIC_WEAK = outFluent(2);
    public static final Interpolator IN_ELASTIC_WEAK = inFluent(2);
    public static final Interpolator INOUT_WEAK = inoutFluent(2);
    public static final Interpolator INOUT_MIDDLE = inoutFluent(3);
    /// PCL `AniEaseInoutFluent(AniEasePower.Strong, 0.3)` for MyExtraButton.Ribble.
    public static final Interpolator RIBBLE_EASE = inoutFluent(4, 0.3);
    public static final Interpolator CAR_OUT_WEAK = outCar(2);
    public static final Interpolator CAR_IN_WEAK = inCar(2);

    // endregion

    // region Durations (milliseconds, from PCL sources)

    /// Default PCL animation duration: `AaX(..., Time := 400)`.
    public static final Duration DEFAULT = Duration.millis(400);
    /// Page switch total: 110ms hide + 350ms show (`PageChangeAnim`).
    public static final Duration PAGE_SWITCH = Duration.millis(460);
    /// Card entrance single step (`MyPageRight.TriggerShowAnimation`).
    public static final Duration CARD_FADE = Duration.millis(100);
    public static final Duration CARD_SLIDE = Duration.millis(250);
    public static final Duration CARD_BACK = Duration.millis(350);
    /// Stagger between cards on enter / exit.
    public static final int ENTER_STAGGER = 25;
    public static final int EXIT_STAGGER = 15;
    /// `MyHint.AniDispose`: scale -0.08 in 200ms, fade 200ms, collapse after 100ms.
    public static final Duration HINT_DISPOSE = Duration.millis(200);
    /// `MyMsgText`: rotate -4deg + Y40 -> 0, 120ms fade @60ms, 300ms ease.
    public static final int DIALOG_FADE_DELAY = 60;
    public static final int DIALOG_FADE = 120;
    public static final int DIALOG_SETTLE = 300;
    /// `AaTextAppear`: 70ms per character.
    public static final int TEXT_APPEAR_PER_CHAR = 70;

    // endregion

    // region Style class constants

    public static final String TOP_BAR = "hpcl-topbar";
    public static final String NAV_ITEM = "hpcl-nav-item";
    public static final String NAV_ITEM_ACTIVE = "hpcl-nav-item-active";
    public static final String SIDEBAR = "hpcl-sidebar";
    public static final String CARD = "hpcl-card";
    public static final String BRAND = "hpcl-brand";
    public static final String BRAND_TITLE = "hpcl-brand-title";
    public static final String BRAND_SUBTITLE = "hpcl-brand-subtitle";
    public static final String CARD_TITLE = "hpcl-card-title";
    public static final String BADGE = "hpcl-badge";
    public static final String HOME = "hpcl-home";
    public static final String HOME_TITLE = "hpcl-home-title";
    public static final String HOME_SUBTITLE = "hpcl-home-subtitle";
    public static final String QUICK_ROW = "hpcl-quick-row";
    public static final String QUICK_CARD = "hpcl-quick-card";
    public static final String LAUNCH_BAR = "hpcl-launch-bar";
    public static final String LAUNCH_BUTTON = "hpcl-launch-button";
    public static final String LAUNCH_MENU = "hpcl-launch-menu";
    public static final String LAUNCH_PROGRESS = "hpcl-launch-progress";
    /// The unfinished (light-blue) half of PCL's two-segment launch bar.
    public static final String LAUNCH_PROGRESS_TRACK = "hpcl-launch-progress-track";
    public static final String SECTION_TITLE = "hpcl-section-title";
    public static final String CURRENT_VERSION = "hpcl-current-version";
    public static final String HOME_HINT = "hpcl-home-hint";
    /// PCL `MyHint` (Controls/MyHint.xaml) bar above the home card flow.
    public static final String HINT = "hpcl-hint";
    /// PCL `MyCard` as used by PageLaunchRight (heading + inset body).
    public static final String FLOW_CARD = "hpcl-flow-card";
    /// PCL `MyListItem` row inside a card.
    public static final String CARD_LIST_ITEM = "hpcl-card-list-item";
    public static final String CARD_FLOW = "hpcl-card-flow";
    public static final String LAUNCH_BAR_ROOT = "hpcl-launch-bar-root";

    // endregion

    /// Creates the HPCL brand block shown at the top of the left sidebar.
    public static Node createBrand() {
        VBox box = new VBox(2);
        box.getStyleClass().add(BRAND);

        Label title = new Label(Metadata.NAME);
        title.getStyleClass().add(BRAND_TITLE);
        Label subtitle = new Label("PCL STYLE");
        subtitle.getStyleClass().add(BRAND_SUBTITLE);

        box.getChildren().setAll(title, subtitle);
        return box;
    }

    /// Creates one navigation button with PCL hover/press animation.
    public static JFXButton createNavItem(String title, SVG icon, Runnable action) {
        JFXButton button = new JFXButton();
        button.getStyleClass().add(NAV_ITEM);
        button.setFocusTraversable(false);
        button.setMinHeight(38);

        HBox graphic = new HBox(7);
        graphic.setAlignment(Pos.CENTER_LEFT);
        Node iconNode = icon.createIcon(16);
        iconNode.getStyleClass().add("hpcl-nav-icon");
        Label label = new Label(title);
        label.getStyleClass().add("hpcl-nav-label");
        graphic.getChildren().setAll(iconNode, label);
        button.setGraphic(graphic);
        button.setOnAction(e -> action.run());
        attachButtonHover(button);
        org.jackhuang.hmcl.ui.animation.NavigationPress.install(button, button::fire);
        animateInk(label);
        animateInk(iconNode);
        return button;
    }

    /// PCL `FormMain.PanTitle`: a single 48px blue bar. It stacks three
    /// layers - the logo/window-button base, the centred `PanTitleMain` pills,
    /// and the `PanTitleInner` back arrow + sub-page name.
    public static final class GlobalTopBar extends StackPane {
        private final List<JFXButton> items = new ArrayList<>();
        private int lastActive = -1;
        private final Region travelingFill = new Region();
        private Timeline travel;
        private final HBox navLayer;
        private final HBox innerBox;
        private final HBox logoBox;
        private final Label innerTitle;
        private boolean showingInner;
        private Timeline switchAnim;

        private GlobalTopBar(HBox navLayer, HBox innerBox, HBox logoBox, Label innerTitle) {
            getStyleClass().add(TOP_BAR);
            setMaxWidth(Double.MAX_VALUE);
            setPickOnBounds(false);
            this.navLayer = navLayer;
            travelingFill.setManaged(false);
            travelingFill.setMouseTransparent(true);
            travelingFill.setVisible(false);
            this.innerBox = innerBox;
            this.logoBox = logoBox;
            this.innerTitle = innerTitle;

            // PanTitleSelect is centred on the whole bar (FormMain.xaml uses a
            // 1*/Auto/1* Grid). PanTitleInner lives as the first child of the
            // base HBox instead of a StackPane layer: a pref-sized StackPane
            // child can be laid out with zero width and never paint.
            StackPane.setAlignment(navLayer, Pos.CENTER);
            navLayer.setPickOnBounds(false);
            navLayer.setMaxSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);
            innerBox.setManaged(false);
            innerBox.setVisible(false);
            innerBox.setMouseTransparent(true);
        }

        // Selection, content change and feedback all start in the action handler.
        private void choose(int index, Runnable action) {
            setActive(index);
            action.run();
        }

        // Paint behind the actual buttons. Never translate their hit boxes or labels.
        private void moveHighlight(int index) {
            boolean continuing = travel != null;
            if (continuing) {
                travel.pause();
                travel = null;
            }
            travelingFill.setVisible(false);
            if (lastActive < 0 || index < 0 || showingInner || !AnimationUtils.isAnimationEnabled()) return;
            var source = items.get(lastActive);
            var target = items.get(index);
            if (source.getWidth() <= 0 || target.getWidth() <= 0) return;
            if (!continuing) {
                travelingFill.setBackground(source.getBackground());
                travelingFill.setTranslateX(navLayer.getLayoutX() + source.getLayoutX());
                travelingFill.setOpacity(0.52);
            }
            travelingFill.resizeRelocate(0, navLayer.getLayoutY() + target.getLayoutY(),
                    target.getWidth(), target.getHeight());
            travelingFill.setVisible(true);
            travel = new Timeline(
                    new KeyFrame(Duration.millis(85), new KeyValue(travelingFill.opacityProperty(), 0.34)),
                    new KeyFrame(Duration.millis(180),
                            new KeyValue(travelingFill.translateXProperty(), navLayer.getLayoutX() + target.getLayoutX(), OUT_MIDDLE),
                            new KeyValue(travelingFill.opacityProperty(), 0, OUT_WEAK)));
            travel.setOnFinished(e -> {
                travelingFill.setVisible(false);
                travel = null;
            });
            travel.play();
        }

        public void setActive(int index) {
            if (index == lastActive) return;
            moveHighlight(index);
            if (lastActive >= 0) setNavActive(items.get(lastActive), false);
            if (index >= 0) setNavActive(items.get(index), true);
            lastActive = index;
        }

        private void stopSwitch() {
            if (switchAnim != null) {
                switchAnim.pause();
                switchAnim = null;
            }
        }

        /// Cross-fade the two title layers without sliding the entire row of navigation items.
        public void showInner(String title) {
            String name = title == null ? "" : title;
            if (showingInner) {
                // PCL `AaTextAppear`: 70ms per character on a title change.
                PCLTheme.playTextAppear(innerTitle, name);
                return;
            }
            showingInner = true;
            PCLTheme.playTextAppear(innerTitle, name);
            stopSwitch();
            // PCL collapses PanTitleMain (including ShapeTitleLogo) on
            // sub-pages, and shows PanTitleInner at the far left instead.
            logoBox.setVisible(false);
            logoBox.setManaged(false);
            if (!innerBox.isVisible()) innerBox.setOpacity(0);
            innerBox.setVisible(true);
            innerBox.setManaged(true);
            innerBox.setMouseTransparent(false);
            navLayer.setMouseTransparent(true);
            if (!AnimationUtils.isAnimationEnabled()) {
                navLayer.setOpacity(0);
                navLayer.setTranslateX(0);
                innerBox.setOpacity(1);
                innerBox.setTranslateX(0);
                return;
            }
            switchAnim = new Timeline(new KeyFrame(Duration.millis(165),
                    new KeyValue(navLayer.opacityProperty(), 0, OUT_WEAK),
                    new KeyValue(innerBox.opacityProperty(), 1, OUT_WEAK),
                    new KeyValue(innerBox.translateXProperty(), 0, OUT_WEAK)));
            switchAnim.setOnFinished(e -> {
                innerBox.setOpacity(1);
                innerBox.setTranslateX(0);
                navLayer.setOpacity(0);
                navLayer.setTranslateX(0);
            });
            switchAnim.play();
        }

        /// Restore the main navigation without moving the row.
        public void showMain() {
            if (!showingInner) return;
            showingInner = false;
            stopSwitch();
            innerBox.setVisible(false);
            innerBox.setManaged(false);
            logoBox.setVisible(true);
            logoBox.setManaged(true);
            innerBox.setMouseTransparent(true);
            navLayer.setMouseTransparent(false);
            if (!AnimationUtils.isAnimationEnabled()) {
                innerBox.setOpacity(0);
                innerBox.setTranslateX(0);
                navLayer.setOpacity(1);
                navLayer.setTranslateX(0);
                return;
            }
            innerBox.setOpacity(0);
            innerBox.setTranslateX(0);
            switchAnim = new Timeline(new KeyFrame(Duration.millis(150),
                    new KeyValue(navLayer.opacityProperty(), 1, OUT_WEAK)));
            switchAnim.setOnFinished(e -> {
                navLayer.setOpacity(1);
                navLayer.setTranslateX(0);
            });
            switchAnim.play();
        }
    }

    /// PCL `LabTitleLogo` (FormMain.xaml): the launcher name as plain white
    /// bold text at the left of `PanTitle`. PCL writes "PCL" with no logo mark,
    /// so HPCL mirrors that with a bare text wordmark.
    private static HBox createTitleLogo() {
        HBox box = new HBox();
        box.getStyleClass().add("hpcl-title-logo");
        box.setAlignment(Pos.CENTER_LEFT);

        Label text = new Label("HPCL");
        text.getStyleClass().add("hpcl-title-logo-text");
        box.getChildren().setAll(text);
        return box;
    }

    /// Creates PCL's single blue title bar. `base` holds the logo and the two
    /// white `MyIconButton` window buttons; `navLayer` is the centred
    /// PanTitleSelect; `innerBox` is PanTitleInner.
    ///
    /// PCL2 `FormMain.xaml` PanTitleSelect carries FIVE entries:
    /// BtnTitleSelect0 启动 / 1 下载 / 2 联机 / 3 设置 / 4 更多.
    /// `更多` is a real top-level page (`PageType.Other` -> PageOtherLeft),
    /// not a popup menu, so the caller passes a plain navigation Runnable.
    public static GlobalTopBar createGlobalTopBar(Runnable launch, Runnable download,
                                                  Runnable link, Runnable settings,
                                                  Runnable more,
                                                  Runnable back, Runnable minimize,
                                                  Runnable close) {
        // PanTitleInner: back arrow + sub-page name. It is the FIRST child of
        // the base HBox, so it can never be laid out with zero width.
        HBox innerBox = new HBox(10);
        innerBox.getStyleClass().add("hpcl-topbar-inner");
        innerBox.setAlignment(Pos.CENTER_LEFT);
        JFXButton backButton = createWindowButton(SVG.ARROW_BACK, back);
        Label innerTitle = new Label();
        innerTitle.getStyleClass().add("hpcl-title-inner-label");
        innerBox.getChildren().setAll(backButton, innerTitle);

        HBox logoBox = createTitleLogo();
        HBox base = new HBox();
        base.getStyleClass().add("hpcl-topbar-base");
        base.setAlignment(Pos.CENTER_LEFT);
        base.setMaxWidth(Double.MAX_VALUE);
        Region middle = new Region();
        HBox.setHgrow(middle, Priority.ALWAYS);
        base.getChildren().setAll(innerBox, logoBox, middle,
                createWindowButtons(minimize, close));
        StackPane.setAlignment(base, Pos.CENTER);

        // PCL `MyRadioButton Margin="5,0"` gives a 10px gap between pills.
        HBox navLayer = new HBox(10);
        navLayer.getStyleClass().add("hpcl-topbar-nav");
        navLayer.setAlignment(Pos.CENTER);
        // PCL2 FormMain.xaml declares BtnTitleSelect0 Text="启动" (two
        // characters, like 下载 / 联机 / 设置 / 更多). Using the HMCL
        // "version.launch" string produced a four-character pill that is
        // noticeably wider than the other four.
        JFXButton launchItem = createNavItem(i18n("hpcl.nav.launch"), SVG.ROCKET_LAUNCH, launch);
        JFXButton downloadItem = createNavItem(i18n("download"), SVG.DOWNLOAD, download);
        JFXButton linkItem = createNavItem(i18n("hpcl.nav.link"), SVG.LINK, link);
        JFXButton settingsItem = createNavItem(i18n("settings"), SVG.SETTINGS, settings);
        JFXButton moreItem = createNavItem(i18n("hpcl.nav.more"), SVG.MORE_GRID, more);
        navLayer.getChildren().setAll(launchItem, downloadItem, linkItem, settingsItem, moreItem);

        // PCL `FormMain.xaml`: <MyImage x:Name="ImgTitle" Stretch="UniformToFill"/>
        // sits between PanTitle's gradient and the pills. The theme strips are
        // near-transparent 1200x80 overlays that add a faint texture to the
        // solid blue title bar. Layer one behind the base HBox.
        Region titleTexture = new Region();
        titleTexture.getStyleClass().add("hpcl-topbar-texture");
        titleTexture.setMouseTransparent(true);
        titleTexture.setMaxSize(Double.MAX_VALUE, Double.MAX_VALUE);
        StackPane.setAlignment(titleTexture, Pos.CENTER);

        GlobalTopBar bar = new GlobalTopBar(navLayer, innerBox, logoBox, innerTitle);
        bar.items.addAll(List.of(launchItem, downloadItem, linkItem, settingsItem, moreItem));
        List<Runnable> actions = List.of(launch, download, link, settings, more);
        for (int i = 0; i < actions.size(); i++) {
            int index = i;
            bar.items.get(i).setOnAction(e -> bar.choose(index, actions.get(index)));
        }
        bar.getChildren().setAll(titleTexture, base, bar.travelingFill, navLayer);
        bar.setActive(0);
        return bar;
    }

    /// PCL `MyRadioButton` used as a login-type chip (`ColorType="Highlight"`):
    /// the selected chip is a solid blue pill with white ink, the other is a
    /// white pill with blue ink and a blue outline.
    public static HBox createTypeBadge(String text, String svgPath, boolean active, Runnable action) {
        HBox badge = new HBox(6);
        badge.getStyleClass().addAll("hpcl-type-badge",
                active ? "hpcl-type-badge-active" : "hpcl-type-badge-idle");
        badge.setAlignment(Pos.CENTER);

        if (svgPath != null && !svgPath.isEmpty()) {
            javafx.scene.shape.SVGPath icon = new javafx.scene.shape.SVGPath();
            icon.setContent(svgPath);
            icon.getStyleClass().add("hpcl-type-badge-icon");
            javafx.geometry.Bounds b = icon.getLayoutBounds();
            double s = 13.0 / Math.max(1, b.getHeight());
            icon.setScaleX(s);
            icon.setScaleY(s);
            badge.getChildren().add(icon);
        }

        Label label = new Label(text);
        label.getStyleClass().add("hpcl-type-badge-text");
        badge.getChildren().add(label);
        animateInk(badge);

        if (action != null) {
            badge.setCursor(javafx.scene.Cursor.HAND);
            attachButtonHover(badge);
            badge.setOnMouseClicked(e -> action.run());
        }
        return badge;
    }

    /// PCL `RadioLoginType_Change`: refresh the selected login-type chip as
    /// soon as the active account changes, instead of only at startup.
    public static void setTypeBadgeActive(HBox badge, boolean active) {
        if (badge.getStyleClass().contains(active ? "hpcl-type-badge-active" : "hpcl-type-badge-idle")) return;
        badge.getStyleClass().removeAll("hpcl-type-badge-active", "hpcl-type-badge-idle");
        badge.getStyleClass().add(active ? "hpcl-type-badge-active" : "hpcl-type-badge-idle");
    }

    /// PCL `PageLaunchLeft` footer links ("» 购买正版", "» 前往官网"): a muted
    /// chevron followed by 12px grey text.
    public static HBox createSidedLink(String text, Runnable action) {
        HBox box = new HBox(4);
        box.getStyleClass().add("hpcl-sided-link");
        box.setAlignment(Pos.CENTER);
        Label chevron = new Label("»");
        chevron.getStyleClass().add("hpcl-sided-link-chevron");
        Label label = new Label(text);
        label.getStyleClass().add("hpcl-sided-link-text");
        box.getChildren().setAll(chevron, label);
        if (action != null) {
            box.setCursor(javafx.scene.Cursor.HAND);
            box.setOnMouseClicked(e -> action.run());
        }
        return box;
    }

    /// PCL `FormMain.xaml`: BtnTitleMin (Margin 0,0,44,0) and BtnTitleClose
    /// (Margin 0,0,12,0) are 28x28 MyIconButton with Theme="White".
    private static HBox createWindowButtons(Runnable minimize, Runnable close) {
        HBox box = new HBox(4);
        box.getStyleClass().add("hpcl-window-buttons");
        box.setAlignment(Pos.CENTER_RIGHT);
        box.getChildren().setAll(
                createWindowButton(SVG.MINIMIZE_CENTER, minimize),
                createWindowButton(SVG.CLOSE, close));
        return box;
    }

    private static JFXButton createWindowButton(SVG icon, Runnable action) {
        JFXButton button = new JFXButton();
        button.getStyleClass().add("hpcl-window-button");
        button.setFocusTraversable(false);
        Node graphic = icon.createIcon(14);
        graphic.getStyleClass().add("hpcl-window-icon");
        button.setGraphic(graphic);
        button.setOnAction(e -> action.run());
        return button;
    }

    /// Marks a navigation item as active (PCL uses a white translucent pill).
    public static void setNavActive(Node item, boolean active) {
        if (active) {
            if (!item.getStyleClass().contains(NAV_ITEM_ACTIVE)) {
                item.getStyleClass().add(NAV_ITEM_ACTIVE);
            }
        } else {
            item.getStyleClass().remove(NAV_ITEM_ACTIVE);
        }
    }

    /// Creates a PCL card (`MyCard.vb`): white 245/255 surface, 5px radius,
    /// 3px idle shadow at 0.07 opacity. The 15/12 padding matches PCL's
    /// `MainTextBlock.Margin = (15, 12, 0, 0)` for the card heading.
    public static VBox createCard(Node... children) {
        VBox card = new VBox(8);
        card.getStyleClass().add(CARD);
        card.setPadding(new Insets(12, 15, 14, 15));
        card.getChildren().setAll(children);
        return card;
    }

    /// Creates the regular 13px card heading used by PCL's `MyCard`.
    public static Label createCardTitle(String text) {
        Label label = new Label(text);
        label.getStyleClass().add(CARD_TITLE);
        animateInk(label);
        return label;
    }

    /// Creates a small rounded version badge.
    public static Label createBadge(String text) {
        Label label = new Label(text);
        label.getStyleClass().add(BADGE);
        return label;
    }

    /// PCL `PanTypeOne` (PageLaunchLeft.xaml): a translucent capsule of height
    /// 27 / radius 13 with a blue icon and blue 14px text showing the login type.
    public static HBox createLoginBadge(SVG icon, String text) {
        HBox badge = new HBox(8);
        badge.getStyleClass().add("hpcl-login-badge");
        badge.setAlignment(Pos.CENTER);
        Node iconNode = icon.createIcon(14);
        iconNode.getStyleClass().add("hpcl-login-badge-icon");
        Label label = new Label(text);
        label.getStyleClass().add("hpcl-login-badge-text");
        badge.getChildren().setAll(iconNode, label);
        return badge;
    }

    /// PCL `MyHint` (Controls/MyHint.xaml): blue 3px left border, radius 2,
    /// 12/9 padding. Sits above the card flow on the launch page.
    public static HBox createHint(String text) {
        return createHint(text, null);
    }

    /// PCL `MyHint CanClose="True"` (PageLaunchRight.xaml PanHint): a small
    /// white ✕ at the right edge dismisses the capsule. `onClose` is called
    /// after the node is hidden so callers can persist the dismissal.
    public static HBox createHint(String text, Runnable onClose) {
        HBox hint = new HBox();
        hint.getStyleClass().add(HINT);
        hint.setAlignment(Pos.CENTER_LEFT);
        hint.setMaxWidth(Double.MAX_VALUE);
        Label label = new Label(text);
        label.setWrapText(true);
        // Without an explicit max width the HBox never hands the label the
        // spare width, so the ✕ would sit right after the text instead of at
        // PCL's far-right BtnClose position.
        label.setMaxWidth(Double.MAX_VALUE);
        label.getStyleClass().add("hpcl-hint-text");
        HBox.setHgrow(label, Priority.ALWAYS);
        if (onClose == null) {
            hint.getChildren().setAll(label);
        } else {
            JFXButton close = new JFXButton();
            close.getStyleClass().add("hpcl-hint-close");
            close.setFocusTraversable(false);
            Node x = SVG.CLOSE.createIcon(10);
            x.getStyleClass().add("hpcl-hint-close-icon");
            close.setGraphic(x);
            // PCL `MyHint.BtnClose_Click`: 200ms shrink + fade, then collapse.
            close.setOnAction(e -> playHintDispose(hint, onClose));
            hint.getChildren().setAll(label, close);
        }
        return hint;
    }

    /// PCL `MyCard` as used by `PageLaunchRight.xaml`: white card with a 13px
    /// bold heading at (15,12) and body inset from y=34 (Margin 15,34,15,13).
    public static VBox createFlowCard(String title, Node... content) {
        VBox card = new VBox(4);
        card.getStyleClass().add(FLOW_CARD);
        attachCardHover(card);
        card.setMaxWidth(Double.MAX_VALUE);
        VBox body = new VBox(2);
        body.getStyleClass().add("hpcl-flow-card-body");
        body.getChildren().setAll(content);
        card.getChildren().setAll(createCardTitle(title), body);
        return card;
    }

    /// PCL `MyListItem`: a clickable row with a leading icon, title/subtitle
    /// and a trailing arrow; hover/press feedback follows `MyListItem.vb`.
    public static HBox createCardListItem(SVG icon, String title, String subtitle, Runnable action) {
        HBox row = new HBox(12);
        row.getStyleClass().add(CARD_LIST_ITEM);
        row.setAlignment(Pos.CENTER_LEFT);
        row.setMaxWidth(Double.MAX_VALUE);
        Node iconNode = icon.createIcon(20);
        iconNode.getStyleClass().add("hpcl-list-icon");
        Label titleLabel = new Label(title);
        titleLabel.getStyleClass().add("hpcl-list-title");
        Label subLabel = new Label(subtitle);
        subLabel.getStyleClass().add("hpcl-list-subtitle");
        VBox texts = new VBox(1);
        texts.getChildren().setAll(titleLabel, subLabel);
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        Node arrow = SVG.ARROW_FORWARD.createIcon(16);
        arrow.getStyleClass().add("hpcl-list-arrow");
        row.getChildren().setAll(iconNode, texts, spacer, arrow);
        row.setOnMouseClicked(e -> action.run());
        attachListItemFeedback(row);
        attachListItemArrowReveal(row, arrow);
        return row;
    }

    /// PCL2 `MyListItem.xaml.vb:573-596` floats the right-side ButtonStack in
    /// on hover with `AaOpacity(..., Time*0.7, Time*0.3)` = 84ms after a 36ms
    /// delay (Time=120), and out with `AaOpacity(..., Time*0.4)` = 72ms
    /// (Time=180). HPCL has no ButtonStack; the trailing chevron plays that
    /// role. Using opacity/translate only (never `setBackground`) keeps the
    /// CSS-driven hover colours and dark-mode theme intact.
    public static void attachListItemArrowReveal(Node item, Node arrow) {
        arrow.setOpacity(0.45);
        arrow.setTranslateX(-2);
        item.hoverProperty().addListener((o, old, over) -> {
            fade(arrow, over ? 1 : 0.45, 120, null);
            move(arrow, arrow.translateXProperty(), over ? 0 : -2, 120);
        });
    }

    private static void move(Node node, javafx.beans.property.DoubleProperty offset, double target, int millis) {
        if (node.getProperties().remove("hpcl.move") instanceof Animation old) old.pause();
        if (offset.get() == target || node.getScene() == null || !AnimationUtils.isAnimationEnabled()) {
            offset.set(target);
            return;
        }
        Timeline motion = new Timeline(new KeyFrame(Duration.millis(millis),
                new KeyValue(offset, target, Interpolator.EASE_OUT)));
        node.getProperties().put("hpcl.move", motion);
        motion.setOnFinished(e -> node.getProperties().remove("hpcl.move", motion));
        motion.play();
    }

    private static void fade(Node node, double target, int millis, Runnable done) {
        double start = node.getOpacity();
        if (node.getProperties().remove("hpcl.fade") instanceof Animation previous) previous.pause();
        node.setOpacity(start);
        if (!AnimationUtils.isAnimationEnabled() || node.getScene() == null || start == target) {
            node.setOpacity(target);
            if (done != null) done.run();
            return;
        }
        Timeline anim = new Timeline(new KeyFrame(Duration.millis(millis),
                new KeyValue(node.opacityProperty(), target, OUT_WEAK)));
        node.getProperties().put("hpcl.fade", anim);
        anim.setOnFinished(e -> {
            if (!node.getProperties().remove("hpcl.fade", anim)) return;
            if (done != null) done.run();
        });
        anim.play();
    }

    public static void playEntrance(List<? extends Node> nodes) {
        int index = 0;
        for (Node node : nodes) {
            if (node.getScene() == null || !AnimationUtils.isAnimationEnabled()) continue;
            int stagger = Math.min(index++, 5) * 14;
            if (!node.opacityProperty().isBound() && !node.getProperties().containsKey("hpcl.fade")) {
                if (node.getOpacity() == 1) node.setOpacity(0.48);
                fade(node, 1, 120 + stagger, null);
            }
            if (!node.translateYProperty().isBound() && node.getTranslateY() == 0) {
                node.setTranslateY(-10);
                move(node, node.translateYProperty(), 0, 195 + stagger);
            }
        }
    }

    /// Convenience overload of [PCLTheme#playEntrance].
    public static void playEntrance(Node... nodes) {
        playEntrance(Arrays.asList(nodes));
    }

    /// PCL `AniDispose(Card, True, ...)` (PageSpeedLeft.TaskRefresh): a task
    /// card that finished or was cancelled fades, slides right and collapses
    /// before PanMain drops it.
    public static void playCardDispose(Node card, Runnable onFinished) {
        if (!AnimationUtils.isAnimationEnabled()) {
            onFinished.run();
            return;
        }
        if (card.getProperties().remove("hpcl.fade") instanceof Animation previous) previous.pause();
        Timeline out = new Timeline(
                new KeyFrame(Duration.millis(200),
                        new KeyValue(card.opacityProperty(), 0, IN_WEAK),
                        new KeyValue(card.translateXProperty(), 18, IN_WEAK),
                        new KeyValue(card.scaleYProperty(), 0.86, IN_WEAK)));
        out.setOnFinished(e -> onFinished.run());
        out.play();
    }

    /// PCL `MyExtraButton.Ribble`: a soft ring expands out of the download
    /// ball and fades away. Fired once when a new task joins the queue.
    public static void playRibble(StackPane host, double radius) {
        if (host == null || !AnimationUtils.isAnimationEnabled()) return;
        // PCL2 `MyExtraButton.Ribble`: a Border starts at scale 1 and grows
        // by +13 over 1000 ms with InoutFluent(Strong, 0.3), fading linearly
        // the whole time. The previous HPCL version used a 0.2 -> 2.2 Circle
        // with OUT_STRONG, which was both too small and the wrong curve.
        // A smaller base radius keeps the 14x expansion inside the ball.
        Circle ring = new Circle(radius * 0.32);
        ring.getStyleClass().add("hpcl-ribble");
        ring.setOpacity(0.5);
        ring.setMouseTransparent(true);
        ring.setScaleX(1);
        ring.setScaleY(1);
        host.getChildren().add(0, ring);
        Timeline ripple = new Timeline(
                new KeyFrame(Duration.ZERO,
                        new KeyValue(ring.scaleXProperty(), 1),
                        new KeyValue(ring.scaleYProperty(), 1),
                        new KeyValue(ring.opacityProperty(), 0.5)),
                new KeyFrame(Duration.millis(1000),
                        new KeyValue(ring.scaleXProperty(), 14, RIBBLE_EASE),
                        new KeyValue(ring.scaleYProperty(), 14, RIBBLE_EASE),
                        new KeyValue(ring.opacityProperty(), 0, Interpolator.LINEAR)));
        ripple.setOnFinished(e -> host.getChildren().remove(ring));
        ripple.play();
    }

    /// Plays PCL's staggered card exit: 70ms fade and -6px slide, 15ms stagger.
    public static void playExit(List<? extends Node> nodes) {
        for (Node node : nodes) fade(node, 0, 80, null);
    }

    /// Creates PCL's two-segment launch-progress bar (`PageLaunchLeft.xaml`,
    /// `ProgressLaunchingFinished` / `ProgressLaunchingUnfinished`):
    /// a 4px light-blue unfinished track plus a blue finished segment that
    /// grows from the left. The finished segment uses PCL's horizontal
    /// `ColorObject4 -> ColorObject3` gradient (see hpcl.css).
    public static Region createLaunchProgress() {
        StackPane root = new StackPane();
        root.setAlignment(Pos.CENTER_LEFT);
        root.setPrefHeight(4);
        root.setMaxHeight(4);
        root.setMaxWidth(Double.MAX_VALUE);
        root.setMouseTransparent(true);
        root.setVisible(false);

        Region track = new Region();
        track.getStyleClass().add(LAUNCH_PROGRESS_TRACK);
        track.setMaxHeight(4);
        track.setMaxWidth(Double.MAX_VALUE);

        Region finished = new Region();
        finished.getStyleClass().add(LAUNCH_PROGRESS);
        finished.setMaxHeight(4);
        finished.setMaxWidth(Double.MAX_VALUE);
        // Anchor the horizontal scale at the left edge so the segment grows
        // from left to right instead of from the centre.
        Scale scale = new Scale(1, 1, 0, 0);
        scale.setX(0);
        finished.getTransforms().add(scale);

        root.getChildren().setAll(track, finished);
        root.getProperties().put("hpcl.launch.scale", scale);
        return root;
    }

    /// PCL `PanLaunching`: while the game boots, the button dims slightly and
    /// a light bar sweeps across it. Returns the running animation so the
    /// caller can stop it when the launcher navigates away.
    public static Animation playLaunchStart(Node button, Region progress, Label mainLabel,
                                            Label subLabel, String startingText) {
        progress.setVisible(true);
        String previousMain = mainLabel.getText();
        String previousSub = subLabel == null ? null : subLabel.getText();
        mainLabel.setText(startingText);
        if (subLabel != null) subLabel.setText("");

        Object scaleObj = progress.getProperties().get("hpcl.launch.scale");
        if (!(scaleObj instanceof Scale scale)) return null;

        if (!AnimationUtils.isAnimationEnabled()) {
            scale.setX(1);
            return null;
        }

        // A previous launch attempt may still own an INDEFINITE sweep. Stop it
        // before creating a new one, otherwise the old Timeline keeps writing
        // to scale.x forever (and leaks one Timeline per launch click).
        Object previous = button.getProperties().get("hpcl.launch.animation");
        if (previous instanceof Animation old) {
            old.stop();
            button.getProperties().remove("hpcl.launch.animation");
        }
        if (button.getProperties().remove("hpcl.fade") instanceof Animation pending) pending.pause();
        scale.setX(0);
        Timeline sweep = new Timeline(
                new KeyFrame(Duration.millis(0),
                        new KeyValue(scale.xProperty(), 0, OUT_MIDDLE),
                        new KeyValue(button.opacityProperty(), 0.88, OUT_WEAK)),
                new KeyFrame(Duration.millis(700),
                        new KeyValue(scale.xProperty(), 1, OUT_MIDDLE),
                        new KeyValue(button.opacityProperty(), 1, OUT_WEAK))
        );
        sweep.setCycleCount(Animation.INDEFINITE);
        sweep.setAutoReverse(true);
        sweep.play();
        button.getProperties().put("hpcl.launch.animation", sweep);
        button.getProperties().put("hpcl.launch.main", previousMain);
        button.getProperties().put("hpcl.launch.sub", previousSub);
        return sweep;
    }

    /// Restores the launch button after a launch attempt (PCL PanLaunching hides).
    public static void stopLaunchStart(Node button, Region progress, Label mainLabel, Label subLabel) {
        Object animation = button.getProperties().remove("hpcl.launch.animation");
        if (animation instanceof Animation a) a.stop();
        Object scaleObj = progress.getProperties().get("hpcl.launch.scale");
        if (scaleObj instanceof Scale s) s.setX(0);
        progress.setVisible(false);
        button.setOpacity(1);
        Object main = button.getProperties().get("hpcl.launch.main");
        Object sub = button.getProperties().get("hpcl.launch.sub");
        if (main instanceof String s) mainLabel.setText(s);
        if (subLabel != null && sub instanceof String s) subLabel.setText(s);
    }

    // CSS handles hover and ripples. Keep hit targets and text bounds constant.
    public static void attachListItemFeedback(Node item) {
        attachButtonHover(item);
    }

    // Only interpolate the existing CSS fill. Preserve radii, insets and the
    // style origin, so changing themes or clearing a pseudo-class still works.
    public static void animateSelectionFill(Region item) {
        if (item.getProperties().putIfAbsent("hpcl.fill.watch", true) != null) return;
        item.backgroundProperty().addListener(new javafx.beans.value.ChangeListener<Background>() {
            private boolean writing;
            private Animation motion;

            private Color color(Background bg) {
                if (bg == null || (bg.getFills().isEmpty() && bg.getImages().isEmpty())) return Color.TRANSPARENT;
                if (bg.getFills().size() == 1 && bg.getImages().isEmpty()
                        && bg.getFills().get(0).getFill() instanceof Color c) return c;
                return null;
            }

            @Override
            public void changed(javafx.beans.value.ObservableValue<? extends Background> property,
                                Background before, Background after) {
                if (writing || item.backgroundProperty().isBound()) return;
                if (motion != null) {
                    motion.pause();
                    motion = null;
                }
                if (item.getScene() == null || item.getWidth() <= 0 || !AnimationUtils.isAnimationEnabled()) return;
                Color a = color(before);
                Color b = color(after);
                if (a == null || b == null || a.equals(b) || (a.getOpacity() == 0 && b.getOpacity() == 0)) return;
                BackgroundFill shape = (after == null || after.getFills().isEmpty() ? before : after).getFills().get(0);
                Color from = a.getOpacity() == 0 ? b.deriveColor(0, 1, 1, 0) : a;
                Color to = b.getOpacity() == 0 ? a.deriveColor(0, 1, 1, 0) : b;
                @SuppressWarnings("unchecked")
                var style = (javafx.css.StyleableProperty<Background>) item.backgroundProperty();
                var origin = style.getStyleOrigin();
                motion = new javafx.animation.Transition() {
                    {
                        setCycleDuration(Duration.millis(160));
                        setInterpolator(Interpolator.EASE_BOTH);
                    }

                    @Override protected void interpolate(double fraction) {
                        if (motion != this || item.backgroundProperty().isBound()) return;
                        writing = true;
                        try {
                            style.applyStyle(origin, fraction >= 1 ? after : new Background(
                                    new BackgroundFill(from.interpolate(to, fraction), shape.getRadii(), shape.getInsets())));
                        } finally {
                            writing = false;
                        }
                    }
                };
                motion.setOnFinished(e -> motion = null);
                writing = true;
                try {
                    style.applyStyle(origin, before);
                } finally {
                    writing = false;
                }
                motion.play();
            }
        });
    }

    /// Fade CSS text and glyph colours at the same time as their selection background.
    public static void animateInk(Node node) {
        if (node instanceof Label label) watchInk(label, label.textFillProperty());
        else if (node instanceof javafx.scene.shape.SVGPath icon) watchInk(icon, icon.fillProperty());
        else if (node instanceof Parent group) group.getChildrenUnmodifiable().forEach(PCLTheme::animateInk);
    }

    private static void watchInk(Node node, javafx.beans.property.ObjectProperty<javafx.scene.paint.Paint> property) {
        if (node.getProperties().putIfAbsent("hpcl.ink.watch", true) != null
                || !(property instanceof javafx.css.StyleableProperty<?>)) return;
        @SuppressWarnings("unchecked")
        var style = (javafx.css.StyleableProperty<javafx.scene.paint.Paint>) property;
        property.addListener(new javafx.beans.value.ChangeListener<javafx.scene.paint.Paint>() {
            private Animation motion;
            private boolean writing;

            @Override public void changed(javafx.beans.value.ObservableValue<? extends javafx.scene.paint.Paint> obs,
                                          javafx.scene.paint.Paint old, javafx.scene.paint.Paint current) {
                if (writing || property.isBound()) return;
                if (motion != null) {
                    motion.pause();
                    motion = null;
                }
                if (!(old instanceof Color from) || !(current instanceof Color to) || node.getScene() == null
                        || node.getLayoutBounds().getWidth() <= 0 || !AnimationUtils.isAnimationEnabled()) return;
                var origin = style.getStyleOrigin();
                motion = new javafx.animation.Transition() {
                    {
                        setCycleDuration(Duration.millis(135));
                        setInterpolator(Interpolator.EASE_BOTH);
                    }

                    @Override protected void interpolate(double fraction) {
                        if (motion != this || property.isBound()) return;
                        writing = true;
                        try { style.applyStyle(origin, from.interpolate(to, fraction)); }
                        finally { writing = false; }
                    }
                };
                motion.setOnFinished(e -> motion = null);
                writing = true;
                try { style.applyStyle(origin, from); }
                finally { writing = false; }
                motion.play();
            }
        });
    }

    private static void pressScale(Node node, boolean pressed) {
        if (node == null || !AnimationUtils.isAnimationEnabled() || node.getScene() == null
                || node.scaleXProperty().isBound() || node.scaleYProperty().isBound()) return;
        if (node.getProperties().remove("hpcl.press.motion") instanceof Animation old) old.pause();
        double scale = pressed ? 0.975 : 1;
        var feedback = new Timeline(new KeyFrame(Duration.millis(pressed ? 90 : 165),
                new KeyValue(node.scaleXProperty(), scale, OUT_MIDDLE),
                new KeyValue(node.scaleYProperty(), scale, OUT_MIDDLE)));
        node.getProperties().put("hpcl.press.motion", feedback);
        feedback.setOnFinished(e -> node.getProperties().remove("hpcl.press.motion", feedback));
        feedback.play();
    }

    public static void attachButtonHover(Node node) {
        if (node == null || node.getProperties().putIfAbsent("hpcl.press", true) != null) return;
        if (node instanceof Region item && (node.getStyleClass().contains(NAV_ITEM)
                || node.getStyleClass().contains("hpcl-type-badge")
                || node.getStyleClass().contains("hpcl-hub-nav-item")
                || node.getStyleClass().contains("navigation-drawer-item"))) {
            animateSelectionFill(item);
        }
        Runnable update = () -> {
            if (!node.opacityProperty().isBound() && !node.getProperties().containsKey("hpcl.launch.animation"))
                fade(node, node.isPressed() ? 0.82 : node.isHover() ? 0.96 : 1, node.isPressed() ? 85 : 120, null);
        };
        node.hoverProperty().addListener(o -> update.run());
        node.pressedProperty().addListener(o -> {
            update.run();
            if (node instanceof JFXButton button && node.getStyleClass().contains(NAV_ITEM))
                pressScale(button.getGraphic(), node.isPressed());
            else if (!node.getStyleClass().contains("navigation-drawer-item")) pressScale(node, node.isPressed());
        });
    }

    /// Cards and hints move as a unit. Never walk individual glyphs or control skins.
    private static void collectAnimControls(Node node, List<Node> out, int depth, boolean skipSidebar) {
        if (node == null || !node.isVisible() || out.size() >= 14 || depth > 7) return;
        if (node instanceof javafx.scene.control.Control && !(node instanceof javafx.scene.control.ScrollPane)) return;
        if (node instanceof org.jackhuang.hmcl.ui.animation.TransitionPane pane) {
            collectAnimControls(pane.getCurrentNode(), out, depth + 1, skipSidebar);
            return;
        }
        // The 300px left pane has its own PCL `MyPageLeft` animation
        // (horizontal slide + 0.96 scale); never double-animate it.
        if (skipSidebar && (hasStyle(node, "hpcl-sidebar") || hasStyle(node, "hpcl-hub-sidebar")
                || hasStyle(node, "hpcl-page-left"))) return;
        boolean card = hasStyle(node, "hpcl-flow-card") || hasStyle(node, "hpcl-card")
                || hasStyle(node, "hpcl-login-badge") || hasStyle(node, "hint")
                || hasStyle(node, "hpcl-hint") || hasStyle(node, "notice-pane");
        if (card) {
            out.add(node);
            return;
        }
        if (node instanceof javafx.scene.control.ScrollPane scroll) {
            collectAnimControls(scroll.getContent(), out, depth + 1, skipSidebar);
            return;
        }
        if (node instanceof Parent parent) {
            for (Node child : parent.getChildrenUnmodifiable()) {
                collectAnimControls(child, out, depth + 1, skipSidebar);
            }
        }
    }

    private static boolean hasStyle(Node node, String style) {
        return node.getStyleClass().contains(style);
    }

    /// Stagger visible card groups only, without walking virtualized control skins.
    public static void playPageEnter(Node page) {
        if (page == null || !AnimationUtils.isAnimationEnabled()) return;
        List<Node> blocks = new ArrayList<>();
        collectAnimControls(page, blocks, 0, true);
        if (!blocks.isEmpty()) playEntrance(blocks);
    }

    /// PCL `MyPageRight.TriggerExitAnimation`: 70ms fade, -6px slide,
    /// 15ms stagger.
    public static void playPageExit(Node page) {
        if (page == null) return;
        List<Node> blocks = new ArrayList<>();
        collectAnimControls(page, blocks, 0, true);
        if (!blocks.isEmpty()) playExit(blocks);
    }

    public static void playSidebarEnter(Node sidebar) {
        if (sidebar == null || !AnimationUtils.isAnimationEnabled()) return;
        if (sidebar.getProperties().containsKey("hpcl.rail")) return;
        sidebar.setTranslateX(-10);
        sidebar.setOpacity(0.62);
        sidebar.setScaleX(0.985);
        sidebar.setScaleY(0.985);
        Timeline rail = new Timeline(
                new KeyFrame(Duration.millis(120), new KeyValue(sidebar.opacityProperty(), 1, OUT_WEAK)),
                new KeyFrame(Duration.millis(210),
                        new KeyValue(sidebar.translateXProperty(), 0, OUT_MIDDLE),
                        new KeyValue(sidebar.scaleXProperty(), 1, OUT_MIDDLE),
                        new KeyValue(sidebar.scaleYProperty(), 1, OUT_MIDDLE)));
        sidebar.getProperties().put("hpcl.rail", rail);
        rail.setOnFinished(e -> sidebar.getProperties().remove("hpcl.rail", rail));
        rail.play();
    }

    public static void playDialogEnter(Node dialog) {
        if (dialog == null) return;
        if (!dialog.getProperties().containsKey("hpcl.fade")) {
            dialog.setOpacity(0.35);
            dialog.setTranslateY(9);
        }
        move(dialog, dialog.translateYProperty(), 0, 175);
        fade(dialog, 1, 175, null);
    }

    public static void playDialogExit(Node dialog, Runnable onFinished) {
        if (dialog == null) onFinished.run();
        else {
            move(dialog, dialog.translateYProperty(), 6, 155);
            fade(dialog, 0, 155, onFinished);
        }
    }

    /// PCL2 `Controls/MyTextButton.vb:28-32`: on a text change, fade the old
    /// text out over 50ms, swap it, then fade back in over 170ms. Distinct
    /// from `AaTextAppear` (per-character reveal used for page headings).
    /// A guard key on the node prevents overlapping swaps from piling up
    /// Timelines when a label is refreshed rapidly.
    public static void playTextSwap(Label label, String text) {
        if (label == null) return;
        Object previous = label.getProperties().remove("hpcl.text.swap");
        if (previous instanceof Timeline running) running.pause();
        if (java.util.Objects.equals(label.getText(), text)) {
            if (previous != null) fade(label, 1, 100, null);
            return;
        }
        if (label.getProperties().remove("hpcl.fade") instanceof Animation old) old.pause();
        if (!AnimationUtils.isAnimationEnabled() || label.getScene() == null) {
            label.setText(text);
            label.setOpacity(1);
            return;
        }
        Timeline swap = new Timeline(
                new KeyFrame(Duration.ZERO,
                        new KeyValue(label.opacityProperty(), label.getOpacity())),
                new KeyFrame(Duration.millis(50), e -> label.setText(text),
                        new KeyValue(label.opacityProperty(), 0)),
                new KeyFrame(Duration.millis(220),
                        new KeyValue(label.opacityProperty(), 1)));
        swap.setOnFinished(e -> {
            label.setOpacity(1);
            label.getProperties().remove("hpcl.text.swap");
        });
        label.getProperties().put("hpcl.text.swap", swap);
        swap.play();
    }

    public static void playTextAppear(Label label, String text) {
        if (label == null || text.equals(label.getText())) return;
        label.setText(text);
        label.setOpacity(0.75);
        fade(label, 1, 95, null);
    }

    public static void attachPCLButtonPress(Node node) {
        attachButtonHover(node);
    }

    /// PCL `MyButton` colour timing constants, exposed for other widgets.
    public static final int BUTTON_COLOR_IN = 100;
    public static final int BUTTON_COLOR_OUT = 200;

    /// PCL `AniDispose(MyHint)`: scale -0.08 (200ms InFluent), fade out
    /// (200ms OutFluent), collapse height (150ms, 100ms delay, OutFluent),
    /// then hide. Used when a closable hint is dismissed.
    public static void playHintDispose(Node hint, Runnable onFinished) {
        if (!AnimationUtils.isAnimationEnabled()) {
            hint.setVisible(false);
            hint.setManaged(false);
            if (onFinished != null) onFinished.run();
            return;
        }
        double startScale = hint.getScaleX();
        Timeline dispose = new Timeline(
                new KeyFrame(Duration.ZERO,
                        new KeyValue(hint.scaleXProperty(), startScale, IN_WEAK),
                        new KeyValue(hint.scaleYProperty(), hint.getScaleY(), IN_WEAK),
                        new KeyValue(hint.opacityProperty(), hint.getOpacity(), OUT_WEAK)),
                new KeyFrame(Duration.millis(200),
                        new KeyValue(hint.scaleXProperty(), startScale - 0.08, IN_WEAK),
                        new KeyValue(hint.scaleYProperty(), startScale - 0.08, IN_WEAK),
                        new KeyValue(hint.opacityProperty(), 0, OUT_WEAK)));
        dispose.setOnFinished(e -> {
            hint.setVisible(false);
            hint.setManaged(false);
            hint.setOpacity(1);
            if (onFinished != null) onFinished.run();
        });
        dispose.play();
    }

    /// Fade the selected marker in place, including interrupted deselection.
    public static void playListItemChecked(Region bar, boolean checked) {
        if (bar == null) return;
        if (checked) bar.setVisible(true);
        if (!bar.scaleYProperty().isBound()) move(bar, bar.scaleYProperty(), checked ? 1 : 0, 155);
        fade(bar, checked ? 1 : 0, 165, () -> bar.setVisible(checked));
    }

    /// For callers changing content in place, clip expansion to the natural size.
    public static void playCardHeight(Region card, double delta, Runnable onFinished) {
        if (card == null) return;
        if (card.getProperties().remove("hpcl.height") instanceof Timeline old) old.pause();
        double from = card.getHeight();
        if (card.getScene() == null || !AnimationUtils.isAnimationEnabled() || Math.abs(delta) < 1) {
            card.setPrefHeight(Region.USE_COMPUTED_SIZE);
            if (onFinished != null) onFinished.run();
            return;
        }
        card.setPrefHeight(from);
        Timeline change = new Timeline(new KeyFrame(Duration.millis(200),
                new KeyValue(card.prefHeightProperty(), Math.max(0, from + delta), Interpolator.EASE_BOTH)));
        card.getProperties().put("hpcl.height", change);
        change.setOnFinished(e -> {
            if (!card.getProperties().remove("hpcl.height", change)) return;
            card.setPrefHeight(Region.USE_COMPUTED_SIZE);
            if (onFinished != null) onFinished.run();
        });
        change.play();
    }

    public static void playStackEnter(javafx.scene.layout.Pane pane) {
        if (pane != null) playEntrance(pane.getChildren());
    }

    public static void attachCardHover(Region card) {
        if (card != null && !card.getStyleClass().contains("hpcl-card-hover")) card.getStyleClass().add("hpcl-card-hover");
    }

    // endregion

    // region Toast cards (PCL ModMain.Hint / FrmMain.PanHint)

    /// Creates the global toast layer. PCL anchors `PanHint` at the bottom
    /// left of the window with `Margin 0,0,0,20` and `IsHitTestVisible=False`.
    public static ToastLayer createToastLayer() {
        return new ToastLayer();
    }

    /// PCL `HintType`: Blue / Green / Red.
    public enum ToastKind { INFO, SUCCESS, ERROR }

    /// PCL `ModMain.HintTick`: a stack of translucent gradient capsules that
    /// slide in from the left with `AniEaseOutElastic(Weak)`, saturate from a
    /// 30% white wash over 250ms, stay for `800 + clamp(len,5,23)*180` ms,
    /// then slide back out. Duplicate hints only extend the timer.
    public static final class ToastLayer extends VBox {
        private ToastLayer() {
            setAlignment(Pos.BOTTOM_LEFT);
            setSpacing(6);
            setPadding(new Insets(0, 0, 20, 0));
            setMouseTransparent(true);
            setPickOnBounds(false);
            setFillWidth(false);
            setMaxHeight(Region.USE_PREF_SIZE);
            getStyleClass().add("hpcl-toast-layer");
        }

        public void show(String text) {
            show(text, ToastKind.INFO);
        }

        public void show(String text, ToastKind kind) {
            if (text == null) return;
            final String normalized = text.replaceAll("\\s+", " ").trim();
            if (normalized.isEmpty()) return;
            if (!Platform.isFxApplicationThread()) {
                Platform.runLater(() -> show(normalized, kind));
                return;
            }
            for (Node node : getChildren()) {
                if (node instanceof ToastCard card && card.content.equals(normalized)) {
                    card.bump(kind);
                    return;
                }
            }
            if (getChildren().size() >= 20) return;
            ToastCard card = new ToastCard(normalized, kind);
            getChildren().add(card);
            card.playEnter();
        }
    }

    private static String toastStyle(ToastKind kind) {
        if (kind == ToastKind.SUCCESS) return "hpcl-toast-success";
        if (kind == ToastKind.ERROR) return "hpcl-toast-error";
        return "hpcl-toast-info";
    }

    private static final class ToastCard extends StackPane {
        final String content;
        final Region wash = new Region();
        PauseTransition hold;
        Timeline enter, exit;
        boolean leaving;

        ToastCard(String text, ToastKind kind) {
            this.content = text;
            getStyleClass().addAll("hpcl-toast-card", toastStyle(kind));
            setAlignment(Pos.CENTER_LEFT);
            setMinHeight(26);
            setPrefHeight(26);
            setMaxHeight(26);
            setMaxWidth(Region.USE_PREF_SIZE);
            setTranslateX(-70);
            wash.getStyleClass().add("hpcl-toast-wash");
            wash.setOpacity(0.7);
            Label label = new Label(text);
            label.getStyleClass().add("hpcl-toast-text");
            label.setPadding(new Insets(5, 8, 5, 33));
            getChildren().setAll(wash, label);
        }

        int holdTime() {
            int len = Math.max(5, Math.min(23, content.length()));
            return 800 + len * 180;
        }

        void playEnter() {
            if (!AnimationUtils.isAnimationEnabled()) {
                setTranslateX(-20);
                setOpacity(1);
                wash.setOpacity(0);
                scheduleHide(holdTime());
                return;
            }
            enter = new Timeline(
                    new KeyFrame(Duration.ZERO,
                            new KeyValue(translateXProperty(), -70, ELASTIC_WEAK),
                            new KeyValue(opacityProperty(), 0, OUT_WEAK)),
                    new KeyFrame(Duration.millis(100),
                            new KeyValue(opacityProperty(), 1, OUT_WEAK)),
                    new KeyFrame(Duration.millis(400),
                            new KeyValue(translateXProperty(), -20, ELASTIC_WEAK))
            );
            enter.play();
            new Timeline(
                    new KeyFrame(Duration.millis(100),
                            new KeyValue(wash.opacityProperty(), 0.7, OUT_WEAK)),
                    new KeyFrame(Duration.millis(350),
                            new KeyValue(wash.opacityProperty(), 0, OUT_WEAK))
            ).play();
            scheduleHide(holdTime());
        }

        void scheduleHide(int delay) {
            if (hold != null) hold.stop();
            hold = new PauseTransition(Duration.millis(delay));
            hold.setOnFinished(e -> playExit());
            hold.play();
        }

        /// Keep repeated hints at exactly the same position.
        void bump(ToastKind kind) {
            String target = toastStyle(kind);
            if (!getStyleClass().contains(target)) {
                getStyleClass().removeIf(s -> s.startsWith("hpcl-toast-")
                        && !s.equals("hpcl-toast-card") && !s.equals(target));
                getStyleClass().add(target);
            }
            if (leaving) return;
            scheduleHide(holdTime());
        }

        void playExit() {
            if (leaving) return;
            leaving = true;
            if (!AnimationUtils.isAnimationEnabled()) {
                removeSelf();
                return;
            }
            if (enter != null) enter.pause();
            exit = new Timeline(
                    new KeyFrame(Duration.millis(150),
                            new KeyValue(opacityProperty(), 0, OUT_WEAK)),
                    new KeyFrame(Duration.millis(200),
                            new KeyValue(translateXProperty(), -70, IN_WEAK))
            );
            exit.setOnFinished(e -> removeSelf());
            exit.play();
        }

        void removeSelf() {
            if (hold != null) hold.stop();
            if (getParent() instanceof VBox box) box.getChildren().remove(this);
        }
    }

    // endregion

    private PCLTheme() {
    }
}
