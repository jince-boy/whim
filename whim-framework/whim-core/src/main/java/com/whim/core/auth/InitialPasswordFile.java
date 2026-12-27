package com.whim.core.auth;

import com.whim.core.exception.ServiceException;
import com.whim.core.utils.BCryptUtils;
import com.whim.core.utils.RandomStringUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermissions;

/**
 * @author Jince
 * @date 2026/12/26
 * @description 在部署私有目录保存首次登录的临时密码，业务层只接收密码摘要。
 */
@Slf4j
@RequiredArgsConstructor
public final class InitialPasswordFile {
    private final Path directory;

    /**
     * 为已锁定且尚未初始化的账号生成临时密码，文件写入成功后返回密码摘要。
     *
     * @param userId 管理员账号编号
     * @return 可直接保存的 BCrypt 密码摘要
     */
    public String createInitialPassword(Long userId) {
        String password = RandomStringUtils.randomAlphaNumeric(32);
        String hash = BCryptUtils.encode(password);
        writeInitialPassword(getPasswordFile(userId), password);
        return hash;
    }

    /**
     * 将首次登录密码写入指定的私有文件，允许各应用使用各自的密码摘要协议。
     *
     * @param target 临时凭据文件路径
     * @param password 首次登录密码
     */
    public static void writeInitialPassword(Path target, String password) {
        Path passwordFile = target.toAbsolutePath().normalize();
        Path directory = passwordFile.getParent();
        try {
            // 新建的凭据目录仅允许所属账号访问，不修改已有挂载目录的权限。
            boolean posix = directory.getFileSystem().supportedFileAttributeViews().contains("posix");
            if (posix) {
                Files.createDirectories(directory,
                        PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")));
            } else {
                Files.createDirectories(directory);
            }
            // 在同一目录中先完整写入再替换，支持 POSIX 权限时只允许文件所有者读写。
            Path temporary = posix
                    ? Files.createTempFile(directory, ".initial-", ".tmp",
                            PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")))
                    : Files.createTempFile(directory, ".initial-", ".tmp");
            try {
                Files.writeString(temporary, password);
                Files.move(temporary, passwordFile, StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(temporary);
            }
            log.info("管理员首次登录凭据已写入私有文件，路径={}", passwordFile);
        } catch (IOException exception) {
            throw new ServiceException("无法写入管理员临时凭据，请检查目录权限，路径=" + directory, exception);
        }
    }

    /**
     * 清理改密后已失效的临时凭据，文件清理失败不影响后续会话撤销。
     *
     * @param userId 已完成首次改密的管理员编号
     */
    public void deleteInitialPassword(Long userId) {
        Path target = getPasswordFile(userId);
        try {
            Files.deleteIfExists(target);
        } catch (IOException exception) {
            log.warn("临时凭据已失效，请清理文件，路径={}", target);
        }
    }

    /**
     * 定位账号首次登录时使用的凭据文件。
     *
     * @param userId 管理员账号编号
     * @return 私有目录中的凭据文件路径
     */
    private Path getPasswordFile(Long userId) {
        return directory.resolve("initial-admin-" + userId + ".txt");
    }
}
