// SPDX-License-Identifier: GPL-3.0-or-later
import javafx.application.Platform;
import javafx.scene.control.ButtonBase;
import javafx.scene.control.Label;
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
        String[] names = {"RootPage","DownloadPage","","LauncherSettingsPage","PCLHubPage"};
        for (int i : new int[]{1,3,4,1,3,4,0}) {
            long handler = fx(() -> {
                long before = System.nanoTime();
                buttons.get(i).fire();
                if (!buttons.get(i).getStyleClass().contains("hpcl-nav-item-active"))
                    throw new AssertionError("No immediate feedback");
                long elapsed = (System.nanoTime()-before)/1000000;
                var page = Controllers.getDecorator().getCurrentPage();
                if (!page.getClass().getSimpleName().equals(names[i]) || page.getScene() == null
                        || page.isMouseTransparent() || page.getParent().isMouseTransparent())
                    throw new AssertionError("Page not immediately interactive: " + names[i]);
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
            System.out.println("UI " + names[i] + " fire-handler-ms=" + handler);
        }
        fx(() -> {
            for (int i : new int[]{3,1,3,4,0}) {
                buttons.get(i).fire();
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
