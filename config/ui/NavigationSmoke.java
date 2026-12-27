// SPDX-License-Identifier: GPL-3.0-or-later
import javafx.application.Platform;
import javafx.scene.control.ButtonBase;
import javafx.scene.control.Label;
import javafx.scene.Node;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.input.PickResult;
import org.jackhuang.hmcl.EntryPoint;
import org.jackhuang.hmcl.ui.Controllers;

import java.util.concurrent.*;

/// Runs against the assembled JAR in an isolated home under Xvfb.
public final class NavigationSmoke {
    private static <T> T fx(Callable<T> fn) throws Exception {
        var task = new FutureTask<>(fn);
        Platform.runLater(task);
        return task.get(8, TimeUnit.SECONDS);
    }

    private static void mouse(Node target, javafx.event.EventType<MouseEvent> type) {
        var point = target.localToScene(target.getLayoutBounds().getWidth() * 0.32,
                target.getLayoutBounds().getHeight() * 0.5);
        target.fireEvent(new MouseEvent(type, point.getX(), point.getY(), point.getX(), point.getY(),
                MouseButton.PRIMARY, 1, false, false, false, false,
                type == MouseEvent.MOUSE_PRESSED, false, false, false, false, true,
                new PickResult(target, point.getX(), point.getY())));
    }

    private static void release(Node target) {
        mouse(target, MouseEvent.MOUSE_RELEASED);
        mouse(target, MouseEvent.MOUSE_CLICKED);
    }

    private static void run() throws Exception {
        for (int n = 0; n < 100; n++) {
            Thread.sleep(100);
            try {
                if (fx(() -> Controllers.getStage() != null && Controllers.getStage().isShowing())) break;
            } catch (IllegalStateException notStarted) {
                // The toolkit hasn't started yet.
            }
        }
        var buttons = fx(() -> {
            var stage = Controllers.getStage();
            var root = stage.getScene().getRoot();
            var label = (Label) root.lookup(".hpcl-nav-label");
            System.out.println("UI window=" + stage.getWidth() + "x" + stage.getHeight()
                    + " nav=" + label.getFont());
            if (Math.abs(stage.getWidth()-900)>1 || Math.abs(stage.getHeight()-550)>1)
                throw new AssertionError("Unexpected initial size");
            return ((javafx.scene.layout.HBox) root.lookup(".hpcl-topbar-nav")).getChildren().stream()
                    .map(ButtonBase.class::cast).toList();
        });
        if (buttons.size()!=5) throw new AssertionError("Missing navigation items");
        String[] names = {"RootPage","DownloadPage","TerracottaPage","LauncherSettingsPage","PCLHubPage"};
        for (int i : new int[]{1,3,4,1,3,4,0}) {
            long handler = fx(() -> {
                long before = System.nanoTime();
                mouse(buttons.get(i), MouseEvent.MOUSE_PRESSED);
                if (!buttons.get(i).getStyleClass().contains("hpcl-nav-item-active"))
                    throw new AssertionError("No immediate feedback");
                long elapsed = (System.nanoTime()-before)/1000000;
                var page = Controllers.getDecorator().getCurrentPage();
                if (!page.getClass().getSimpleName().equals(names[i]) || page.getScene() == null
                        || page.isMouseTransparent() || page.getParent().isMouseTransparent())
                    throw new AssertionError("Page not immediately interactive: " + names[i]);
                if (buttons.get(i).lookup(".jfx-ripple-wave") == null || page.getParent().getChildrenUnmodifiable().size()!=2)
                    throw new AssertionError("Missing concurrent ripple or page animation");
                release(buttons.get(i));
                return elapsed;
            });
            boolean found=false;
            for (int n=0; n<80; n++) {
                Thread.sleep(20);
                if (fx(() -> {
                    var page = Controllers.getDecorator().getCurrentPage();
                    return page.getClass().getSimpleName().equals(names[i])
                            && page.getOpacity()==1 && page.getParent().getChildrenUnmodifiable().size()==1
                            && page.getTranslateX()==0 && page.getTranslateY()==0
                            && page.getScaleX()==1 && page.getScaleY()==1;
                })) { found=true; break; }
            }
            if (!found) throw new AssertionError(names[i]);
            System.out.println("UI " + names[i] + " press-handler-ms=" + handler);
        }
        // A cached switch must advance while the mouse is still held down.
        var overlap = new CompletableFuture<Boolean>();
        fx(() -> {
            var button = buttons.get(3);
            mouse(button, MouseEvent.MOUSE_PRESSED);
            var page = Controllers.getDecorator().getCurrentPage();
            var wave = button.lookup(".jfx-ripple-wave");
            if (page != Controllers.getSettingsPage() || wave == null)
                throw new AssertionError("Release must not be required");
            new javafx.animation.AnimationTimer() {
                @Override public void handle(long now) {
                    if (wave.getScaleX() > 0 && page.getOpacity() > 0) {
                        System.out.println("UI overlap radiusScale=" + wave.getScaleX()
                                + " pageOpacity=" + page.getOpacity() + " offset=" + page.getTranslateY());
                        stop();
                        overlap.complete(true);
                    }
                }
            }.start();
            return null;
        });
        overlap.get(4, TimeUnit.SECONDS);
        fx(() -> {
            release(buttons.get(3));
            var tab = Controllers.getSettingsPage().getLeft().lookupAll(".navigation-drawer-item")
                    .stream().filter(n -> n instanceof org.jackhuang.hmcl.ui.construct.AdvancedListItem row
                            && !row.isActive()).findFirst().orElseThrow();
            mouse(tab, MouseEvent.MOUSE_PRESSED);
            if (!((org.jackhuang.hmcl.ui.construct.AdvancedListItem)tab).isActive()
                    || tab.lookup(".jfx-ripple-wave") == null)
                throw new AssertionError("Sidebar did not activate on press");
            release(tab);
            System.out.println("UI sidebar press PASS");
            for (int i : new int[]{0,1,2,3,4,3,4,0}) {
                mouse(buttons.get(i), MouseEvent.MOUSE_PRESSED);
                release(buttons.get(i));
                var page = Controllers.getDecorator().getCurrentPage();
                if (!page.getClass().getSimpleName().equals(names[i]) || page.isMouseTransparent()
                        || page.getParent().getChildrenUnmodifiable().size() > 2)
                    throw new AssertionError("Queued or stale page: " + names[i]);
            }
            return null;
        });
        for (int n=0; n<80; n++) {
            Thread.sleep(20);
            if (fx(() -> {
                var page = Controllers.getDecorator().getCurrentPage();
                return page == Controllers.getRootPage() && page.getOpacity()==1 && page.getTranslateY()==0
                        && page.getParent().getChildrenUnmodifiable().size()==1;
            })) break;
            if (n==79) throw new AssertionError("Stale navigation");
        }
        System.out.println("UI PASS");
    }

    public static void main(String[] args) {
        Thread observer = new Thread(() -> {
            try { run(); System.exit(0); }
            catch (Throwable t) { t.printStackTrace(); System.exit(1); }
        });
        observer.setDaemon(true);
        observer.start();
        EntryPoint.main(args);
    }
}
