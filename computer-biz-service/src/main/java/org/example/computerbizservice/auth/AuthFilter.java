package org.example.computerbizservice.auth;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Optional;

/**
 * 解析 {@code Authorization: Bearer <token>}，把身份放进 request attribute。
 *
 * <p>★ 关键设计：<b>没带 token 时直接放行</b>，由 Controller 退回旧的请求头方式。
 * 这样加登录不会把已有接口一次性打断 —— 先做到"加了不破坏"，再逐步收紧。
 * 带 token 但签名/过期不合法才返回 401。
 */
@Component
@RequiredArgsConstructor
public class AuthFilter extends OncePerRequestFilter {

    public static final String ATTR_USER_ID = "authUserId";
    public static final String ATTR_ROLE = "authRole";
    public static final String ATTR_DEPT_ID = "authDeptId";

    private final AuthTokenService tokenService;

    /** true = 必须带 token（生产）；false = 没带时退回请求头（开发期） */
    @Value("${auth.require-token:false}")
    private boolean requireToken;

    /** 登录接口本身不能要求 token，否则永远登不进去 */
    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String uri = request.getRequestURI();
        // 登录接口和「演示账号列表」都必须匿名可访问，否则登录页自己就被 401 挡住
        return "/api/auth/login".equals(uri) || "/api/auth/accounts".equals(uri);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header == null || !header.startsWith("Bearer ")) {
            if (requireToken) {
                unauthorized(response, "缺少 Authorization: Bearer <token>");
                return;
            }
            // 开发期：没带 token 时退回请求头方式，方便前端先跑通
            chain.doFilter(request, response);
            return;
        }
        Optional<AuthTokenService.Claims> claims = tokenService.verify(header.substring(7).trim());
        if (claims.isEmpty()) {
            unauthorized(response, "token 无效或已过期");
            return;
        }
        request.setAttribute(ATTR_USER_ID, claims.get().userId());
        request.setAttribute(ATTR_ROLE, claims.get().role());
        request.setAttribute(ATTR_DEPT_ID, claims.get().deptId());
        chain.doFilter(request, response);
    }

    private static void unauthorized(HttpServletResponse response, String detail) throws IOException {
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write("{\"detail\":\"" + detail + "\"}");
    }
}
