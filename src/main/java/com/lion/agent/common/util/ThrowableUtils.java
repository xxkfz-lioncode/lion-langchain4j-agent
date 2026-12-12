package com.lion.agent.common.util;

/**
 * 异常链工具。
 * <p>
 * 日志/巡检场景常需要「最内层可读原因」, 而不是外层包装异常的类型名, 集中封装避免各写一份。
 */
public final class ThrowableUtils {

    private ThrowableUtils() {
    }

    /**
     * 取最深层异常的可读原因: 一路取到最内层 cause, message 为空则回退其类名。
     */
    public static String rootMessage(Throwable t) {
        if (t == null) {
            return "";
        }
        Throwable cur = t;
        while (cur.getCause() != null && cur.getCause() != cur) {
            cur = cur.getCause();
        }
        return cur.getMessage() == null ? cur.getClass().getSimpleName() : cur.getMessage();
    }
}
