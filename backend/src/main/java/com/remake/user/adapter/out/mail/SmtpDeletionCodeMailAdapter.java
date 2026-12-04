package com.remake.user.adapter.out.mail;

import org.springframework.context.annotation.Conditional;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import com.remake.global.config.OnRemakeMailHostConfiguredCondition;
import com.remake.global.config.RemakeMailProperties;
import com.remake.global.error.BusinessException;
import com.remake.global.error.ErrorCode;
import com.remake.user.application.port.out.SendDeletionCodeMailPort;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 계정 삭제 인증번호를 SMTP로 보낸다. {@code remake.mail.host}가 있을 때만 빈으로 등록된다.
 * 수신 주소·인증번호는 로그에 남기지 않는다.
 */
@Slf4j
@Component
@Conditional(OnRemakeMailHostConfiguredCondition.class)
@RequiredArgsConstructor
public class SmtpDeletionCodeMailAdapter implements SendDeletionCodeMailPort {

	private static final String SUBJECT = "[리메이크] 계정 삭제 인증번호";

	private final JavaMailSender mailSender;
	private final RemakeMailProperties mailProperties;

	@Override
	public void send(String toEmail, String plainCode) {
		if (!StringUtils.hasText(mailProperties.from())) {
			log.error("계정 삭제 인증번호 메일: SMTP_FROM(remake.mail.from)이 비어 있습니다.");
			throw new BusinessException(ErrorCode.SERVICE_UNAVAILABLE);
		}
		SimpleMailMessage message = new SimpleMailMessage();
		message.setFrom(mailProperties.from());
		message.setTo(toEmail);
		message.setSubject(SUBJECT);
		message.setText("""
				리메이크 계정 삭제 인증번호입니다.

				인증번호: %s

				5분 안에 입력해 주세요. 본인이 요청하지 않았다면 이 메일을 무시하세요.
				""".formatted(plainCode));
		try {
			mailSender.send(message);
			log.info("계정 삭제 인증번호 메일을 보냈습니다.");
		} catch (MailException ex) {
			// 예외 메시지·원인에 수신 주소가 들어갈 수 있어 종류만 남긴다
			log.error("계정 삭제 인증번호 메일 발송에 실패했습니다: {}", ex.getClass().getSimpleName());
			throw new BusinessException(ErrorCode.SERVICE_UNAVAILABLE);
		}
	}
}
