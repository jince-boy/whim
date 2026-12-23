package com.whim.plugin.support;

import com.networknt.schema.Schema;
import com.networknt.schema.SchemaLocation;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import com.whim.file.support.ImageThumbnailGenerator;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import lombok.Value;
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry;
import org.apache.commons.compress.archivers.zip.ZipFile;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.ByteArrayInputStream;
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
    public static final int MAX_MANIFEST_SIZE = 256 * 1024;
    public static final int MAX_LOGO_BYTES = 1024 * 1024;
    public static final String LOGO_FILE = "logo.png";
    private static final String MANIFEST = "whim-plugin.json";
    private static final JsonMapper MAPPER = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY, DeserializationFeature.FAIL_ON_TRAILING_TOKENS,
                    DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
            .build();
    private static final Schema SCHEMA = SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_7)
            .getSchema(SchemaLocation.of("classpath:META-INF/whim/plugin-manifest-v2.schema.json"));

    /**
     * 读取宿主菜单使用的图标名，与插件展示图片独立。
     *
     * @param document 插件清单或市场条目
     * @return Lucide 图标名称，未指定时为空
     */
    public static String getPluginIcon(JsonNode document) {
        JsonNode icon = document.get("icon");
        if (icon == null) {
            return null;
        }
        if (!icon.isString() || icon.asString().length() > 64
                || !icon.asString().matches("[a-z][a-z0-9]*(?:-[a-z0-9]+)*")) {
            throw new IllegalArgumentException("菜单图标请填写 Lucide 名称，插件图片请使用包根目录的 logo.png");
        }
        return icon.asString();
    }

    /**
     * 校验图片签名并复用宿主的尺寸和解码限制，仅向后台返回重新编码的 PNG。
     *
     * @param source 安装包内的原始图片字节，未提供时为空
     * @return 等比缩放后的 PNG 缩略图，未提供时为空
     */
    public static byte[] getLogoThumbnail(byte[] source) {
        if (source == null) {
            return null;
        }
        if (source.length < Long.BYTES || source.length > MAX_LOGO_BYTES
                || ByteBuffer.wrap(source).getLong() != 0x89504E470D0A1A0AL) {
            throw new IllegalArgumentException("插件 logo.png 必须是不超过 1 MiB 的 PNG 图片");
        }
        byte[] thumbnail = ImageThumbnailGenerator.generateThumbnail(new ByteArrayInputStream(source), 104, 104);
        if (thumbnail.length == 0 || thumbnail.length > 65535) {
            throw new IllegalArgumentException("插件 logo.png 无法生成缩略图，请检查图片内容和尺寸");
        }
        return thumbnail;
    }

    /**
     * @author Jince
     * @date 2026/12/23
     * @description 已核验的声明式安装包，图片独立于传给运行器的清单。
     */
    @Value
    public static class LegacyPackage {
        JsonNode manifest;
        byte[] logo;
    }

    /**
     * 校验声明式归档的清单和可选图片，不允许携带其他资源。
     *
     * @param path 本次上传独占的临时 ZIP 文件
     * @return 通过 SDK 校验的清单和可选图片
     */
    public static LegacyPackage readLegacyPackage(Path path) {
        try (java.util.zip.ZipFile index = new java.util.zip.ZipFile(path.toFile())) {
            // 先读取中央目录的条目数量，避免为不需要的类、依赖和脚本建立对象。
            if (index.getEntry(MANIFEST) == null || index.size() != (index.getEntry(LOGO_FILE) == null ? 1 : 2)) {
                throw new IllegalArgumentException("声明式安装包只允许根目录的 whim-plugin.json 和可选的 logo.png");
            }
        } catch (IOException exception) {
            throw new IllegalArgumentException("无法读取 ZIP 中央目录，请重新打包", exception);
        }
        try (ZipFile zip = ZipFile.builder().setPath(path).setMaxNumberOfDisks(1).setUseUnicodeExtraFields(false).get()) {
            byte[] bytes = readPackageEntry(zip, MANIFEST, MAX_MANIFEST_SIZE);
            String json = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
            JsonNode document = MAPPER.readTree(json);
            if (document == null || !document.isObject()) {
                throw new IllegalArgumentException("插件清单必须是 JSON 对象");
            }
            validatePolicy(document);
            byte[] logo = zip.getEntry(LOGO_FILE) == null ? null : readPackageEntry(zip, LOGO_FILE, MAX_LOGO_BYTES);
            return new LegacyPackage(document, logo);
        } catch (JacksonException exception) {
            throw new IllegalArgumentException("插件清单 JSON 无效，请检查重复字段和多余内容", exception);
        } catch (IOException exception) {
            throw new IllegalArgumentException("插件 ZIP 内容损坏或清单不是有效的 UTF-8 文本", exception);
        }
    }

    /**
     * 限制单个条目的实际展开量并核对完整性，避免只信任压缩头声明的大小。
     *
     * @param zip 已核对目录的归档
     * @param name 固定的根目录文件名
     * @param limit 最大展开字节数
     * @return 校验通过的条目内容
     * @throws IOException 读取归档或解码名称失败
     */
    private static byte[] readPackageEntry(ZipFile zip, String name, int limit) throws IOException {
        ZipArchiveEntry entry = zip.getEntry(name);
        if (entry == null || entry.isUnixSymlink() || !zip.canReadEntryData(entry)
                || !name.equals(StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(entry.getRawName())).toString())
                || entry.getMethod() != ZipEntry.STORED && entry.getMethod() != ZipEntry.DEFLATED) {
            throw new IllegalArgumentException("插件包条目名称、类型或压缩方式不受支持");
        }
        try (InputStream input = zip.getInputStream(entry)) {
            byte[] bytes = input.readNBytes(limit + 1);
            CRC32 crc = new CRC32();
            crc.update(bytes);
            if (bytes.length > limit || bytes.length != entry.getSize() || crc.getValue() != entry.getCrc()) {
                throw new IllegalArgumentException("插件包条目超过大小限制或校验失败：" + name);
            }
            return bytes;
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
