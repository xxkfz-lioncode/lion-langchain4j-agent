package com.lion.agent.ops.service;

import com.lion.agent.ops.config.OpsProperties;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 服务健康探测: 对配置的服务 health-url 发起真实 HTTP 请求, 依据响应判定状态。
 * <p>
 * UP   = HTTP 200 且响应体含 "UP"
 * DOWN = 能连通但状态非 UP
 * 不可达 = 连接失败/超时
 */
@Service
public class OpsHealthService {

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(2))
            .build();

    /**
     * 探测单个服务真实健康状态。
     *
     * @return 含 status(UP/DOWN/不可达)、httpCode、detail 的结构
     */
    public Map<String, Object> probe(OpsProperties.ServiceDef svc) {
        Map<String, Object> result = new LinkedHashMap<>();
        String url = svc.getHealthUrl();
        result.put("name", svc.getName());
        result.put("system", svc.getSystem());
        result.put("version", svc.getVersion());
        result.put("healthUrl", url);
        if (url == null || url.isBlank()) {
            result.put("status", "未配置");
            result.put("detail", "该服务未配置健康检查地址");
            return result;
        }
        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(Duration.ofSeconds(3))
                    .GET()
                    .build();
            HttpResponse<String> resp = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            int code = resp.statusCode();
            String body = resp.body() == null ? "" : resp.body();
            result.put("httpCode", code);
            if (code == 200 && body.toUpperCase().contains("UP")) {
                result.put("status", "运行中");
                result.put("detail", "健康检查正常");
            } else {
                result.put("status", "异常");
                result.put("detail", "健康检查返回异常: HTTP " + code + " " + abbreviate(body, 120));
            }
        } catch (Exception e) {
            result.put("status", "不可达");
            result.put("detail", "连接失败: " + e.getClass().getSimpleName());
        }
        return result;
    }

    private static String abbreviate(String s, int max) {
        String clean = s.replaceAll("\\s+", " ").trim();
        return clean.length() <= max ? clean : clean.substring(0, max) + "...";
    }
}
