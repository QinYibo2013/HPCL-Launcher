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

import com.google.gson.*;
import org.jackhuang.hmcl.util.gson.JsonUtils;
import org.jackhuang.hmcl.util.platform.CommandBuilder;
import org.jackhuang.hmcl.game.*;
import org.jackhuang.hmcl.util.StringUtils;
import java.util.zip.ZipEntry;
import org.jackhuang.hmcl.launch.DefaultLauncher;
import org.jackhuang.hmcl.game.GameJavaVersion;
import org.jackhuang.hmcl.game.HMCLGameRepository;
import org.jackhuang.hmcl.util.versioning.GameVersionNumber;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import java.util.zip.CRC32;
import java.util.zip.ZipFile;

/// Windows launch plan, resolved once by the exporter. No authentication state is serialized.
final class CompatPackage {
    ExportProgress progress = new ExportProgress(false, false, false, true);
    final String title, minecraft, loader, version, mainClass, assetIndex;
    final int minimum, maximum;
    final String releaseType;
    final List<String> vm = new ArrayList<>(), args = new ArrayList<>(), cp = new ArrayList<>();
    final Map<String,Path> payload = new LinkedHashMap<>();
    final Map<Path, Library> nativeJars = new LinkedHashMap<>();

    CompatPackage(String title,String game,String loader,String version,String main,String index,int minimum,int maximum,String releaseType) throws IOException {
        this.title=title; this.minecraft=game; this.loader=loader; this.version=version;
        this.mainClass=main; this.assetIndex=index; this.minimum=minimum;
        this.maximum=maximum; this.releaseType=releaseType;
        if (minimum > maximum || minimum < 1 || maximum > 255) throw new IOException("当前游戏和加载器的 Java 要求冲突");
        if(!main.matches("[A-Za-z_$][A-Za-z0-9_.$]*") || main.startsWith("org.jackhuang.hmcl.") || main.startsWith("javafx."))
            throw new IOException("无效的游戏主类");
        if(!InstanceExecutable.safeName(index) || !InstanceExecutable.safeName(version))
            throw new IOException("资源索引或游戏版本名称无效");
    }

    static CompatPackage describe(HMCLGameRepository repo, String id, InstanceExecutable.Contents selected,
                                  @Nullable String jvm, @Nullable String gameArgs, @Nullable Integer memory) throws Exception {
        var instance = repo.getInstance(new GameInstanceID(id));
        if (instance.getVersion() == GameVersionNumber.unknown()) throw new IOException("无法识别 Minecraft 版本");
        String game = instance.getVersion().toString();
        var marks = instance.getAnalyzer();
        List<String> names=new ArrayList<>();
        for(var mark:marks) if(!"game".equals(mark.componentType().getPatchId()))
            names.add(mark.componentType().getPatchId()+" "+mark.version());
        var plan=resolve(repo,id,selected.name(),game,names.isEmpty()?"原版":String.join(" · ",names),jvm,gameArgs,memory);
        for(String rel:selected.files()) {
            if(rel.startsWith("screenshots/"))continue;
            if(!rel.toLowerCase(Locale.ROOT).matches("(mods/[^/]+[.]jar|(shaderpacks|resourcepacks)/[^/]+[.]zip)"))
                throw new IOException("不支持的实例内容："+rel);
            plan.add("game/"+rel,instance.getRunDirectory().resolve(rel));
        }
        return plan;
    }

    static int requiredJava(GameRepository repo, String id, String game) {
        return minimumJava(repo.getInstance(new GameInstanceID(id)), GameVersionNumber.asGameVersion(game));
    }

    private static int minimumJava(GameInstance instance, GameVersionNumber number) {
        var manifest = instance.getResolvedManifest();
        var java = manifest.javaVersion() != null ? manifest.javaVersion() : GameJavaVersion.getMinimumJavaVersion(number);
        int min = Math.max(8, java == null ? 8 : java.majorVersion());
        var components = instance.getAnalyzer();
        String cleanroom = components.getVersion(GameComponentType.CLEANROOM);
        if (cleanroom != null && JavaVersionConstraint.CLEANROOM.appliesToVersion(number, manifest, null, components))
            min = Math.max(min, GameJavaVersion.getCleanroomJavaVersion(cleanroom).majorVersion());
        if (components.has(GameComponentType.NEO_FORGE)) min = Math.max(min, 17);
        return min;
    }

    static CompatPackage resolve(GameRepository repo,String id,String title,String game,String loader,
                                 @Nullable String jvm,@Nullable String gameArgs,@Nullable Integer memory) throws IOException {
        var instance = repo.getInstance(new GameInstanceID(id));
        var v = LaunchManifestNormalizer.repairForLaunch(instance.getResolvedManifest());
        if(v.mainClass()==null)throw new IOException("游戏没有可用的 Main Class");
        var number = GameVersionNumber.asGameVersion(game);
        int min = minimumJava(instance, number);
        int max = JavaVersionConstraint.LAUNCH_WRAPPER.appliesToVersion(number, v, null, instance.getAnalyzer()) ? 8 : 255;
        String index=v.getAssetIndex().getId();
        var p=new CompatPackage(title,game,loader,id,v.mainClass(),index,min,max, v.type() == null ? "release" : v.type().getId());
        var bySource = new LinkedHashMap<String, String>();
        for (Library lib : v.getLibraries()) p.library(instance, lib, bySource);
        var paths = DefaultLauncher.collectClasspath(instance, v, lib -> windows(lib.rules())
                && lib.natives() == null && !isForeignNative(lib));
        for (String path : paths) {
            String name = bySource.get(Path.of(path).toAbsolutePath().normalize().toString());
            if (name == null) {
                Path base = instance.getLayout().getLibrariesDirectory().toAbsolutePath().normalize();
                Path installer = Path.of(path).toAbsolutePath().normalize();
                if (!installer.startsWith(base)) throw new IOException("无效的附加库路径");
                name = "libraries/" + base.relativize(installer).toString().replace('\\', '/');
                p.add(name, installer);
            }
            if (!p.cp.contains(name)) p.cp.add(name);
        }
        p.add("client.jar",instance.getInstanceJarFile());
        p.cp.add("client.jar");
        Path root=instance.getLayout().getAssetDirectory(), idx=instance.getLayout().getAssetIndexFile(index);
        p.add("assets/indexes/"+index+".json",idx);
        try(Reader reader=Files.newBufferedReader(idx)){
            JsonObject objects=JsonParser.parseReader(reader).getAsJsonObject().getAsJsonObject("objects");
            if(objects==null)throw new IOException("资源索引损坏");
            for(var entry:objects.entrySet()){
                String hash=entry.getValue().getAsJsonObject().get("hash").getAsString();
                if(!hash.matches("[a-f0-9]{40}"))throw new IOException("资源对象 ID 无效");
                String path="objects/"+hash.substring(0,2)+"/"+hash;
                p.add("assets/"+path,root.resolve(path));
            }
        }
        Arguments a=Objects.requireNonNullElseGet(v.arguments(), Arguments::new);
        p.readArgs(DefaultLauncher.rewriteUnsafeBootstrapLauncherIgnoreList(instance, v,
                Objects.requireNonNullElse(a.jvm(), Arguments.DEFAULT_JVM_ARGUMENTS), paths), p.vm);
        CommandBuilder protectedArgs = new CommandBuilder();
        protectedArgs.addAllWithoutParsing(p.vm);
        DefaultLauncher.appendProtectionDefaults(protectedArgs);
        var defaults = protectedArgs.asList();
        p.vm.addAll(defaults.subList(p.vm.size(), defaults.size()));
        if(p.vm.stream().noneMatch(x->x.startsWith("-Djava.library.path=")))
            p.vm.add("-Djava.library.path=${natives_directory}");
        if(!p.vm.contains("${classpath}"))Collections.addAll(p.vm,"-cp","${classpath}");
        if(p.vm.stream().noneMatch(x->x.startsWith("-Dminecraft.client.jar=")))
            p.vm.add("-Dminecraft.client.jar=${primary_jar}");
        String opts=shareable(jvm,true);
        if(!opts.isBlank())Collections.addAll(p.vm,opts.split(" "));
        if(p.vm.stream().noneMatch(x->x.startsWith("-Xmx")))
            p.vm.add("-Xmx"+(memory==null||memory<256?2048:memory)+"M");
        Optional.ofNullable(v.minecraftArguments()).ifPresent(s->p.args.addAll(StringUtils.tokenize(s)));
        p.readArgs(a.game(),p.args);
        String extra=shareable(gameArgs,false);
        if(!extra.isBlank())Collections.addAll(p.args,extra.split(" "));
        if(!p.args.contains("${auth_player_name}"))Collections.addAll(p.args,"--username","${auth_player_name}");
        if(!p.args.contains("${auth_uuid}"))Collections.addAll(p.args,"--uuid","${auth_uuid}");
        for(int i=0;i<p.args.size();i++){
            String flag=p.args.get(i).toLowerCase(Locale.ROOT);
            if(flag.matches("--(accesstoken|session|clientid|xuid|username|uuid|userproperties|token|password)=.*"))
                throw new IOException("不允许导出固定身份参数");
            if(Set.of("--accesstoken","--session","--clientid","--xuid","--username","--uuid","--userproperties").contains(flag)
                &&(i+1>=p.args.size()||!p.args.get(i+1).matches("[$][{](auth_player_name|auth_uuid|auth_access_token|auth_session|clientid|client_id|auth_xuid|xuid|user_properties)[}]")))
                throw new IOException("游戏元数据包含固定账户参数，已中止打包");
        }
        return p;
    }

    /// Serialize only additional defaults. Respect user-supplied memory and GC settings.
    List<String> tuning(int javaMajor, boolean largeMemory) {
        var builder = new CommandBuilder();
        builder.addAllWithoutParsing(vm);
        DefaultLauncher.appendJvmTuning(builder, javaMajor, true, largeMemory, false);
        var flags = builder.asList();
        return flags.subList(vm.size(), flags.size());
    }

    private void add(String name,Path path)throws IOException{
        validatePath(name);
        if(!Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS))throw new IOException("缺少完整的 Windows 游戏依赖："+name);
        Path old=payload.putIfAbsent(name,path);
        if(old!=null&&!old.equals(path))throw new IOException("依赖冲突："+name);
    }

    private static boolean windows(List<CompatibilityRule> rules){
        if(rules==null||rules.isEmpty())return true;
        boolean allowed=false;
        for(var rule:rules){
            var json=JsonUtils.GSON.toJsonTree(rule).getAsJsonObject();
            var os=json.getAsJsonObject("os");
            if(os!=null){
                if(os.has("name")&&!"windows".equalsIgnoreCase(os.get("name").getAsString()))continue;
                if(os.has("arch")&&!"amd64".matches(os.get("arch").getAsString()))continue;
                if(os.has("version"))continue; // do not force host OS spoofing on other Windows releases
            }
            var features=json.getAsJsonObject("features");
            if(features!=null&&features.entrySet().stream().anyMatch(x->x.getValue().getAsBoolean()))continue;
            allowed="allow".equalsIgnoreCase(json.get("action").getAsString());
        }
        return allowed;
    }

    private void readArgs(List<Argument> values,List<String> out)throws IOException{
        if(values==null)return;
        for(Argument value:values){
            if(value instanceof StringArgument word) out.add(word.argument());
            else if(value instanceof RuledArgument rule && windows(rule.rules())) out.addAll(rule.value());
        }
    }

    private static boolean isForeignNative(Library lib) {
        String classifier = lib.artifact().getClassifier();
        return classifier != null && classifier.startsWith("natives-")
                && !Set.of("natives-windows", "natives-windows-64", "natives-windows-x86_64").contains(classifier);
    }

    private void library(GameInstance instance, Library lib, Map<String, String> bySource)throws IOException{
        if (isForeignNative(lib)) return;
        if(!windows(lib.rules()))return;
        var json=JsonUtils.GSON.toJsonTree(lib).getAsJsonObject();
        var natives=json.getAsJsonObject("natives");
        Path base=instance.getLayout().getLibrariesDirectory();
        if(natives!=null){
            if(!natives.has("windows"))return;
            String classifier=natives.get("windows").getAsString().replace("${arch}","64");
            String path=lib.artifact().setClassifier(classifier).getPath();
            var downloads=json.getAsJsonObject("downloads");
            if(downloads!=null&&downloads.has("classifiers")){
                var entry=downloads.getAsJsonObject("classifiers").getAsJsonObject(classifier);
                if(entry!=null&&entry.has("path"))path=entry.get("path").getAsString();
            }
            validatePath(path);
            if(!path.endsWith(".jar"))throw new IOException("无效的原生依赖");
            nativeJars.put(base.resolve(path),lib);
            return;
        }
        String path=lib.getPath().replace('\\','/');
        validatePath(path);
        if(!path.endsWith(".jar")||path.contains(";"))throw new IOException("无效的依赖路径："+path);
        if("local".equals(lib.hint())&&lib.filename()!=null)validatePath(lib.filename());
        Path file=instance.getLayout().getLibraryFile(instance.getId(), lib);
        if(!Files.isRegularFile(file)&&path.contains("natives-")&&!path.contains("natives-windows"))return;
        String dest="libraries/"+path;
        add(dest,file);
        bySource.put(file.toAbsolutePath().normalize().toString(), dest);
    }

    private void includeNativeFiles(Map<String,Path> files,Path temp)throws IOException{
        long total=0;
        for(Path path:nativeJars.keySet()){
            if(!Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS))throw new IOException("缺少 Windows 原生库："+path.getFileName());
            try(ZipFile z=new ZipFile(path.toFile())){
                var entries=z.entries();
                while(entries.hasMoreElements()){
                    ZipEntry entry=entries.nextElement();
                    String name=entry.getName();
                    if(!name.toLowerCase(Locale.ROOT).endsWith(".dll"))continue;
                    validatePath(name);
                    if (!nativeJars.get(path).getExtract().shouldExtract(name)) continue;
                    String key="natives/"+name.substring(name.lastIndexOf('/')+1);
                    if(files.containsKey(key))continue;
                    Path part=Files.createTempFile(temp,"native-",".dll");
                    try(var in=z.getInputStream(entry);var out=Files.newOutputStream(part)){
                        byte[] buf=new byte[65536];
                        for(int k;(k=in.read(buf))>=0;){
                            total+=k;if(total>512L*1024*1024)throw new IOException("原生依赖过大");
                            out.write(buf,0,k);
                        }
                    }
                    files.put(key,part);
                }
            }
        }
    }

    /// Only carry supported rendering and memory switches. Never copy arbitrary launch commands.
    public static String shareable(@Nullable String options, boolean jvm) {
        if (options == null || options.isBlank() || options.length() > 1024) return "";
        String[] words = options.strip().split("\\s+");
        for (int i = 0; i < words.length; i++) {
            if (jvm) {
                if (!words[i].matches("-Xm[sx][1-9][0-9]{0,5}[mMgG]|-XX:[+-](UseG1GC|UseParallelGC|UseZGC|AlwaysPreTouch)|-XX:MaxGCPauseMillis=[0-9]{1,5}"))
                    return "";
            } else {
                if (words[i].equals("--fullscreen") || words[i].equals("--demo")) continue;
                if (!words[i].matches("--(width|height)") || ++i >= words.length || !words[i].matches("[1-9][0-9]{1,4}"))
                    return "";
            }
        }
        return String.join(" ", words);
    }

    /// SHA-256 is mandatory on Java 17.
    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new AssertionError(e);
        }
    }

    /// The encoding uses a big-endian length and standard UTF-8, not modified UTF.
    private static void field(DataOutputStream out, String value) throws IOException {
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        if (bytes.length == 0 || bytes.length > 4096 || value.chars().anyMatch(c -> c < 32))
            throw new IOException("无效的兼容包字段");
        out.writeInt(bytes.length);
        out.write(bytes);
    }

    /// Reject untrusted Windows path aliases even when exporting from a Unix host.
    static void validatePath(String path) throws IOException {
        for (String part : path.split("/", -1)) {
            if (!InstanceExecutable.safeName(part) || part.matches("(?iu)(conin\\$|conout\\$|con|prn|aux|nul|com[0-9¹²³]|lpt[0-9¹²³]) *([.].*)?")
                    || part.matches("[^.]* +\\..*"))
                throw new IOException("不支持的 Windows 文件路径");
        }
    }

    private static void fields(DataOutputStream table,List<String> values)throws IOException {
        if(values.size()>8192)throw new IOException("参数过多");
        table.writeInt(values.size());
        for(String arg:values)field(table,arg);
    }

    void write(Path pack, @Nullable Path runtime, String policy, boolean portable, Path output, ExeIcon artwork) throws IOException {
        Map<String,Path> files=new LinkedHashMap<>(payload);
        if (runtime != null) {
            if (!Files.isRegularFile(runtime.resolve("release"), LinkOption.NOFOLLOW_LINKS)
                    || !Files.isRegularFile(runtime.resolve("bin/java.exe"), LinkOption.NOFOLLOW_LINKS))
                throw new IOException("请选择完整的 Windows x64 Java");
            try (var in = Files.newInputStream(runtime.resolve("bin/java.exe"))) {
                if (in.read() != 'M' || in.read() != 'Z') throw new IOException("无效的 Windows Java");
            }
            InstanceExecutable.visitRuntime(runtime, (name, path) -> {
                if (name.toLowerCase(Locale.ROOT).matches(".*[/](accounts?([.].*)?|credentials?([.].*)?|tokens?([.].*)?|.*[.](p12|pfx|key|jks)|id_rsa|jmxremote[.]password)"))
                    throw new IOException("Java 目录含潜在私人文件，请使用干净的发行版");
                files.put(name, path);
            });
        }
        try (var out = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(output)));
             @Nullable InputStream stub = CompatPackage.class.getResourceAsStream("/assets/hpcl-compat.exe")) {
            if (stub == null) throw new IOException("此构建未包含 Windows 兼容外壳，请使用包含该资源的 HPCL。");
            Path temp=Files.createTempDirectory("hpcl-native-");
            try(var archive=FileSystems.newFileSystem(pack)){
                includeNativeFiles(files,temp);
                Path overrides=archive.getPath("/client-overrides");
                if(Files.isDirectory(overrides))try(var paths=Files.walk(overrides)){
                    for(Path file:paths.filter(Files::isRegularFile).toList()){
                        String name=overrides.relativize(file).toString();
                        if(name.startsWith("saves/"))continue;
                        validatePath(name);
                        files.put("game/"+name,file);
                    }
                }
                progress.phase("正在处理 EXE 图标");
                Path preview=temp.resolve("icon.png");
                Files.write(preview,artwork.frames[6]);
                files.put("icon.png",preview);
                stream(new ByteArrayInputStream(artwork.apply(stub.readAllBytes())),out,files,policy,portable);
                out.flush();
            } finally {
                try(var paths=Files.list(temp)){
                    for(Path path:paths.toList())Files.deleteIfExists(path);
                }
                Files.deleteIfExists(temp);
            }
            if (out.size() == Integer.MAX_VALUE && Files.size(output) >= 0xfff00000L)
                throw new IOException("Windows 无法加载此大小的单个 EXE，请减少打包内容。");
        }
    }

    /// Emit streams without seeking back or using a signed 32-bit byte count.
    void stream(InputStream stub, DataOutputStream out, Map<String, Path> files, String policy, boolean portable) throws IOException {
        progress.writing(files.values());
        long prefix = stub.transferTo(out);
        if (prefix < 1024) throw new IOException("兼容外壳不完整");
        var bytes = new ByteArrayOutputStream();
        var table = new DataOutputStream(bytes);
        field(table, title);
        field(table, minecraft);
        field(table, loader);
        field(table, policy);
        field(table, mainClass);
        field(table, version);
        field(table, assetIndex);
                field(table, releaseType);
                field(table, org.jackhuang.hmcl.util.io.JarUtils.getAttribute("hmcl.version", "HPCL"));
        fields(table,vm);
        fields(table,args);
        fields(table,cp);
                for (int major : new int[] { 8, 17, 25 }) {
                    fields(table, tuning(major, false));
                    fields(table, tuning(major, true));
                }
        if(files.size()>120000)throw new IOException("游戏文件过多");
        table.writeInt(portable ? 1 : 0);
        table.writeInt(minimum);
                table.writeInt(maximum);
        table.writeInt(files.size());
        table.writeLong(prefix);
        byte[] buffer = new byte[262144];
        Set<String> seen = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (var entry : files.entrySet()) {
            String name = entry.getKey();
            validatePath(name);
            if (!seen.add(name)) throw new IOException("Windows 文件名冲突");
            progress.file(name);
            field(table, name);
            var digest = sha256();
            long size = 0;
            // ZipFS entries in our private override archive do not accept NOFOLLOW_LINKS.
            Path source = entry.getValue();
            try (var in = source.getFileSystem() == FileSystems.getDefault()
                    ? Files.newInputStream(source, LinkOption.NOFOLLOW_LINKS) : Files.newInputStream(source)) {
                for (int n; (n = in.read(buffer)) >= 0; ) {
                    digest.update(buffer, 0, n);
                    out.write(buffer, 0, n);
                    progress.advance(n);
                    size += n;
                }
            }
            progress.done();
            table.writeLong(size);
            table.write(digest.digest());
            if (bytes.size() > (16 << 20)) throw new IOException("清单超过 16 MiB");
        }
        byte[] data = bytes.toByteArray();
        out.write(data);
        out.write(sha256().digest(data));
        out.writeLong(data.length);
        out.writeBytes("HPCLD03!");
    }
}
