package com.fbn.common;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

public final class RequestContext {
    private RequestContext() {}

    public static String clientIp() {
        HttpServletRequest r = current();
        return r == null ? null : r.getRemoteAddr();
    }

    public static String userAgent() {
        HttpServletRequest r = current();
        if (r == null) return null;
        String ua = r.getHeader("User-Agent");
        return ua == null ? null : ua.substring(0, Math.min(ua.length(), 500));
    }

    private static HttpServletRequest current() {
        var attrs = RequestContextHolder.getRequestAttributes();
        return attrs instanceof ServletRequestAttributes s ? s.getRequest() : null;
    }
}
