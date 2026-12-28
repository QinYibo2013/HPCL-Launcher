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
import org.jackhuang.hmcl.game.GameRepository;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.regex.Pattern;
import java.util.zip.ZipFile;

/// Read only the resolved client's language resources, preserving pre-1.11 spelling.
final class GameLanguages {
    private static final Pattern CODE = Pattern.compile("[a-zA-Z0-9_-]{1,40}");
    private static final Pattern FILE = Pattern.compile("(?:assets/)?(?:minecraft/)?lang/([a-zA-Z0-9_-]{1,40})\\.(?:json|lang)");
    private static final int LIMIT = 2 << 20;

    record Language(String code, String label) {
        public String toString() {
            return label.isBlank() ? code : label + "  ·  " + code;
        }
    }

    private static String read(InputStream source, int limit) throws IOException {
        try (source) {
            byte[] bytes = source.readNBytes(limit + 1);
            if (bytes.length > limit) throw new IOException("语言资源过大");
            return new String(bytes, StandardCharsets.UTF_8);
        }
    }

    static void metadata(String text, Map<String, Language> languages) {
        JsonObject data = JsonParser.parseString(text).getAsJsonObject().getAsJsonObject("language");
        if (data == null) return;
        for (var entry : data.entrySet()) {
            String code = entry.getKey();
            if (!CODE.matcher(code).matches() || !entry.getValue().isJsonObject()) continue;
            var info = entry.getValue().getAsJsonObject();
            if (!info.has("name")) continue;
            String region = info.has("region") ? info.get("region").getAsString() : "";
            String name = info.get("name").getAsString();
            languages.put(code, new Language(code, region.isBlank() ? name : name + "（" + region + "）"));
        }
    }

    static List<Language> load(GameRepository repository, String id) throws IOException {
        var instance = repository.getInstance(new org.jackhuang.hmcl.game.GameInstanceID(id));
        var version = instance.getResolvedManifest();
        var languages = new TreeMap<String, Language>(String.CASE_INSENSITIVE_ORDER);
        Set<String> codes = new LinkedHashSet<>();
        Path client = instance.getInstanceJarFile();
        if (Files.isRegularFile(client)) try (var jar = new ZipFile(client.toFile())) {
            for (String key : List.of("assets/pack.mcmeta", "pack.mcmeta")) {
                var entry = jar.getEntry(key);
                if (entry != null) metadata(read(jar.getInputStream(entry), LIMIT), languages);
                if (!languages.isEmpty()) break;
            }
            var legacy = jar.getEntry("lang/languages.txt");
            if (languages.isEmpty() && legacy != null) {
                for (String line : read(jar.getInputStream(legacy), LIMIT).lines().toList()) {
                    String[] pair = line.split("=", 2);
                    if (pair.length == 2 && CODE.matcher(pair[0]).matches())
                        languages.put(pair[0], new Language(pair[0], pair[1]));
                }
            }
            jar.stream().forEach(entry -> {
                var match = FILE.matcher(entry.getName());
                if (match.matches()) codes.add(match.group(1));
            });
        }
        if (languages.isEmpty() && version.getAssetIndex() != null) {
            String index = version.getAssetIndex().getId();
            Path file = instance.getLayout().getAssetIndexFile(index);
            if (Files.isRegularFile(file)) {
                var objects = JsonParser.parseString(read(Files.newInputStream(file), 32 << 20))
                        .getAsJsonObject().getAsJsonObject("objects");
                for (var entry : objects.entrySet()) {
                    var match = FILE.matcher(entry.getKey());
                    if (match.matches()) codes.add(match.group(1));
                    if (!Set.of("pack.mcmeta", "assets/pack.mcmeta", "minecraft/pack.mcmeta").contains(entry.getKey())) continue;
                    String hash = entry.getValue().getAsJsonObject().get("hash").getAsString();
                    if (!hash.matches("[0-9a-f]{40}")) continue;
                    Path asset = instance.getLayout().getAssetDirectory().resolve("objects").resolve(hash.substring(0, 2)).resolve(hash);
                    if (Files.isRegularFile(asset)) metadata(read(Files.newInputStream(asset), LIMIT), languages);
                }
            }
        }
        boolean defined = !languages.isEmpty();
        for (String code : codes) {
            if (defined && !code.equalsIgnoreCase("en_us")) continue;
            Locale locale = Locale.forLanguageTag(code.replace('_', '-'));
            languages.putIfAbsent(code, new Language(code, locale.getDisplayName(locale)));
        }
        return List.copyOf(languages.values());
    }

    /// Only ever called with the temporary client override, never the source options file.
    static void initialize(Path options, String code) throws IOException {
        if (!CODE.matcher(code).matches()) throw new IOException("游戏语言代码无效");
        String old = Files.exists(options) ? Files.readString(options) : "";
        var field = Pattern.compile("(?m)^lang:[^\\r\\n]*").matcher(old);
        String newline = old.contains("\r\n") ? "\r\n" : "\n";
        String value = "lang:" + code;
        Files.writeString(options, field.find() ? field.replaceAll(value)
                : old + (old.isEmpty() || old.endsWith("\n") ? "" : newline) + value + newline);
    }
}
