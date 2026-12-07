package com.remake.recipe.adapter.out.tts;

import java.time.Duration;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import com.remake.global.config.TypecastProperties;

/**
 * Typecast 호출용 RestClient. 제한 시간을 여기서만 건다.
 * 어댑터는 완성된 RestClient를 받으므로, 어댑터 테스트는 MockRestServiceServer에 묶은 RestClient를 그대로 넘긴다.
 */
@Configuration(proxyBeanMethods = false)
class TypecastClientConfig {

	static final String TYPECAST_REST_CLIENT = "typecastRestClient";

	static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);

	/** 읽기 제한(요청을 보낸 뒤 음성이 오기까지 기다리는 시간). 한 단계는 한두 문장이라 15초면 충분하다. */
	static final Duration READ_TIMEOUT = Duration.ofSeconds(15);

	@Bean
	@Qualifier(TYPECAST_REST_CLIENT)
	RestClient typecastRestClient(RestClient.Builder restClientBuilder, TypecastProperties properties) {
		SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
		requestFactory.setConnectTimeout(CONNECT_TIMEOUT);
		requestFactory.setReadTimeout(READ_TIMEOUT);
		return restClientBuilder.clone()
				.baseUrl(properties.baseUrl())
				.requestFactory(requestFactory)
				.build();
	}
}
