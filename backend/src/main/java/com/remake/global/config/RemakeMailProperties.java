package com.remake.global.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.StringUtils;

/**
 * 계정 삭제 인증번호 SMTP. {@code host}가 비어 있으면 mock 어댑터를 쓰고, 채워지면 SMTP를 쓴다.
 */
@ConfigurationProperties(prefix = "remake.mail")
public record RemakeMailProperties(
		String host,
		Integer port,
		String username,
		String password,
		String from,
		Boolean startTls) {

	public static final int DEFAULT_PORT = 587;

	public RemakeMailProperties {
		host = host != null ? host : "";
		port = port != null && port > 0 ? port : DEFAULT_PORT;
		username = username != null ? username : "";
		password = password != null ? password : "";
		from = from != null ? from : "";
		startTls = startTls == null || startTls;
	}

	public boolean smtpConfigured() {
		return StringUtils.hasText(host);
	}
}
