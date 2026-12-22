package com.whim.plugin.worker;

import com.mysql.cj.conf.PropertySet;
import com.mysql.cj.protocol.StandardSocketFactory;
import lombok.RequiredArgsConstructor;

import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.Socket;
import java.util.Arrays;
import java.util.Base64;

/**
 * @author Jince
 * @date 2026/12/22
 * @description Connector/J 的进程管道传输层，数据库驱动、认证和事务均在插件 JVM 内运行。
 */
public final class PluginDatabaseSocketFactory extends StandardSocketFactory {
    private static HostChannel channel;

    /**
     * 在本进程启动时绑定唯一的宿主管道，不从插件提供的 URL 获取网络目标。
     *
     * @param hostChannel 当前进程管道
     */
    static void bind(HostChannel hostChannel) {
        channel = hostChannel;
    }

    /**
     * 申请本次操作专用的数据库连接，宿主根据已批准的配置选择实际目标。
     *
     * @param hostname 驱动用于验证服务器身份的域名
     * @param portNumber 数据库端口
     * @param properties 驱动配置
     * @param loginTimeout 登录超时毫秒数
     * @param <T> 驱动要求的连接实现
     * @return 仅允许在本次调用中传输数据的连接
     * @throws IOException 未授权或连接失败
     */
    @Override
    @SuppressWarnings("unchecked")
    public <T extends Closeable> T connect(String hostname, int portNumber, PropertySet properties, int loginTimeout)
            throws IOException {
        if (channel == null) {
            throw new IOException("当前插件未配置独立数据库");
        }
        host = hostname;
        port = portNumber;
        loginTimeoutCountdown = loginTimeout;
        loginTimeoutCheckTimestamp = System.currentTimeMillis();
        channel.call("database.open", true);
        rawSocket = new DatabaseSocket(portNumber);
        return (T) rawSocket;
    }

    /**
     * @author Jince
     * @date 2026/12/22
     * @description 管道上的驱动连接，不在子进程创建网络套接字，分块限制单帧内存。
     */
    @RequiredArgsConstructor
    private static final class DatabaseSocket extends Socket {
        private final int databasePort;
        private boolean closed;
        private int timeout;
        private final InputStream input = new InputStream() {
            /**
             * 读取一个驱动协议字节。
             *
             * @return 无符号字节
             * @throws IOException 通信中断
             */
            @Override
            public int read() throws IOException {
                byte[] value = new byte[1];
                read(value, 0, 1);
                return Byte.toUnsignedInt(value[0]);
            }

            /**
             * 读取一块服务器数据，握手和业务请求复用同一条有界管道。
             *
             * @param buffer 目标数组
             * @param offset 目标偏移
             * @param length 最多读取字节数
             * @return 实际字节数
             * @throws IOException 通信中断
             */
            @Override
            public int read(byte[] buffer, int offset, int length) throws IOException {
                if (length == 0) {
                    return 0;
                }
                byte[] bytes = Base64.getDecoder().decode(channel.call("database.read", Math.min(length, 65536)).asString());
                System.arraycopy(bytes, 0, buffer, offset, bytes.length);
                return bytes.length;
            }
        };
        private final OutputStream output = new OutputStream() {
            /**
             * 发送一个驱动协议字节。
             *
             * @param value 低八位数据
             * @throws IOException 通信中断
             */
            @Override
            public void write(int value) throws IOException {
                write(new byte[]{(byte) value}, 0, 1);
            }

            /**
             * 将较大的写入拆为受限帧，凭据和内容不进入日志。
             *
             * @param buffer 来源数组
             * @param offset 来源偏移
             * @param length 发送字节数
             * @throws IOException 通信中断
             */
            @Override
            public void write(byte[] buffer, int offset, int length) throws IOException {
                for (int start = offset; start < offset + length; start += 65536) {
                    byte[] bytes = Arrays.copyOfRange(buffer, start, Math.min(start + 65536, offset + length));
                    channel.call("database.write", Base64.getEncoder().encodeToString(bytes));
                }
            }
        };

        /**
         * 获取驱动读取流。
         *
         * @return 入站数据流
         */
        @Override
        public InputStream getInputStream() {
            return input;
        }

        /**
         * 获取驱动写入流。
         *
         * @return 出站数据流
         */
        @Override
        public OutputStream getOutputStream() {
            return output;
        }

        /**
         * 获取本地管道端点标识，数据库身份验证使用驱动配置的域名。
         *
         * @return 管道所在的本机地址
         */
        @Override
        public InetAddress getInetAddress() {
            return InetAddress.getLoopbackAddress();
        }

        /**
         * 向驱动提供目标端口，避免将没有本地 TCP 端点的管道识别成未连接的套接字。
         *
         * @return 已批准的数据库端口
         */
        @Override
        public int getPort() {
            return databasePort;
        }

        /**
         * 判断宿主是否仍保留本次连接。
         *
         * @return 连接是否有效
         */
        @Override
        public boolean isConnected() {
            return !closed;
        }

        /**
         * 判断驱动是否已释放连接。
         *
         * @return 连接是否关闭
         */
        @Override
        public boolean isClosed() {
            return closed;
        }

        /**
         * 保存驱动握手时的超时设置，实际网络时限由宿主控制。
         *
         * @param milliseconds 超时毫秒数
         */
        @Override
        public void setSoTimeout(int milliseconds) {
            timeout = milliseconds;
        }

        /**
         * 获取驱动最近指定的超时时间。
         *
         * @return 超时毫秒数
         */
        @Override
        public int getSoTimeout() {
            return timeout;
        }

        /**
         * 通知宿主立即释放本次插件库连接。
         *
         * @throws IOException 通信中断
         */
        @Override
        public void close() throws IOException {
            if (!closed) {
                closed = true;
                channel.call("database.close", true);
            }
        }
    }
}
