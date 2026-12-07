package com.remake.global.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties({
		AuthProperties.class,
		OAuthProperties.class,
		GeminiProperties.class,
		TypecastProperties.class,
		TossPaymentsProperties.class,
		RemakeMailProperties.class,
		RateLimitProperties.class})
public class RemakePropertiesConfig {
}
