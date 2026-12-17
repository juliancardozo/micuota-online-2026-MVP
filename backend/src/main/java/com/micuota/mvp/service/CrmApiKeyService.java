package com.micuota.mvp.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class CrmApiKeyService {

    private final String configuredApiKey;

    public CrmApiKeyService(@Value("${app.crm.api-key:micuota-crm-dev-key}") String configuredApiKey) {
        this.configuredApiKey = configuredApiKey;
    }

    public void requireAuthorized(String authorizationHeader) {
        if (authorizationHeader == null || !authorizationHeader.startsWith("Bearer ")) {
            throw new IllegalArgumentException("Authorization Bearer requerida para CRM");
        }

        String providedKey = authorizationHeader.substring("Bearer ".length()).trim();
        if (configuredApiKey.isBlank() || !MessageDigest.isEqual(
            configuredApiKey.getBytes(StandardCharsets.UTF_8), providedKey.getBytes(StandardCharsets.UTF_8))) {
            throw new IllegalArgumentException("CRM API key invalida");
        }
    }
}
