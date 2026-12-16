package com.whim.plugin.support;

import com.networknt.schema.Schema;
import com.networknt.schema.SchemaLocation;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry;
import org.apache.commons.compress.archivers.zip.ZipFile;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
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
    private static final int MAX_MANIFEST_SIZE = 256 * 1024;
    private static final String MANIFEST = "whim-plugin.json";
    private static final JsonMapper MAPPER = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY, DeserializationFeature.FAIL_ON_TRAILING_TOKENS,
                    DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
            .build();
    private static final Schema SCHEMA = SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_7)
            .getSchema(SchemaLocation.of("classpath:META-INF/whim/plugin-manifest-v2.schema.json"));

    /**
     * 校验归档完整性并读取根目录清单，整个过程只读取字节。
     *
     * @param path 本次上传独占的临时 ZIP 文件
     * @return 通过 SDK 规范和本机 API 版本校验的清单
     */
    public static JsonNode readManifest(Path path) {
        try (java.util.zip.ZipFile index = new java.util.zip.ZipFile(path.toFile())) {
            // 先读取中央目录的条目数量，避免为不需要的类、依赖和脚本建立对象。
            if (index.size() != 1 || index.getEntry(MANIFEST) == null) {
                throw new IllegalArgumentException("API 4 插件包只能包含根目录的 whim-plugin.json，禁止携带代码或其他资源");
            }
        } catch (IOException exception) {
            throw new IllegalArgumentException("无法读取 ZIP 中央目录，请重新打包", exception);
        }
        try (ZipFile zip = ZipFile.builder().setPath(path).setMaxNumberOfDisks(1).setUseUnicodeExtraFields(false).get()) {
            ZipArchiveEntry entry = zip.getEntry(MANIFEST);
            if (entry == null || entry.isUnixSymlink() || !zip.canReadEntryData(entry)
                    || !MANIFEST.equals(StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(entry.getRawName())).toString())
                    || entry.getMethod() != ZipEntry.STORED && entry.getMethod() != ZipEntry.DEFLATED) {
                throw new IllegalArgumentException("插件包清单名称、类型或压缩方式不受支持");
            }
            byte[] bytes;
            try (InputStream input = zip.getInputStream(entry)) {
                // 同时限制实际展开长度和校验摘要，不能仅信任 ZIP 中自行填写的尺寸。
                bytes = input.readNBytes(MAX_MANIFEST_SIZE + 1);
            }
            CRC32 crc = new CRC32();
            crc.update(bytes);
            if (bytes.length > MAX_MANIFEST_SIZE || bytes.length != entry.getSize() || crc.getValue() != entry.getCrc()) {
                throw new IllegalArgumentException("插件清单超过 256 KiB 或内容校验失败");
            }
            String json = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
            JsonNode document = MAPPER.readTree(json);
            if (document == null || !document.isObject()) {
                throw new IllegalArgumentException("插件清单必须是 JSON 对象");
            }
            validatePolicy(document);
            return document;
        } catch (JacksonException exception) {
            throw new IllegalArgumentException("插件清单 JSON 无效，请检查重复字段和多余内容", exception);
        } catch (IOException exception) {
            throw new IllegalArgumentException("插件 ZIP 内容损坏或清单不是有效的 UTF-8 文本", exception);
        }
    }

    /**
     * 在安装、启用和每次请求的宿主入口执行同一份封闭清单校验。
     *
     * @param document 安装清单
     */
    public static void validatePolicy(JsonNode document) {
        if (!document.path("manifestVersion").isIntegralNumber() || document.path("manifestVersion").asInt() != 2) {
            throw new IllegalArgumentException("旧版插件不能启用，请使用 API 4 声明式安装包");
        }
        List<com.networknt.schema.Error> errors = SCHEMA.validate(document,
                context -> context.executionConfig(config -> config.locale(Locale.SIMPLIFIED_CHINESE)));
        if (!errors.isEmpty()) {
            throw new IllegalArgumentException("插件清单校验失败：" + errors.getFirst().getMessage());
        }
    }
}
