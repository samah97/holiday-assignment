package com.assignment.holiday.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.http.client.ClientHttpRequestFactoryBuilder;
import org.springframework.boot.http.client.HttpClientSettings;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

@Configuration(proxyBeanMethods = false)
@EnableCaching
@EnableConfigurationProperties(NagerProperties.class)
public class NagerClientConfig {

	@Bean
	RestClient nagerRestClient(RestClient.Builder builder, ClientHttpRequestFactoryBuilder<?> requestFactoryBuilder,
			HttpClientSettings httpClientSettings, NagerProperties properties) {
		HttpClientSettings settings = httpClientSettings.withTimeouts(properties.connectTimeout(),
				properties.readTimeout());
		return builder.baseUrl(properties.baseUrl())
			.requestFactory(requestFactoryBuilder.build(settings))
			.build();
	}

}
