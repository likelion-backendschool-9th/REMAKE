package com.remake.global.config;

import org.springframework.context.annotation.Condition;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.core.type.AnnotatedTypeMetadata;
import org.springframework.util.StringUtils;

/** {@code remake.mail.host}가 비어 있을 때(로컬·테스트·SMTP 미설정 운영 → mock). */
public class OnRemakeMailHostMissingCondition implements Condition {

	@Override
	public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
		return !StringUtils.hasText(context.getEnvironment().getProperty("remake.mail.host"));
	}
}
