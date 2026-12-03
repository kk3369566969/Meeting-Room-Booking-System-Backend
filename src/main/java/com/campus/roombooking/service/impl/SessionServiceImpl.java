package com.campus.roombooking.service.impl;

import com.campus.roombooking.common.util.Digests;
import com.campus.roombooking.common.util.TimeUtils;
import com.campus.roombooking.entity.Session;
import com.campus.roombooking.mapper.SessionMapper;
import com.campus.roombooking.service.SessionService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.regex.Pattern;

/**
 * 会话令牌实现：32 字节随机令牌，库里只存 SHA-256 摘要，有效期 12 小时。
 *
 * <p>令牌本身是敏感凭据，任何日志都不得输出其明文，只记录用户标识。</p>
 */
@Slf4j
@Service
public class SessionServiceImpl implements SessionService {

    private static final long TTL_MILLIS = 12 * 3_600_000L;
    private static final Pattern TOKEN_SHAPE = Pattern.compile("^[a-f0-9]{64}$");
    private final SecureRandom random = new SecureRandom();

    private final SessionMapper sessionMapper;

    public SessionServiceImpl(SessionMapper sessionMapper) {
        this.sessionMapper = sessionMapper;
    }

    @Override
    public String issue(String userId) {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String token = HexFormat.of().formatHex(bytes);

        Session session = new Session();
        session.setId(Digests.sha256Hex(token));
        session.setUserId(userId);
        session.setExpiresAt(TimeUtils.now() + TTL_MILLIS);
        sessionMapper.insert(session);
        log.debug("签发会话 userId={} 有效期至={}", userId, TimeUtils.dateOf(session.getExpiresAt()));
        return token;
    }

    @Override
    public String resolve(String token) {
        if (token == null || !TOKEN_SHAPE.matcher(token).matches()) {
            return null;
        }
        Session session = sessionMapper.selectById(Digests.sha256Hex(token));
        if (session == null || session.getExpiresAt() == null || session.getExpiresAt() <= TimeUtils.now()) {
            log.debug("会话无效或已过期");
            return null;
        }
        return session.getUserId();
    }

    @Override
    public void revoke(String token) {
        if (token != null && TOKEN_SHAPE.matcher(token).matches()) {
            sessionMapper.deleteById(Digests.sha256Hex(token));
            log.debug("会话已吊销");
        }
    }
}
