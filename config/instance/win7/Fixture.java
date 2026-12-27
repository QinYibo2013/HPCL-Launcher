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
        var icon=new ExeIcon(Fixture.class.getResourceAsStream("/assets/default-game.ico"),false);
        if(args.length>1) {
            var runtime=PortableJava.find(plan.minimum,System.out::println,()->false);
            Path jre=Files.createDirectory(dir.resolve("runtime"));
            runtime.unpack(jre);
            plan.write(zip,jre,"bundled",false,dir.resolve("bundled.exe"),icon);
        } else plan.write(zip,null,"local",false,dir.resolve("direct.exe"),icon);
        System.out.println("Exported "+plan.mainClass+" with "+plan.cp.size()+" classpath entries; minimum Java "+plan.minimum);
    }
}
