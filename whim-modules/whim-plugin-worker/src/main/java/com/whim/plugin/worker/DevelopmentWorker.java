package com.whim.plugin.worker;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;

/**
 * @author Jince
 * @date 2026/12/22
 * @description 仅供本机开发者调试自己已确认的 Java 工程，复用正式工作进程的调用协议。
 */
public final class DevelopmentWorker {

    /**
     * 在 IDE 调试进程中启动当前开发者的 Spring 容器。
     *
     * @param arguments 不接受外部业务参数
     * @throws IOException 管道读写失败
     */
    public static void main(String[] arguments) throws IOException {
        HostChannel channel = new HostChannel(new DataInputStream(new BufferedInputStream(System.in)),
                new DataOutputStream(System.out));
        System.setOut(System.err);
        PluginWorker.runJavaPlugin(channel, channel.receiveRequest());
    }
}
