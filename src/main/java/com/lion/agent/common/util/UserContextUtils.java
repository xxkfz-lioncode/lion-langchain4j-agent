package com.lion.agent.common.util;

import cn.dev33.satoken.stp.StpUtil;

/**
 * 当前登录用户上下文工具。
 * <p>
 * Sa-Token 拦截器已保证受保护接口处于登录态, 这里集中封装「取当前用户 id」的解析,
 * 避免每个 Controller/Service 各写一份 {@code Long.valueOf(StpUtil.getLoginIdAsString())}。
 */
public final class UserContextUtils {

    private UserContextUtils() {
    }

    /** 当前登录用户 id(未登录会抛异常, 由 Sa-Token 拦截器兜底) */
    public static Long currentUserId() {
        return Long.valueOf(StpUtil.getLoginIdAsString());
    }

    /** 当前登录用户 id 的字符串形式(兼容以 String 记录操作人的接口) */
    public static String currentUserIdStr() {
        return StpUtil.getLoginIdAsString();
    }

    /**
     * 当前登录用户 id, 无登录态时返回 null。
     * <p>
     * 供后台巡检、定时任务这类可能无登录上下文的场景使用, 不主动抛异常。
     */
    public static Long currentUserIdOrNull() {
        try {
            return StpUtil.getLoginIdAsLong();
        } catch (Exception e) {
            return null;
        }
    }
}
