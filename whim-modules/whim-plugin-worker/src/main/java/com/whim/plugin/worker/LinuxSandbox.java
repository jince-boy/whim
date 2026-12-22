package com.whim.plugin.worker;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

import java.io.IOException;
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.BitSet;
import java.util.List;

import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_INT;
import static java.lang.foreign.ValueLayout.JAVA_LONG;

/**
 * @author Jince
 * @date 2026/12/16
 * @description 在受信启动阶段应用 Landlock 文件规则，重新执行同一 JVM 后对全部线程加载系统调用白名单。
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class LinuxSandbox {
    private static final Linker LINKER = Linker.nativeLinker();
    private static final SymbolLookup LIBC = LINKER.defaultLookup();
    private static final long CREATE_RULESET = 444;
    private static final long ADD_RULE = 445;
    private static final long RESTRICT_SELF = 446;
    private static final int ALLOW = 0x7fff0000;
    private static final int DENY = 0x00050001;
    private static final int NOT_IMPLEMENTED = 0x00050026;

    /**
     * 宿主不允许传入插件启动参数。首阶段替换进程映像，确保所有 JVM 后台线程继承文件约束。
     *
     * @param arguments 可信启动阶段标记
     * @throws IOException 内核或系统库不满足隔离要求
     */
    static void restrictProcess(String[] arguments) throws IOException {
        try (Arena arena = Arena.ofConfined()) {
            if (arguments.length == 0) {
                restrictFiles(arena);
                throw new IOException("未能切换到插件受限进程");
            }
            if (arguments.length != 1 || !"isolated".equals(arguments[0])) {
                throw new IOException("插件启动阶段无效");
            }
            // JDK 在首次初始化网络类时探测内核能力。只在可信启动阶段完成探测，
            // 不保留套接字，后续插件仍不能执行 socket、connect 或 bind。
            try (java.net.Socket probe = new java.net.Socket()) {
                probe.supportedOptions();
            }
            restrictSystemCalls(arena);
        }
    }

    /**
     * 只允许读取当前进程的安装文件、Java 运行文件及系统动态库，不开放用户目录、宿主应用或网络凭据。
     *
     * @param arena 本次启动使用的本地内存
     * @throws IOException 文件隔离或进程切换失败
     */
    private static void restrictFiles(Arena arena) throws IOException {
        String architecture = System.getProperty("os.arch");
        if (!List.of("amd64", "aarch64").contains(architecture)) {
            throw new IOException("该 Linux 架构尚不支持插件隔离");
        }
        Path home = Path.of(System.getProperty("java.home")).toRealPath();
        String[] arguments = ProcessHandle.current().info().arguments().orElseThrow();
        MemorySegment command = arena.allocate(ADDRESS, arguments.length + 3);
        MemorySegment java = arena.allocateFrom(home.resolve("bin/java").toString());
        command.setAtIndex(ADDRESS, 0, java);
        for (int index = 0; index < arguments.length; index++) {
            command.setAtIndex(ADDRESS, index + 1, arena.allocateFrom(arguments[index]));
        }
        command.setAtIndex(ADDRESS, arguments.length + 1, arena.allocateFrom("isolated"));
        // 设置父进程退出信号，禁止提权并限制描述符和虚拟地址空间。
        call(LIBC, "prctl", JAVA_INT, 1, 9L, 0L, 0L, 0L);
        call(LIBC, "prctl", JAVA_INT, 38, 1L, 0L, 0L, 0L);
        call(LIBC, "setrlimit", JAVA_INT, 7, arena.allocateFrom(JAVA_LONG, 512L, 512L));
        call(LIBC, "setrlimit", JAVA_INT, 9, arena.allocateFrom(JAVA_LONG, 1536L << 20, 1536L << 20));
        // 从宿主实际可用的 CPU 中分配一个，所有后续线程继承亲和性，插件不能自行扩大。
        MemorySegment affinity = arena.allocate(1024);
        call(LIBC, "sched_getaffinity", JAVA_INT, 0, affinity.byteSize(), affinity);
        int[] allowed = BitSet.valueOf(affinity.asByteBuffer()).stream().toArray();
        int cpu = allowed[(int) (ProcessHandle.current().pid() % allowed.length)];
        affinity.fill((byte) 0);
        affinity.set(ValueLayout.JAVA_BYTE, cpu / 8, (byte) (1 << (cpu % 8)));
        call(LIBC, "sched_setaffinity", JAVA_INT, 0, affinity.byteSize(), affinity);
        long version = (long) call(LIBC, "syscall", JAVA_LONG, CREATE_RULESET, MemorySegment.NULL, 0L, 1L);
        if (version < 3) {
            throw new IOException("内核未提供 Landlock ABI 3 的文件截断保护");
        }
        MemorySegment rules = arena.allocateFrom(JAVA_LONG, 0x7fffL);
        long descriptor = (long) call(LIBC, "syscall", JAVA_LONG, CREATE_RULESET, rules, rules.byteSize(), 0L);
        for (Path path : List.of(Path.of(".").toRealPath(), home, Path.of("/lib"), Path.of("/lib64"),
                Path.of("/usr/lib"), Path.of("/usr/lib64"), Path.of("/etc/ld.so.cache"),
                Path.of("/etc/localtime"), Path.of("/usr/share/zoneinfo"), Path.of("/dev/urandom"),
                Path.of("/dev/random"), Path.of("/dev/null"))) {
            if (!Files.exists(path)) {
                continue;
            }
            // O_PATH | O_CLOEXEC，目录允许读和遍历，仅 Java 运行文件及系统加载器允许执行。
            int file = (int) call(LIBC, "open", JAVA_INT, arena.allocateFrom(path.toString()), 0x280000);
            MemorySegment rule = arena.allocate(16, 8);
            long access = Files.isDirectory(path) ? 12L : 4L;
            if (path.equals(home) || path.toString().matches("/(usr/)?lib(64)?")) {
                access |= 1L;
            }
            rule.set(JAVA_LONG, 0, access);
            rule.set(JAVA_INT, 8, file);
            call(LIBC, "syscall", JAVA_LONG, ADD_RULE, descriptor, 1L, rule, 0L);
            call(LIBC, "close", JAVA_INT, file);
        }
        call(LIBC, "syscall", JAVA_LONG, RESTRICT_SELF, descriptor, 0L);
        call(LIBC, "close", JAVA_INT, (int) descriptor);
        call(LIBC, "execv", JAVA_INT, java, command);
    }

    /**
     * 默认拒绝系统调用，不允许新进程、联网、跟踪进程和修改文件。仅允许创建同一进程中的线程。
     *
     * @param arena 本次加载规则使用的本地内存
     * @throws IOException 创建或同步系统调用过滤器失败
     */
    private static void restrictSystemCalls(Arena arena) throws IOException {
        SymbolLookup library = SymbolLookup.libraryLookup("libseccomp.so.2", arena);
        MemorySegment filter = (MemorySegment) call(library, "seccomp_init", ADDRESS, DENY);
        // SCMP_FLTATR_CTL_TSYNC 将约束一次性应用到所有已存在的 JVM 线程。
        call(library, "seccomp_attr_set", JAVA_INT, filter, 4, 1);
        String allowed = """
                read write readv writev pread64 lseek close fstat newfstatat statx stat lstat
                open openat getdents64 access faccessat faccessat2 readlink readlinkat getcwd
                fcntl dup dup2 dup3 mmap mprotect munmap brk mremap madvise mincore
                rt_sigaction rt_sigprocmask rt_sigreturn sigaltstack restart_syscall
                getpid getppid gettid getuid geteuid getgid getegid uname sysinfo
                getrandom clock_gettime clock_getres gettimeofday time nanosleep clock_nanosleep
                sched_yield sched_getaffinity getcpu futex set_robust_list rseq
                poll ppoll select pselect6 eventfd2 epoll_create1 epoll_ctl epoll_wait epoll_pwait
                pipe pipe2 exit exit_group
                """;
        for (String name : allowed.strip().split("\\s+")) {
            int number = resolveCall(library, arena, name);
            if (number >= 0) {
                call(library, "seccomp_rule_add_array", JAVA_INT, filter, ALLOW, number, 0, MemorySegment.NULL);
            }
        }
        // JDK 通过 FIONREAD 查询匿名管道剩余字节，不开放其他设备控制操作。
        MemorySegment pipeQuery = arena.allocate(24, 8);
        pipeQuery.set(JAVA_INT, 0, 1);
        pipeQuery.set(JAVA_INT, 4, 4);
        pipeQuery.set(JAVA_LONG, 8, 0x541bL);
        call(library, "seccomp_rule_add_array", JAVA_INT, filter, ALLOW,
                resolveCall(library, arena, "ioctl"), 1, pipeQuery);
        // clone3 的标志位由指针传递，返回 ENOSYS 让 libc 使用可校验 CLONE_THREAD 的 clone。
        call(library, "seccomp_rule_add_array", JAVA_INT, filter, NOT_IMPLEMENTED,
                resolveCall(library, arena, "clone3"), 0, MemorySegment.NULL);
        MemorySegment condition = arena.allocate(24, 8);
        condition.set(JAVA_INT, 4, 7);
        condition.set(JAVA_LONG, 8, 0x10000L);
        condition.set(JAVA_LONG, 16, 0x10000L);
        call(library, "seccomp_rule_add_array", JAVA_INT, filter, ALLOW,
                resolveCall(library, arena, "clone"), 1, condition);
        call(library, "seccomp_load", JAVA_INT, filter);
    }

    /**
     * 按当前架构解析系统调用编号，跳过该架构不存在的旧接口。
     *
     * @param library 系统过滤库
     * @param arena 临时内存
     * @param name 系统调用名
     * @return 当前架构的调用编号
     * @throws IOException 无法使用本机接口
     */
    private static int resolveCall(SymbolLookup library, Arena arena, String name) throws IOException {
        return (int) call(library, "seccomp_syscall_resolve_name", JAVA_INT, arena.allocateFrom(name));
    }

    /**
     * 仅在启动阶段调用固定的系统接口，任何规则加载失败均中止进程。
     *
     * @param library 系统库
     * @param name 接口名称
     * @param result 返回值布局
     * @param arguments 参数列表
     * @return 接口返回值
     * @throws IOException 接口不可用或调用失败
     */
    private static Object call(SymbolLookup library, String name, ValueLayout result, Object... arguments) throws IOException {
        MemoryLayout[] layouts = Arrays.stream(arguments).map(value -> value instanceof Integer ? JAVA_INT
                : value instanceof Long ? JAVA_LONG : ADDRESS).toArray(MemoryLayout[]::new);
        Linker.Option[] options = switch (name) {
            case "syscall", "prctl" -> new Linker.Option[]{Linker.Option.firstVariadicArg(1)};
            case "open" -> new Linker.Option[]{Linker.Option.firstVariadicArg(2)};
            default -> new Linker.Option[0];
        };
        MethodHandle method = LINKER.downcallHandle(library.find(name).orElseThrow(),
                FunctionDescriptor.of(result, layouts), options);
        try {
            Object value = method.invokeWithArguments(arguments);
            if (MemorySegment.NULL.equals(value) || value instanceof Number number && number.longValue() < 0
                    && !"seccomp_syscall_resolve_name".equals(name)) {
                throw new IOException("插件系统隔离设置失败：" + name);
            }
            return value;
        } catch (Throwable exception) {
            throw new IOException("无法调用插件系统隔离接口：" + name, exception);
        }
    }
}
