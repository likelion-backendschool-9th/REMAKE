package com.remake.user.adapter.out.mail;

import org.springframework.context.annotation.Conditional;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import com.remake.global.config.OnRemakeMailHostMissingCondition;
import com.remake.user.application.port.out.SendDeletionCodeMailPort;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * SMTP host가 없을 때 쓰는 fallback. 이메일은 로그에 남기지 않고,
 * 인증번호는 local·test 프로필에서만 남긴다.
 */
@Slf4j
@Component
@Conditional(OnRemakeMailHostMissingCondition.class)
@RequiredArgsConstructor
public class LoggingDeletionCodeMailAdapter implements SendDeletionCodeMailPort {

	private final Environment environment;

	@Override
	public void send(String toEmail, String plainCode) {
		if (environment.matchesProfiles("local", "test")) {
			log.info("계정 삭제 인증번호 발송(mock): code={}", plainCode);
			return;
		}
		log.warn("계정 삭제 인증번호 메일 어댑터가 mock입니다. SMTP_HOST를 설정하세요.");
	}
}
