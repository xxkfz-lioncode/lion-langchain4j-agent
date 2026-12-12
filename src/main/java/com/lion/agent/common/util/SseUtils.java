package com.lion.agent.common.util;

import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;

/**
 * SSE 推送工具。
 * <p>
 * 多个流式接口都要「向连接写一个 data 事件, 断开则终止流」, 集中到此处避免重复。
 */
public final class SseUtils {

    private SseUtils() {
    }

    /** 向 SSE 连接写入一个 data 事件; 连接断开时终止整个流 */
    public static void send(SseEmitter emitter, String data) {
        try {
            emitter.send(SseEmitter.event().data(data));
        } catch (IOException e) {
            emitter.completeWithError(e);
        }
    }
}
