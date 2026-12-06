package org.example.computerbizservice.auth;

import org.example.computerbizservice.exception.TicketException;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * 知识写入相关的角色闸门。
 *
 * <p>上传、暂存、候选入库都算“往知识库里写”，必须同一套判断 ——
 * 分散在各 Controller 里迟早漏一个。客户只能走「提交资料」（候选审核）。
 */
public final class RoleGuard {

    private RoleGuard() {
    }

    /**
     * 当前请求的身份。
     *
     * <p>★ 只认 token 解析出来的 attribute。不要用 @RequestHeader("X-User-Id") ——
     * 前端现在只带 token，那个头会永远走 defaultValue，导致「所有人都变成同一个人」。
     * 请求头只在本地脚本（require-token=false）时作为兜底。
     */
    public static Long currentUserId() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
            Object uid = attrs.getRequest().getAttribute(AuthFilter.ATTR_USER_ID);
            if (uid instanceof Long id) {
                return id;
            }
            String header = attrs.getRequest().getHeader("X-User-Id");
            if (header != null && !header.isBlank()) {
                try {
                    return Long.parseLong(header.trim());
                } catch (NumberFormatException ignored) {
                    return null;
                }
            }
        }
        return null;
    }

    /** 当前请求的角色：先 token，再请求头，最后按 CUSTOMER（最小权限） */
    public static String currentRole() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
            Object role = attrs.getRequest().getAttribute(AuthFilter.ATTR_ROLE);
            if (role instanceof String r && !r.isBlank()) {
                return r.trim().toUpperCase();
            }
            String header = attrs.getRequest().getHeader("X-Role");
            if (header != null && !header.isBlank()) {
                return header.trim().toUpperCase();
            }
        }
        return "CUSTOMER";
    }

    /** 只有客服 / 主管 / 管理员能直接写知识库 */
    public static void requireUploader() {
        String role = currentRole();
        if (!"AGENT".equals(role) && !"SUPERVISOR".equals(role) && !"ADMIN".equals(role)) {
            throw TicketException.forbidden("只有客服 / 主管 / 管理员可以写入知识库，客户请使用「提交资料」");
        }
    }
}
