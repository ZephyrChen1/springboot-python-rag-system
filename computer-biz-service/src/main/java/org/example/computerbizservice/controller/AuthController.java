package org.example.computerbizservice.controller;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import org.example.computerbizservice.auth.AuthTokenService;
import org.example.computerbizservice.entity.Agent;
import org.example.computerbizservice.entity.User;
import org.example.computerbizservice.exception.TicketException;
import org.example.computerbizservice.mapper.AgentMapper;
import org.example.computerbizservice.mapper.UserMapper;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;
import java.util.Map;

/**
 * 登录：签发 token。
 *
 * <p>★ 角色 <b>只从数据库读</b>，请求体里传的 role 一律忽略 —— 否则谁都能
 * {@code {"userId":1,"role":"ADMIN"}} 拿一张管理员证，整套权限就白设计了。
 *
 * <p>仍然不校验密码：`user.password_hash` 现在全是 NULL，编一套密码流程没有意义。
 * 等要上密码时，在这里加一次比对即可，接口形状不变。
 */
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthTokenService tokenService;
    private final UserMapper userMapper;
    private final AgentMapper agentMapper;

    /** 演示账号列表：登录页据此渲染，避免前端写死和数据库不同步 */
    @GetMapping("/accounts")
    public java.util.List<java.util.Map<String, Object>> accounts() {
        return userMapper.selectList(Wrappers.<User>lambdaQuery()
                        .le(User::getId, 20)
                        .eq(User::getStatus, 1)
                        .orderByAsc(User::getId))
                .stream()
                .map(u -> java.util.Map.<String, Object>of(
                        "userId", u.getId(),
                        "name", u.getDisplayName() == null ? u.getUsername() : u.getDisplayName(),
                        "role", u.getRole() == null ? "CUSTOMER" : u.getRole()))
                .toList();
    }

    @PostMapping("/login")
    public Map<String, Object> login(@RequestBody Map<String, Object> body) {
        if (body.get("userId") == null) {
            throw TicketException.invalid("userId 不能为空");
        }
        long userId = Long.parseLong(String.valueOf(body.get("userId")));

        User user = userMapper.selectById(userId);
        if (user == null || (user.getStatus() != null && user.getStatus() == 0)) {
            throw new TicketException(HttpStatus.UNAUTHORIZED, "账号不存在或已禁用");
        }

        // ★ 角色来自数据库，不是客户端
        String role = user.getRole() == null || user.getRole().isBlank()
                ? "CUSTOMER" : user.getRole().trim().toUpperCase();

        // 部门：客服取 agent 档案上的部门，其余默认 1
        long deptId = 1L;
        if ("AGENT".equals(role)) {
            Agent agent = agentMapper.selectOne(Wrappers.<Agent>lambdaQuery()
                    .eq(Agent::getUserId, userId));
            if (agent != null && agent.getDeptId() != null) {
                deptId = agent.getDeptId();
            }
        }

        String token = tokenService.issue(userId, role, deptId, Duration.ofHours(8));
        return Map.of(
                "token", token,
                "tokenType", "Bearer",
                "expiresInSeconds", 8 * 3600,
                "userId", userId,
                "role", role,
                "deptId", deptId);
    }
}
