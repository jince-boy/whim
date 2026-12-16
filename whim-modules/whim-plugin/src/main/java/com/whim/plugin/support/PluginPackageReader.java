package com.whim.plugin.support;

import com.networknt.schema.Schema;
import com.networknt.schema.SchemaLocation;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import com.whim.plugin.sdk.manifest.PluginRuntimeType;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry;
import org.apache.commons.compress.archivers.zip.ZipFile;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.NavigableSet;
import java.util.Set;
import java.util.TreeSet;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;

/**
 * @author Jince
 * @date 2026/11/30
 * @description 只读校验本地插件 ZIP 的内容、SDK 清单及包内入口。
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class PluginPackageReader {
    public static final long MAX_PACKAGE_SIZE = 64L * 1024 * 1024;
    private static final long MAX_EXPANDED_SIZE = 256L * 1024 * 1024;
    private static final int MAX_ENTRIES = 4096;
    private static final int MAX_MANIFEST_SIZE = 256 * 1024;
    private static final String MANIFEST = "whim-plugin.json";
    private static final JsonMapper MAPPER = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY, DeserializationFeature.FAIL_ON_TRAILING_TOKENS,
                    DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
            .build();
    private static final Schema SCHEMA = SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_7)
            .getSchema(SchemaLocation.of("classpath:META-INF/whim/plugin-manifest-v1.schema.json"));

    /**
     * 校验归档完整性并读取根目录清单，整个过程只读取字节。
     *
     * @param path 本次上传独占的临时 ZIP 文件
     * @return 通过 SDK 规范和本机 API 版本校验的清单
     */
    public static JsonNode readManifest(Path path) {
        Set<String> files = new HashSet<>();
        NavigableSet<String> declared = new TreeSet<>();
        ByteArrayOutputStream manifest = new ByteArrayOutputStream();
        try (java.util.zip.ZipFile index = new java.util.zip.ZipFile(path.toFile())) {
            // 先限制中央目录条目数，再让归档解析器为各条目建立对象。
            if (index.size() > MAX_ENTRIES) {
                throw new IllegalArgumentException("插件包条目不能超过 " + MAX_ENTRIES + " 个");
            }
        } catch (IOException exception) {
            throw new IllegalArgumentException("无法读取 ZIP 中央目录，请重新打包", exception);
        }
        try (ZipFile zip = ZipFile.builder().setPath(path).setMaxNumberOfDisks(1).setUseUnicodeExtraFields(false).get()) {
            Enumeration<ZipArchiveEntry> entries = zip.getEntries();
            byte[] buffer = new byte[16 * 1024];
            long total = 0;
            while (entries.hasMoreElements()) {
                ZipArchiveEntry entry = entries.nextElement();
                String name = entry.getName();
                String originalName = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(entry.getRawName())).toString();
                String key = entry.isDirectory() ? name.substring(0, name.length() - 1) : name;
                if (!name.equals(originalName) || key.isEmpty() || key.length() > 1024 || key.indexOf('\\') >= 0 || key.indexOf(':') >= 0
                        || key.chars().anyMatch(Character::isISOControl) || entry.isUnixSymlink()
                        || (entry.getMethod() != ZipEntry.STORED && entry.getMethod() != ZipEntry.DEFLATED)
                        || !zip.canReadEntryData(entry) || !declared.add(key)) {
                    throw new IllegalArgumentException("插件包包含无效路径、符号链接、重复或不支持的条目");
                }
                String[] segments = key.split("/", -1);
                for (String segment : segments) {
                    if (segment.isEmpty() || segment.equals(".") || segment.equals("..")) {
                        throw new IllegalArgumentException("插件包条目必须使用包内相对路径");
                    }
                }
                if (!entry.isDirectory()) {
                    files.add(key);
                }
                CRC32 crc = new CRC32();
                long size = 0;
                try (InputStream input = zip.getInputStream(entry)) {
                    int count;
                    while ((count = input.read(buffer)) != -1) {
                        size += count;
                        total += count;
                        if (entry.isDirectory() && count > 0) {
                            throw new IllegalArgumentException("插件包目录条目含有文件数据");
                        }
                        // 按实际展开字节计数，避免仅依赖 ZIP 中可自行填写的长度。
                        if (total > MAX_EXPANDED_SIZE || (key.equals(MANIFEST) && size > MAX_MANIFEST_SIZE)) {
                            throw new IllegalArgumentException("插件包展开超过 256 MiB 或清单超过 256 KiB");
                        }
                        crc.update(buffer, 0, count);
                        if (key.equals(MANIFEST)) {
                            manifest.write(buffer, 0, count);
                        }
                    }
                }
                if (size != entry.getSize() || crc.getValue() != entry.getCrc()) {
                    throw new IllegalArgumentException("插件包条目内容校验失败：" + key);
                }
            }
            // 在有序路径中查找每个文件的首个子项，包含隐式目录且无需逐级分配父路径。
            for (String file : files) {
                String prefix = file + "/";
                String descendant = declared.ceiling(prefix);
                if (descendant != null && descendant.startsWith(prefix)) {
                    throw new IllegalArgumentException("插件包的文件与目录重名");
                }
            }
            return validateManifest(manifest.toByteArray(), files);
        } catch (JacksonException exception) {
            throw new IllegalArgumentException("插件清单 JSON 无效，请检查重复字段和多余内容", exception);
        } catch (IOException exception) {
            throw new IllegalArgumentException("插件 ZIP 内容损坏或文件名、清单不是有效的 UTF-8 文本", exception);
        }
    }

    /**
     * 按 SDK 规范校验清单，并核对宿主 API 版本及清单声明的入口。
     *
     * @param manifest 根目录清单的原始字节
     * @param files 实际存在的文件路径
     * @return 通过校验的清单
     * @throws CharacterCodingException 清单包含无效的 UTF-8 字节
     */
    private static JsonNode validateManifest(byte[] manifest, Set<String> files)
            throws CharacterCodingException {
        if (!files.contains(MANIFEST)) {
            throw new IllegalArgumentException("插件包根目录缺少 whim-plugin.json");
        }
        String json = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(manifest)).toString();
        JsonNode document = MAPPER.readTree(json);
        if (document == null || !document.isObject()) {
            throw new IllegalArgumentException("插件清单必须是 JSON 对象");
        }
        List<com.networknt.schema.Error> errors = SCHEMA.validate(document,
                context -> context.executionConfig(config -> config.locale(Locale.SIMPLIFIED_CHINESE)));
        if (!errors.isEmpty()) {
            throw new IllegalArgumentException("插件清单校验失败：" + errors.getFirst().getMessage());
        }
        PluginRuntimeType runtime = PluginRuntimeType.getRuntimeType(document.has("backendEntry"),
                document.path("frontendEntry").asString(""));
        if (files.stream().anyMatch(file -> file.startsWith("runtime/") || file.startsWith("db/")
                || file.toLowerCase(Locale.ROOT).endsWith(".sql"))) {
            throw new IllegalArgumentException("插件包不能包含运行脚本或数据库迁移，表结构须由宿主审核部署");
        }
        if (runtime.getApiVersion(document.get("supportedApiVersions").valueStream().map(JsonNode::decimalValue).toList()) == 0) {
            throw new IllegalArgumentException("插件必须支持平台 API 3");
        }
        if (document.has("frontendEntry") && !files.contains(document.get("frontendEntry").asString())) {
            throw new IllegalArgumentException("插件包缺少清单声明的前端入口");
        }
        if (document.has("backendEntry") && !files.contains("classes/"
                + document.get("backendEntry").asString().replace('.', '/') + ".class")) {
            throw new IllegalArgumentException("插件包 classes 目录缺少清单声明的 Java 入口类");
        }
        for (JsonNode mapper : document.path("mappers")) {
            if (!files.contains("classes/" + mapper.asString().replace('.', '/') + ".class")) {
                throw new IllegalArgumentException("插件包缺少声明的数据库映射接口");
            }
        }
        return document;
    }
}
