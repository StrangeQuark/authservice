

package com.strangequark.authservice.utility;

import org.json.JSONObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.client.HttpClientErrorException;

/**
 * Utility for sending API requests to the VaultService
 */
@Service
public class VaultUtility {
    /**
     * {@link Logger} for writing {@link VaultUtility} application logs
     */
    private static final Logger LOGGER = LoggerFactory.getLogger(VaultUtility.class);

    @Autowired
    private RestTemplate restTemplate;

    /**
     * Business logic sending an API request to the VaultService
     * @param username User to be deleted
     */
    public ResponseEntity<?> deleteUserFromAllServices(String username, String authToken) {
        LOGGER.debug("Attempting to send vault API request");

        //Set the headers
        LOGGER.debug("Setting vault API request headers");
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(authToken);
        headers.setContentType(MediaType.APPLICATION_JSON);

        //Create the request body
        LOGGER.debug("Creating file API request body");
        JSONObject requestBody = new JSONObject();
        requestBody.put("username", username);

        //Compile the HttpEntity
        HttpEntity<String> requestEntity = new HttpEntity<>(requestBody.toString(), headers);

        //Define the endpoint URL
        String url = "http://vault-service:6020/api/vault/delete-user-from-all-services";

        LOGGER.debug("Vault API request creation complete, attempting to send request");
        try {
            return restTemplate.exchange(
                    url,
                    HttpMethod.POST,
                    requestEntity,
                    String.class
            );
        } catch(HttpClientErrorException.Unauthorized | HttpClientErrorException.Forbidden ex) {
            LOGGER.error("Vault service rejected Auth service credentials: " + ex.getMessage());
            LOGGER.debug("Stack trace: ", ex);
            throw new IllegalStateException("Vault service rejected Auth service credentials", ex);
        }
    }
}
