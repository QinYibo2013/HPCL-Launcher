// SPDX-License-Identifier: GPL-3.0-or-later
package org.jackhuang.hmcl.ui.export;
import java.nio.file.*;
import java.util.zip.ZipOutputStream;
import org.jackhuang.hmcl.game.*;
import org.jackhuang.hmcl.java.JavaRuntime;
import org.jackhuang.hmcl.launch.DefaultLauncher;
import org.jackhuang.hmcl.auth.AuthInfo;
import org.jackhuang.hmcl.util.platform.CommandBuilder;

/// Synthetic inherited instance. Runs the same resolver and PE writer as the export page.
public class Fixture {
    static final class Instance extends DefaultGameInstance {
        Instance(DefaultGameRepositorySnapshot snapshot, GameInstanceID id, GameInstanceManifest manifest, Path file) {
            super(snapshot,id,manifest,file);
        }
        @Override protected Instance withNewSnapshot(DefaultGameRepositorySnapshot next) {
            return new Instance(next,getId(),getManifest(),getManifestFile());
        }
        @Override protected Instance withManifest(DefaultGameRepositorySnapshot next, GameInstanceManifest value) {
            return new Instance(next,value.id(),value,null);
        }
    }
    static final class Repository extends DefaultGameRepository {
        Repository(Path base) { super(base); }
        @Override protected DefaultGameRepositoryLayout createLayout(Path base) { return new DefaultGameRepositoryLayout(base); }
        @Override protected Instance createInstance(DefaultGameRepositorySnapshot snapshot, GameInstanceID id,
                GameInstanceManifest manifest, Path file) { return new Instance(snapshot,id,manifest,file); }
    }

    static void save(Path root,String id,String manifest) throws Exception {
        Files.writeString(Files.createDirectories(root.resolve("versions").resolve(id)).resolve(id+".json"),manifest);
    }

    /// Compare the actual desktop command generator with the portable command before substitution.
    static void compare(Repository repo,String id,String expectedMain,String marker) throws Exception {
        var instance = repo.getInstance(new GameInstanceID(id));
        var manifest = LaunchManifestNormalizer.repairForLaunch(instance.getResolvedManifest());
        var plan = CompatPackage.resolve(repo,id,id,"26.2",marker,null,null,512);
        var options = new LaunchOptions.Builder().setJava(JavaRuntime.getDefault()).setInstanceId(instance.getId())
                .setGameDir(instance.getRunDirectory()).setWidth(854).setHeight(480).setMaxMemory(512).create();
        try (var auth = new AuthInfo("ProbeUser",java.util.UUID.randomUUID(),"0","legacy","{}")) {
            var launcher = new DefaultLauncher(instance,manifest,auth,options,null,true);
            var method = DefaultLauncher.class.getDeclaredMethod("generateCommandLine",Path.class);
            method.setAccessible(true);
            Object command = method.invoke(launcher,instance.getRunDirectory().resolve("natives"));
            var accessor = command.getClass().getDeclaredMethod("commandLine");
            accessor.setAccessible(true);
            var args = ((CommandBuilder)accessor.invoke(command)).asList();
            int cp = args.indexOf("-cp");
            for (String flag : java.util.List.of("-XX:+UseG1GC", "-XX:G1ReservePercent=20", "-XX:MaxGCPauseMillis=50"))
                if (!plan.tuning(25, false).contains(flag) || !args.contains(flag))
                    throw new AssertionError("JVM tuning mismatch: " + flag);
            if (cp < 0 || !args.contains(expectedMain) || !expectedMain.equals(plan.mainClass)
                    || !args.contains("ProbeUser") || !plan.args.contains("${auth_player_name}") || plan.minimum != 25
                    || !plan.vm.contains("${classpath}") || !args.contains("--uuid") || !plan.args.contains("--uuid"))
                throw new AssertionError(id+" launch mismatch");
            var files = args.get(cp+1).split(java.util.regex.Pattern.quote(java.io.File.pathSeparator));
            if (files.length != plan.cp.size() || !plan.cp.get(files.length-1).equals("client.jar"))
                throw new AssertionError(id+" classpath");
            for(int i=0;i<files.length-1;i++)
                if (!files[i].endsWith(plan.cp.get(i))) throw new AssertionError(plan.cp.get(i));
            if(!marker.isEmpty() && (!plan.args.contains(marker) || !args.contains(marker)))
                throw new AssertionError(id+" loader arguments");
            System.out.println("Desktop / native launch matched: "+id+" "+plan.mainClass+" Java "+plan.minimum);
        }
    }

    public static void main(String[] args) throws Exception {
        Path dir=Path.of(args[0]).toAbsolutePath();
        Path index=Files.createDirectories(dir.resolve("assets/indexes")).resolve("26.json");
        Files.writeString(index,"{\"objects\":{}}");
        Path lib=Files.createDirectories(dir.resolve("libraries/demo/test/1")).resolve("test-1.jar");
        try(var out=new ZipOutputStream(Files.newOutputStream(lib))){out.finish();}
        save(dir,"26.2","""
        {"id":"26.2","mainClass":"net.minecraft.client.main.Main","assetIndex":{"id":"26","url":"https://example.org/26"},
        "javaVersion":{"component":"java-runtime","majorVersion":25},
        "arguments":{"jvm":["-cp","${classpath}"],"game":["--username","${auth_player_name}","--uuid","${auth_uuid}","--assetsDir","${assets_root}"]}}
        """);
        Files.copy(dir.resolve("probe.jar"),dir.resolve("versions/26.2/26.2.jar"),StandardCopyOption.REPLACE_EXISTING);
        String child = """
        {"id":"%s","inheritsFrom":"26.2","jar":"26.2","mainClass":"%s",
        "libraries":[{"name":"demo:test:1"}],"arguments":{"jvm":["-Dhpcl.probe=yes"],"game":["--loader","%s"]}}
        """;
        String fabric="net.fabricmc.loader.impl.launch.knot.KnotClient";
        String forge="cpw.mods.bootstraplauncher.BootstrapLauncher";
        save(dir,"fabric",child.formatted("fabric",fabric,"fabric"));
        save(dir,"forge",child.formatted("forge",forge,"forgeclient").replace("--loader","--launchTarget"));
        String probe = "26.2-Fabric 0.19.3";
        save(dir,probe,child.formatted(probe,"sample.GameProbe","Demo Loader"));
        var repo=new Repository(dir);
        repo.refresh();
        compare(repo,"26.2","net.minecraft.client.main.Main","");
        compare(repo,"fabric",fabric,"fabric");
        compare(repo,"forge",forge,"forgeclient");
        var plan=CompatPackage.resolve(repo,probe,"独立游戏 26.2","26.2","Fabric 0.19.3",null,null,512);
        Path zip=dir.resolve("empty.zip");
        try(var out=new ZipOutputStream(Files.newOutputStream(zip))){out.finish();}
        var metadata = new java.util.TreeMap<String, GameLanguages.Language>();
        GameLanguages.metadata("""
                {"language":{"zh_CN":{"name":"简体中文","region":"中国"},"en_pt":{"name":"Pirate","region":"Sea"}}}
                """, metadata);
        if (!metadata.containsKey("zh_CN") || !metadata.containsKey("en_pt")) throw new AssertionError("Language metadata");
        var settings = Files.writeString(dir.resolve("options.txt"), "gamma:0.5\nlang:en_us\n");
        var selection = new InstanceExecutable.Contents("demo", "1", java.util.Set.of(), false, false);
        InstanceOverrides.add(zip, dir, dir, true, null, selection, false, "zh_CN", plan.progress);
        try (var fs = FileSystems.newFileSystem(zip)) {
            var options = fs.getPath("/client-overrides/options.txt");
            if (!Files.readString(options).contains("lang:zh_CN")) throw new AssertionError("Missing language");
            GameLanguages.initialize(options, "zh_cn");
            if (!Files.readAllLines(options).equals(java.util.List.of("gamma:0.5", "lang:zh_cn"))
                    || !Files.readString(settings).contains("lang:en_us")) throw new AssertionError("Options changed");
        }
        for (int size : new int[]{16,20,24,28,32,40,48,56,64,96,128,256}) {
            try (var png = Fixture.class.getResourceAsStream("/assets/img/window/" + size + ".png")) {
                if (png == null || javax.imageio.ImageIO.read(png).getWidth() != size) throw new AssertionError("Icon " + size);
            }
        }
        var icon=new ExeIcon(Fixture.class.getResourceAsStream("/assets/default-game.ico"),false);
        if (args.length == 1) {
            Path standard = dir.resolve("standard.exe");
            Path current = Path.of(InstanceExecutable.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            InstanceExecutable.write(current,zip,null,"local",false,standard,icon,new ExportProgress(false,false,false,false));
            ExportProgress.verify(standard,false,null);
            try (var packed = new java.util.zip.ZipFile(standard.toFile())) {
                var embedded = packed.getInputStream(packed.getEntry("HPCL.exe")).readAllBytes();
                var jar = Files.readAllBytes(current);
                if (embedded.length < jar.length || !java.util.Arrays.equals(embedded,embedded.length-jar.length,embedded.length,jar,0,jar.length))
                    throw new AssertionError("Standard bootstrap embedded a different JAR");
            }
            Files.delete(standard);
            System.out.println("Standard EXE embeds identical launcher");
        }
        if(args.length>1) {
            var runtime=PortableJava.find(plan.minimum,System.out::println,()->false);
            Path jre=Files.createDirectory(dir.resolve("runtime"));
            runtime.unpack(jre);
            plan.write(zip,jre,"bundled",false,dir.resolve("bundled.exe"),icon);
        } else plan.write(zip,null,"local",false,dir.resolve("direct.exe"),icon);
        ExportProgress.verify(dir.resolve(args.length > 1 ? "bundled.exe" : "direct.exe"), true, null);
        System.out.println("Window icons, language metadata, options and EXE manifest verified");
        System.out.println("Exported "+plan.mainClass+" with "+plan.cp.size()+" classpath entries; minimum Java "+plan.minimum);
    }
}
