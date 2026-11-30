package com.strangequark.authservice.utility;

import org.json.JSONObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.client.HttpClientErrorException;

import java.util.UUID;

@Service
public class VpnUtility {
    private static final Logger LOGGER = LoggerFactory.getLogger(VpnUtility.class);

    @Autowired
    private RestTemplate restTemplate;

    public ResponseEntity<?> revokeUserDevices(UUID userId, String authToken) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(authToken);
        headers.setContentType(MediaType.APPLICATION_JSON);

        JSONObject requestBody = new JSONObject();
        requestBody.put("userId", userId);

        try {
            return restTemplate.exchange(
                    "http://vpn-service:6040/api/vpn/revoke-user-devices",
                    HttpMethod.POST,
                    new HttpEntity<>(requestBody.toString(), headers),
                    String.class
            );
        } catch(HttpClientErrorException.Unauthorized | HttpClientErrorException.Forbidden ex) {
            LOGGER.error("VPN service rejected Auth service credentials: " + ex.getMessage());
            LOGGER.debug("Stack trace: ", ex);
            throw new IllegalStateException("VPN service rejected Auth service credentials", ex);
        }
    }
}
