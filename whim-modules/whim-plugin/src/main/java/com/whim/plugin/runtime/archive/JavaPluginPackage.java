package com.whim.plugin.runtime.archive;

import com.whim.file.support.ImageThumbnailGenerator;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.apache.commons.codec.digest.DigestUtils;
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry;
import org.apache.commons.compress.archivers.zip.ZipFile;
import org.apache.commons.compress.utils.SeekableInMemoryByteChannel;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * @author Jince
 * @date 2026/12/22
 * @description 内置运行器的 Java 包快照。宿主仅校验元数据和字节，启用后才加载插件类。
 */
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class JavaPluginPackage {
    public static final long MAX_PACKAGE_SIZE = 64L * 1024 * 1024;
    private static final int MAX_LOGO_BYTES = 1024 * 1024;
    private static final String LOGO_FILE = "logo.png";
    private static final int MAX_ENTRIES = 1024;
    private static final int MAX_METADATA_BYTES = 256 * 1024;
    private static final long MAX_EXPANDED_BYTES = 128L * 1024 * 1024;
    private static final JsonMapper MAPPER = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY, DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .build();

    @Getter
    private final String digest;
    @Getter
    private final JsonNode manifest;
    @Getter
    private final JsonNode operations;
    @Getter
    private final JsonNode pages;
    @Getter
    private final JsonNode navigation;
    @Getter
    private final byte[] logo;
    @Getter
    private final Map<String, byte[]> resources;
    private final byte[] archive;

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
     * 只使用已核对摘要的同一份快照，避免检查后重新打开被替换的路径。
     *
     * @param path 本地插件归档
     * @param expectedDigest 调用方独立提供的归档摘要
     * @return 可用于启动的包快照
     * @throws IOException 归档读取失败
     */
    public static JavaPluginPackage read(Path path, String expectedDigest) throws IOException {
        if (!Files.isRegularFile(path) || Files.size(path) > MAX_PACKAGE_SIZE) {
            throw new IllegalArgumentException("请提供不超过 64 MiB 的普通 ZIP 文件");
        }
        byte[] archive;
        try (InputStream input = Files.newInputStream(path)) {
            archive = input.readNBytes((int) MAX_PACKAGE_SIZE + 1);
        }
        if (archive.length > MAX_PACKAGE_SIZE || !DigestUtils.sha256Hex(archive).equals(expectedDigest)) {
            throw new IllegalArgumentException("插件归档超过 64 MiB 或摘要不一致");
        }
        validateDirectorySize(archive);
        JsonNode manifest = null;
        byte[] logo = null;
        JsonNode operations = null;
        JsonNode pages = MAPPER.createObjectNode();
        JsonNode navigation = null;
        Map<String, byte[]> resources = new LinkedHashMap<>();
        int resourceBytes = 0;
        Set<String> names = new HashSet<>();
        Map<String, ZipEntry> localEntries = new LinkedHashMap<>();
        long expanded = 0;
        int mainJars = 0;
        int dependencies = 0;
        byte[] buffer = new byte[16384];
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(archive))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                String name = entry.getName();
                localEntries.put(name, entry);
                if (name.length() > 256 || !name.matches("[a-zA-Z0-9_@+.-]+(?:/[a-zA-Z0-9_@+.-]+)*/?")
                        || ("/" + name + "/").contains("/../") || ("/" + name + "/").contains("/./")
                        || !names.add(name.toLowerCase(Locale.ROOT)) || names.size() > MAX_ENTRIES) {
                    throw new IllegalArgumentException("插件包路径非法、重复或文件数量过多");
                }
                if (LOGO_FILE.equals(name)) {
                    // Logo 是安装元数据，不发布到运行站点，也不要求插件注册前端页面。
                    logo = zip.readNBytes(MAX_LOGO_BYTES + 1);
                    expanded += logo.length;
                    if (logo.length > MAX_LOGO_BYTES || expanded > MAX_EXPANDED_BYTES) {
                        throw new IllegalArgumentException("插件图片超过 1 MiB 或归档解压内容超过 128 MiB");
                    }
                    continue;
                }
                if ("whim-plugin.json".equals(name) || "registration.json".equals(name)) {
                    byte[] bytes = zip.readNBytes(MAX_METADATA_BYTES + 1);
                    if (bytes.length > MAX_METADATA_BYTES) {
                        throw new IllegalArgumentException("插件元数据超过 256 KiB");
                    }
                    expanded += bytes.length;
                    if (expanded > MAX_EXPANDED_BYTES) {
                        throw new IllegalArgumentException("插件解压内容超过 128 MiB");
                    }
                    JsonNode document = MAPPER.readTree(bytes);
                    if (document == null || !document.isObject()) {
                        throw new IllegalArgumentException("插件元数据必须是对象");
                    }
                    if ("whim-plugin.json".equals(name)) {
                        manifest = document;
                    } else {
                        operations = document.path("operations");
                        navigation = document.get("navigation");
                        pages = document.get("pages");
                    }
                    continue;
                }
                if (!entry.isDirectory()) {
                    if (name.matches("backend/[^/]+\\.jar")) {
                        mainJars++;
                    } else if (name.matches("backend/lib/[^/]+\\.jar")) {
                        dependencies++;
                    } else if (name.startsWith("frontend/") || name.startsWith("database/migration/")) {
                        boolean sql = name.startsWith("database/");
                        if (sql ? !name.matches("database/migration/V[1-9][0-9]{0,8}__[A-Za-z0-9_]+[.]sql")
                                : !name.matches("frontend/.+[.](js|mjs|css|json|png|jpg|jpeg|webp|gif|ico|woff|woff2|svg|avif|ttf)")) {
                            throw new IllegalArgumentException("插件资源类型或迁移脚本名称无效");
                        }
                        int limit = sql ? 1024 * 1024 : 8 * 1024 * 1024;
                        byte[] bytes = zip.readNBytes(limit + 1);
                        resourceBytes += bytes.length;
                        expanded += bytes.length;
                        if (bytes.length > limit || resourceBytes > 32 * 1024 * 1024 || expanded > MAX_EXPANDED_BYTES) {
                            throw new IllegalArgumentException("插件静态资源或迁移脚本过大");
                        }
                        resources.put(name, bytes);
                    } else {
                        throw new IllegalArgumentException("插件包包含未识别的文件");
                    }
                }
                // 不依赖压缩头中的长度，包括目录条目在内都按实际解压量计费。
                int count;
                while ((count = zip.read(buffer)) != -1) {
                    expanded += count;
                    if (expanded > MAX_EXPANDED_BYTES) {
                        throw new IllegalArgumentException("插件解压内容超过 128 MiB");
                    }
                }
            }
        }
        // 与本地文件头逐一核对中央目录，避免截断、链接或同包不同解析方式产生歧义。
        try (ZipFile directory = ZipFile.builder().setSeekableByteChannel(new SeekableInMemoryByteChannel(archive))
                .setMaxNumberOfDisks(1).setUseUnicodeExtraFields(false).get()) {
            Enumeration<ZipArchiveEntry> entries = directory.getEntries();
            while (entries.hasMoreElements()) {
                ZipArchiveEntry entry = entries.nextElement();
                ZipEntry local = localEntries.remove(entry.getName());
                if (local == null || entry.isUnixSymlink() || !directory.canReadEntryData(entry)
                        || entry.getCrc() != local.getCrc() || entry.getSize() != local.getSize()
                        || entry.getMethod() != local.getMethod()) {
                    throw new IllegalArgumentException("插件包目录与实际条目不一致或包含链接");
                }
            }
        }
        if (!localEntries.isEmpty() || mainJars != 1 || dependencies > 64 || manifest == null
                || !manifest.path("pluginId").asString("").matches("[a-z][a-zA-Z0-9]{0,63}")
                || !manifest.path("version").asString("").matches("[0-9]{1,9}\\.[0-9]{1,9}\\.[0-9]{1,9}")
                || manifest.path("backendEntry").asString("").length() > 256
                || !manifest.path("backendEntry").asString("").matches("(?:[a-zA-Z_]\\w*\\.)+[a-zA-Z_]\\w*")
                || operations == null || !operations.isObject() || operations.isEmpty() || operations.size() > 128) {
            throw new IllegalArgumentException("请检查插件标识、版本、后端入口、业务 JAR、私有依赖和操作注册表");
        }
        Set<String> routes = new HashSet<>();
        for (Map.Entry<String, JsonNode> item : operations.properties()) {
            String method = item.getValue().path("method").asString("");
            String route = item.getValue().path("path").asString("");
            if (!item.getKey().matches("[a-z][a-zA-Z0-9]{0,63}") || !Set.of("GET", "POST", "PUT", "DELETE", "PATCH").contains(method)
                    || !route.matches("(?:/[a-z][a-zA-Z0-9]{0,63}){1,16}") || !routes.add(method + " " + route)) {
                throw new IllegalArgumentException("插件操作名称、请求方法或路由不合法，路由不能重复");
            }
        }
        if (navigation == null || !navigation.isObject() || pages == null || !pages.isObject() || pages.size() > 32
                || pages.isEmpty() && resources.keySet().stream().anyMatch(name -> name.startsWith("frontend/"))) {
            throw new IllegalArgumentException("请使用当前工具登记 navigation 和 pages，每个插件最多 32 个页面");
        }
        if (!pages.isEmpty() && !resources.containsKey("frontend/style.css")) {
            throw new IllegalArgumentException("插件缺少原生页面模块或样式，请使用新版前端 SDK 重新打包");
        }
        for (Map.Entry<String, JsonNode> item : pages.properties()) {
            JsonNode page = item.getValue();
            String entry = page.path("entry").asString("");
            JsonNode allowed = page.path("operations");
            if (!item.getKey().matches("[a-z][a-zA-Z0-9]{0,63}")
                    || !entry.matches("frontend/(?:[a-zA-Z0-9_-]+/)*[a-zA-Z0-9_-]+[.]js")
                    || !resources.containsKey(entry) || resources.get(entry).length == 0 || !allowed.isArray()
                    || allowed.isEmpty() || allowed.size() > operations.size()) {
                throw new IllegalArgumentException("插件页面入口缺失或操作清单无效");
            }
            Set<String> codes = new HashSet<>();
            for (JsonNode code : allowed) {
                if (!code.isString() || !operations.has(code.asString()) || !codes.add(code.asString())) {
                    throw new IllegalArgumentException("插件页面引用了未登记或重复的操作");
                }
            }
        }
        return new JavaPluginPackage(expectedDigest, manifest, operations, pages, navigation, logo, Map.copyOf(resources), archive);
    }

    /**
     * 在归档库为中央目录分配对象前限制其内存开销。插件只接收单卷普通 ZIP。
     *
     * @param archive 已核对摘要的归档
     */
    private static void validateDirectorySize(byte[] archive) {
        ByteBuffer zip = ByteBuffer.wrap(archive).order(ByteOrder.LITTLE_ENDIAN);
        // 标准结束记录占 22 字节，末尾注释的长度由一个无符号短整数表示。
        int minimum = Math.max(0, archive.length - 22 - 65535);
        for (int end = archive.length - 22; end >= minimum; end--) {
            if (zip.getInt(end) != 0x06054b50) {
                continue;
            }
            int count = Short.toUnsignedInt(zip.getShort(end + 10));
            int length = zip.getInt(end + 12);
            int start = zip.getInt(end + 16);
            // 拒绝 ZIP64 和分卷，避免由另一份目录记录重新指定偏移或条目数。
            if (end + 22 + Short.toUnsignedInt(zip.getShort(end + 20)) != archive.length
                    || zip.getInt(end + 4) != 0 || count < 1 || count > MAX_ENTRIES
                    || Short.toUnsignedInt(zip.getShort(end + 8)) != count
                    || length < 46 * count || length > 1024 * 1024 || start < 0 || start != end - length
                    || end >= 20 && zip.getInt(end - 20) == 0x07064b50) {
                throw new IllegalArgumentException("插件包中央目录无效或超过限制");
            }
            return;
        }
        throw new IllegalArgumentException("插件包缺少 ZIP 结束记录");
    }

    /**
     * 只写入固定命名的业务文件，不使用上传路径创建目录或拼接启动参数。
     *
     * @param directory 本次类加载器的临时目录
     * @throws IOException 写入或解压失败
     */
    public void stage(Path directory) throws IOException {
        Path backend = Files.createDirectory(directory.resolve("backend"));
        int index = 0;
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(archive))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                String name = entry.getName();
                if (!entry.isDirectory() && name.startsWith("backend/")) {
                    String target = name.startsWith("backend/lib/") ? "dependency-" + index++ + ".jar" : "plugin.jar";
                    try (OutputStream output = Files.newOutputStream(backend.resolve(target))) {
                        zip.transferTo(output);
                    }
                }
            }
        }
    }
}
