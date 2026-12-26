// SPDX-License-Identifier: GPL-3.0-or-later
package sample;
import java.nio.file.*;
import java.util.*;
public class GameProbe {
    public static void main(String[] args) throws Exception {
        List<String> a=Arrays.asList(args);
        if(!"yes".equals(System.getProperty("hpcl.probe"))||!a.contains("Demo Loader")
                ||!System.getProperty("java.class.path").contains("test-1.jar")
                ||!Files.isRegularFile(Path.of(a.get(a.indexOf("--assetsDir")+1),"indexes","26.json"))
                ||ModuleLayer.boot().findModule("javafx.graphics").isPresent())throw new AssertionError(a);
        Files.writeString(Path.of(System.getenv("PROBE_RESULT")),a.get(a.indexOf("--username")+1)+","+a.get(a.indexOf("--uuid")+1));
    }
}
