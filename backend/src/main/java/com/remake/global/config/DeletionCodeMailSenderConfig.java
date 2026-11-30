package com.remake.global.config;

import java.util.Properties;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Conditional;
import org.springframework.context.annotation.Configuration;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.util.StringUtils;

/**
 * SMTP host가 있을 때만 {@link JavaMailSender}를 만든다. 없으면 mock 메일 어댑터만 뜬다.
 */
@Configuration
public class DeletionCodeMailSenderConfig {

	@Bean
	@Conditional(OnRemakeMailHostConfiguredCondition.class)
	JavaMailSender deletionCodeJavaMailSender(RemakeMailProperties mail) {
		JavaMailSenderImpl sender = new JavaMailSenderImpl();
		sender.setHost(mail.host());
		sender.setPort(mail.port());
		if (StringUtils.hasText(mail.username())) {
			sender.setUsername(mail.username());
		}
		if (StringUtils.hasText(mail.password())) {
			sender.setPassword(mail.password());
		}
		Properties props = sender.getJavaMailProperties();
		props.put("mail.transport.protocol", "smtp");
		props.put("mail.smtp.auth", String.valueOf(StringUtils.hasText(mail.username())));
		props.put("mail.smtp.starttls.enable", String.valueOf(Boolean.TRUE.equals(mail.startTls())));
		// 기본값은 무제한이라 SMTP가 멈추면 @Transactional DB 연결을 오래 잡는다. 서버 55초·Nginx 60초보다 짧게 둔다.
		props.put("mail.smtp.connectiontimeout", "5000");
		props.put("mail.smtp.timeout", "10000");
		props.put("mail.smtp.writetimeout", "10000");
		return sender;
	}
}
