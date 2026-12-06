package org.example.computerbizservice.auth;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Optional;

/**
 * 极简 JWT 替身：HMAC-SHA256 签名 + Base64URL。
 *
 * <p>为什么不用 jjwt / Spring Security：这个项目的"登录"只是为了证明身份链路由服务端签发，
 * 引入一套安全框架会带来一串自动配置（默认拦所有接口、默认表单登录），
 * 调试成本远大于收益。真要上生产，换成标准 JWT 或 Spring Security 即可，接口形状不变。
 *
 * <p>token 结构：{@code base64(payload) + "." + base64(hmac(payload))}，
 * payload 是 {@code userId|role|deptId|expireEpochSecond}。
 */
@Service
public class AuthTokenService {

    public record Claims(long userId, String role, long deptId) {
    }

    private final byte[] secret;

    public AuthTokenService(@Value("${auth.secret:dev-secret-change-me}") String secret) {
        this.secret = secret.getBytes(StandardCharsets.UTF_8);
    }

    public String issue(long userId, String role, long deptId, Duration ttl) {
        long exp = Instant.now().plus(ttl).getEpochSecond();
        String payload = userId + "|" + role + "|" + deptId + "|" + exp;
        String encoded = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(payload.getBytes(StandardCharsets.UTF_8));
        return encoded + "." + Base64.getUrlEncoder().withoutPadding().encodeToString(sign(encoded));
    }

    public Optional<Claims> verify(String token) {
        if (token == null || !token.contains(".")) {
            return Optional.empty();
        }
        String[] parts = token.split("\\.", 2);
        byte[] expected = sign(parts[0]);
        byte[] actual;
        try {
            actual = Base64.getUrlDecoder().decode(parts[1]);
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
        // 定长比较，避免时序侧信道；这里长度不同直接失败
        if (actual.length != expected.length || !java.security.MessageDigest.isEqual(expected, actual)) {
            return Optional.empty();
        }
        try {
            String payload = new String(Base64.getUrlDecoder().decode(parts[0]), StandardCharsets.UTF_8);
            String[] f = payload.split("\\|");
            if (f.length != 4) {
                return Optional.empty();
            }
            if (Long.parseLong(f[3]) < Instant.now().getEpochSecond()) {
                return Optional.empty();
            }
            return Optional.of(new Claims(Long.parseLong(f[0]), f[1], Long.parseLong(f[2])));
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    private byte[] sign(String data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret, "HmacSHA256"));
            return mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            throw new IllegalStateException("无法签名 token", e);
        }
    }
}
