package com.whim.plugin.runtime;

import com.sun.jna.Function;
import com.sun.jna.Memory;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.Structure;
import com.sun.jna.WString;
import com.sun.jna.platform.win32.Advapi32;
import com.sun.jna.platform.win32.Advapi32Util;
import com.sun.jna.platform.win32.Kernel32;
import com.sun.jna.platform.win32.WinBase;
import com.sun.jna.platform.win32.WinDef.DWORD;
import com.sun.jna.platform.win32.WinNT;
import com.sun.jna.platform.win32.WinNT.HANDLE;
import com.sun.jna.platform.win32.WinNT.HANDLEByReference;
import com.sun.jna.ptr.IntByReference;
import com.sun.jna.ptr.PointerByReference;
import com.whim.core.utils.IdUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * @author Jince
 * @date 2026/12/16
 * @description 使用无网络能力的 Windows AppContainer 和作业对象约束单个 Java 进程。
 */
@Slf4j
final class WindowsPluginSandbox implements AutoCloseable {
    private static final Kernel32 SYSTEM = Kernel32.INSTANCE;
    private static final int SECURITY_CAPABILITIES = 0x20009;
    private static final int HANDLE_LIST = 0x20002;
    private static final int JOB_LIST = 0x2000D;
    private static final int EXTENDED_STARTUPINFO_PRESENT = 0x80000;
    private static final int CREATE_NO_WINDOW = 0x08000000;
    private static final int CREATE_UNICODE_ENVIRONMENT = 0x400;
    private final List<HANDLE> handles = new ArrayList<>();
    private final WString profile = new WString("Whim.Plugin." + IdUtils.uuid32());
    private final Pointer identity;
    private String runtimePath;

    /**
     * 为本次启动创建独有的临时包身份，进程退出后删除配置。
     *
     * @throws IOException 系统无法提供隔离身份
     */
    WindowsPluginSandbox() throws IOException {
        PointerByReference sid = new PointerByReference();
        if (Native.POINTER_SIZE != 8) {
            throw new IOException("Windows 插件隔离要求 64 位 Java");
        }
        int result = Function.getFunction("userenv", "CreateAppContainerProfile")
                .invokeInt(new Object[]{profile, profile, profile, null, 0, sid});
        if (result != 0) {
            throw new IOException("无法创建 64 位 Windows 插件隔离身份，错误码=" + result);
        }
        identity = sid.getValue();
    }

    /**
     * 在宿主写入文件之前设置可继承的只读权限，不改动用户原有 Java 目录的权限。
     *
     * @param directory 本次新建的目录
     * @param sharedRuntime 是否仅存放公共 Java 运行文件
     * @throws IOException 权限设置失败
     */
    void allowRead(Path directory, boolean sharedRuntime) throws IOException {
        String sid = sharedRuntime ? "S-1-15-2-1" : Advapi32Util.convertSidToStringSid(new WinNT.PSID(identity));
        HANDLEByReference token = new HANDLEByReference();
        require(Advapi32.INSTANCE.OpenProcessToken(SYSTEM.GetCurrentProcess(), WinNT.TOKEN_QUERY, token), "读取宿主身份");
        String owner;
        try {
            owner = Advapi32Util.getTokenAccount(token.getValue()).sidString;
        } finally {
            SYSTEM.CloseHandle(token.getValue());
        }
        String permissions = "D:P(A;OICI;FA;;;" + owner + ")(A;OICI;FRFX;;;" + sid + ")";
        PointerByReference descriptor = new PointerByReference();
        require(Function.getFunction("advapi32", "ConvertStringSecurityDescriptorToSecurityDescriptorW")
                .invokeInt(new Object[]{new WString(permissions), 1, descriptor, null}) != 0, "构造目录访问权限");
        try {
            require(Advapi32.INSTANCE.SetFileSecurity(directory.toString(), 0x80000004, descriptor.getValue()),
                    "限制运行目录访问");
        } finally {
            SYSTEM.LocalFree(descriptor.getValue());
        }
    }

    /**
     * 创建带白名单句柄、作业对象和空能力集的进程。所有限制在执行第一条指令之前生效。
     *
     * @param directory 只读工作目录
     * @param java 运行时可执行文件
     * @param options 宿主固定的启动选项
     * @return 由宿主持有管道和作业对象的进程
     * @throws IOException 创建进程失败
     */
    PluginProcess start(Path directory, Path java, List<String> options) throws IOException {
        // 给 JDK 使用仅指向只读运行目录的临时设备名，避免为解析安全策略而枚举用户主目录。
        require(SYSTEM.DefineDosDevice(8, profile.toString(), java.getParent().getParent().toString()), "映射只读运行目录");
        runtimePath = java.getParent().getParent().toString();
        options.addFirst("-Djava.home=\\\\.\\" + profile);
        HANDLEByReference childInput = new HANDLEByReference();
        HANDLEByReference childOutput = new HANDLEByReference();
        HANDLEByReference parentInput = new HANDLEByReference();
        HANDLEByReference parentOutput = new HANDLEByReference();
        createPipe(childInput, parentOutput);
        createPipe(parentInput, childOutput);
        require(SYSTEM.SetHandleInformation(parentOutput.getValue(), 1, 0)
                && SYSTEM.SetHandleInformation(parentInput.getValue(), 1, 0), "限制管道继承");

        HANDLE job = new HANDLE(Function.getFunction("kernel32", "CreateJobObjectW")
                .invokePointer(new Object[]{null, null}));
        require(job.getPointer() != null, "创建插件作业");
        handles.add(job);
        // 64 位 JOBOBJECT_EXTENDED_LIMIT_INFORMATION，禁止派生进程并在宿主退出时终止整个作业。
        try (Memory limits = new Memory(144)) {
            limits.clear();
            limits.setInt(16, 0x2000 | 0x100 | 0x8);
            limits.setInt(40, 1);
            limits.setLong(112, 640L * 1024 * 1024);
            require(Function.getFunction("kernel32", "SetInformationJobObject")
                    .invokeInt(new Object[]{job, 9, limits, (int) limits.size()}) != 0, "设置作业限制");
        }
        // 将整个作业的 CPU 硬上限约束在一颗逻辑处理器的份额以内。
        try (Memory cpu = new Memory(8)) {
            cpu.setInt(0, 0x1 | 0x4);
            cpu.setInt(4, Math.max(1, 10000 / Runtime.getRuntime().availableProcessors()));
            require(Function.getFunction("kernel32", "SetInformationJobObject")
                    .invokeInt(new Object[]{job, 15, cpu, (int) cpu.size()}) != 0, "设置作业 CPU 限制");
        }
        WinBase.PROCESS_INFORMATION process = new WinBase.PROCESS_INFORMATION();
        Function initialize = Function.getFunction("kernel32", "InitializeProcThreadAttributeList");
        // Windows 创建隔离配置时需要这些路径，系统将用户目录和临时目录重定向到本次包身份。
        String environment = "LOCALAPPDATA=" + System.getenv("LOCALAPPDATA") + "\0SystemRoot=" + System.getenv("SystemRoot")
                + "\0TEMP=" + directory + "\0TMP=" + directory + "\0USERPROFILE=" + System.getenv("USERPROFILE") + "\0\0";
        try (Memory size = new Memory(8);
             Memory capabilities = new Memory(24);
             Memory pipes = new Memory(16);
             Memory jobs = new Memory(8);
             Memory variables = new Memory((long) environment.length() * Native.WCHAR_SIZE)) {
            initialize.invokeInt(new Object[]{null, 3, 0, size});
            try (Memory attributes = new Memory(size.getLong(0))) {
                require(initialize.invokeInt(new Object[]{attributes, 3, 0, size}) != 0, "初始化进程属性");
                try {
                    capabilities.clear();
                    capabilities.setPointer(0, identity);
                    pipes.setPointer(0, childInput.getValue().getPointer());
                    pipes.setPointer(8, childOutput.getValue().getPointer());
                    jobs.setPointer(0, job.getPointer());
                    setAttribute(attributes, SECURITY_CAPABILITIES, capabilities);
                    setAttribute(attributes, HANDLE_LIST, pipes);
                    setAttribute(attributes, JOB_LIST, jobs);
                    variables.write(0, environment.toCharArray(), 0, environment.length());
                    StartupInfo startup = new StartupInfo();
                    startup.cb = new DWORD(startup.size());
                    startup.attributes = attributes;
                    startup.dwFlags = WinBase.STARTF_USESTDHANDLES;
                    startup.hStdInput = childInput.getValue();
                    startup.hStdOutput = childOutput.getValue();
                    String command = "\"" + java + "\" " + String.join(" ", options);
                    DWORD flags = new DWORD(EXTENDED_STARTUPINFO_PRESENT | CREATE_NO_WINDOW | CREATE_UNICODE_ENVIRONMENT);
                    require(SYSTEM.CreateProcessW(java.toString(), Native.toCharArray(command), null, null, true,
                            flags, variables, directory.toString(), startup, process), "启动受限 Java 进程");
                } finally {
                    Function.getFunction("kernel32", "DeleteProcThreadAttributeList").invokeVoid(new Object[]{attributes});
                }
            }
        }
        SYSTEM.CloseHandle(process.hThread);
        handles.add(process.hProcess);
        // 父进程不能保留子端副本，否则子进程异常退出后读管道不会收到 EOF。
        for (HANDLE child : List.of(childInput.getValue(), childOutput.getValue())) {
            handles.remove(child);
            SYSTEM.CloseHandle(child);
        }
        ProcessHandle handle = ProcessHandle.of(process.dwProcessId.longValue())
                .orElseThrow(() -> new IOException("插件 Java 进程启动后立即退出"));
        return new PluginProcess(handle, directory, new PipeInput(parentInput.getValue()),
                new PipeOutput(parentOutput.getValue()), this::close);
    }

    /**
     * 创建匿名管道并登记两个端点，启动失败时统一释放。
     *
     * @param read 读端
     * @param write 写端
     * @throws IOException 创建管道失败
     */
    private void createPipe(HANDLEByReference read, HANDLEByReference write) throws IOException {
        WinBase.SECURITY_ATTRIBUTES security = new WinBase.SECURITY_ATTRIBUTES();
        security.bInheritHandle = true;
        require(SYSTEM.CreatePipe(read, write, security, 0), "创建进程管道");
        handles.add(read.getValue());
        handles.add(write.getValue());
    }

    /**
     * 将隔离设置写入系统启动属性。
     *
     * @param attributes 进程属性列表
     * @param key Windows 属性编号
     * @param value 属性内容
     * @throws IOException 系统拒绝启动属性
     */
    private void setAttribute(Pointer attributes, int key, Memory value) throws IOException {
        require(Function.getFunction("kernel32", "UpdateProcThreadAttribute")
                .invokeInt(new Object[]{attributes, 0, (long) key, value, value.size(), null, null}) != 0,
                "设置插件隔离属性 " + key);
    }

    /**
     * 任一系统安全设置失败时拒绝启动。
     *
     * @param success 系统调用结果
     * @param operation 操作名称
     * @throws IOException 系统操作失败
     */
    private static void require(boolean success, String operation) throws IOException {
        if (!success) {
            throw new IOException(operation + "失败，Windows 错误码=" + Native.getLastError());
        }
    }

    /**
     * 关闭作业对象、管道和临时包身份。
     */
    @Override
    public void close() {
        handles.reversed().forEach(SYSTEM::CloseHandle);
        handles.clear();
        if (runtimePath != null && !SYSTEM.DefineDosDevice(8 | 2 | 4, profile.toString(), runtimePath)) {
            log.warn("移除插件运行目录映射失败，错误码={}", Native.getLastError());
        }
        Function.getFunction("advapi32", "FreeSid").invokePointer(new Object[]{identity});
        int result = Function.getFunction("userenv", "DeleteAppContainerProfile").invokeInt(new Object[]{profile});
        if (result != 0) {
            log.warn("回收插件临时应用身份失败，错误码={}", result);
        }
    }

    /**
     * @author Jince
     * @date 2026/12/16
     * @description Windows STARTUPINFOEX 的扩展属性指针。
     */
    @Structure.FieldOrder("attributes")
    public static final class StartupInfo extends WinBase.STARTUPINFO {
        public Pointer attributes;
    }

    /**
     * @author Jince
     * @date 2026/12/16
     * @description 读取匿名管道，进程退出时转换为流结束信号。
     */
    @RequiredArgsConstructor
    private static final class PipeInput extends InputStream {
        private final HANDLE handle;

        /**
         * 读取单个字节。
         *
         * @return 字节或流结束标记
         * @throws IOException 管道异常
         */
        @Override
        public int read() throws IOException {
            byte[] value = new byte[1];
            return read(value, 0, 1) < 0 ? -1 : Byte.toUnsignedInt(value[0]);
        }

        /**
         * 读取当前可用的管道字节。
         *
         * @param bytes 目标数组
         * @param offset 起始位置
         * @param length 最大读取长度
         * @return 实际读取长度或流结束标记
         * @throws IOException 管道异常
         */
        @Override
        public int read(byte[] bytes, int offset, int length) throws IOException {
            byte[] buffer = offset == 0 ? bytes : new byte[Math.min(length, 65536)];
            IntByReference count = new IntByReference();
            if (!SYSTEM.ReadFile(handle, buffer, Math.min(length, buffer.length), count, null)) {
                if (Native.getLastError() == 109) {
                    return -1;
                }
                throw new IOException("读取插件管道失败");
            }
            if (offset != 0) {
                System.arraycopy(buffer, 0, bytes, offset, count.getValue());
            }
            return count.getValue();
        }
    }

    /**
     * @author Jince
     * @date 2026/12/16
     * @description 将宿主请求写入匿名管道。
     */
    @RequiredArgsConstructor
    private static final class PipeOutput extends OutputStream {
        private final HANDLE handle;

        /**
         * 写入单个字节。
         *
         * @param value 字节值
         * @throws IOException 管道异常
         */
        @Override
        public void write(int value) throws IOException {
            write(new byte[]{(byte) value});
        }

        /**
         * 写入完整的一段消息。
         *
         * @param bytes 消息数组
         * @param offset 起始位置
         * @param length 字节数
         * @throws IOException 管道异常
         */
        @Override
        public void write(byte[] bytes, int offset, int length) throws IOException {
            IntByReference count = new IntByReference();
            byte[] buffer = offset == 0 ? bytes : Arrays.copyOfRange(bytes, offset, offset + length);
            require(SYSTEM.WriteFile(handle, buffer, length, count, null) && count.getValue() == length,
                    "写入插件管道");
        }
    }
}
