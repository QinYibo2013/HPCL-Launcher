// SPDX-License-Identifier: GPL-3.0-or-later
package org.jackhuang.hmcl.ui.export;
import java.nio.file.*;
import java.util.zip.ZipOutputStream;
import org.jackhuang.hmcl.game.*;
import org.jackhuang.hmcl.util.gson.JsonUtils;

/// Synthetic inherited instance. Runs the same resolver and PE writer as the export page.
public class Fixture {
    public static void main(String[] args) throws Exception {
        Path dir=Path.of(args[0]).toAbsolutePath();
        Path index=Files.createDirectories(dir.resolve("assets/indexes")).resolve("26.json");
        Files.writeString(index,"{\"objects\":{}}");
        Path lib=Files.createDirectories(dir.resolve("libraries/demo/test/1")).resolve("test-1.jar");
        try(var out=new ZipOutputStream(Files.newOutputStream(lib))){out.finish();}
        Version parent=JsonUtils.fromNonNullJson("""
        {"id":"26.2","mainClass":"example.Parent","assetIndex":{"id":"26","url":"https://example.org/26"},
        "javaVersion":{"component":"java-runtime","majorVersion":25},
        "arguments":{"jvm":["-cp","${classpath}"],"game":["--username","${auth_player_name}","--uuid","${auth_uuid}","--assetsDir","${assets_root}"]}}
        """,Version.class);
        Version child=JsonUtils.fromNonNullJson("""
        {"id":"26.2-Fabric 0.19.3","inheritsFrom":"26.2","mainClass":"sample.GameProbe",
        "libraries":[{"name":"demo:test:1"}],"arguments":{"jvm":["-Dhpcl.probe=yes"],"game":["--loader","Demo Loader"]}}
        """,Version.class);
        var repo=new DefaultGameRepository(dir){
            @Override public Version getVersion(String id){return id.equals("26.2")?parent:child;}
            @Override public boolean hasVersion(String id){return true;}
            @Override public Path getVersionJar(Version version){return dir.resolve("probe.jar");}
        };
        var plan=CompatPackage.resolve(repo,child.getId(),"独立游戏 26.2","26.2","Fabric 0.19.3",null,null,512);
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
