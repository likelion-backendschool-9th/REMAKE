package com.remake.share.application.port.out;

import java.time.LocalDateTime;

/**
 * 지금 유효한 {@code ACCOUNT_BAN}. {@code endsAt}이 null이면 영구 정지.
 */
public record ActiveAccountBan(LocalDateTime endsAt) {
}
