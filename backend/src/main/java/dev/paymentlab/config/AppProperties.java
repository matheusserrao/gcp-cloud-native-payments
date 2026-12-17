package dev.paymentlab.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("app")
public record AppProperties(String role, String projectId, String topic,
                            String firestoreEmulator, String pubsubEmulator) {
}
