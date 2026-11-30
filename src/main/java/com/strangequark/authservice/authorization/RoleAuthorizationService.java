package com.strangequark.authservice.authorization;

import com.strangequark.authservice.error.ErrorResponse;
import com.strangequark.authservice.user.Role;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionAspectSupport;

import java.util.NoSuchElementException;

@Service
public class RoleAuthorizationService {
    private static final Logger LOGGER = LoggerFactory.getLogger(RoleAuthorizationService.class);

    private final AuthorizationRepository authorizationRepository;
    private final RoleAuthorizationRepository roleAuthorizationRepository;

    public RoleAuthorizationService(AuthorizationRepository authorizationRepository,
                                    RoleAuthorizationRepository roleAuthorizationRepository) {
        this.authorizationRepository = authorizationRepository;
        this.roleAuthorizationRepository = roleAuthorizationRepository;
    }

    @Transactional
    public ResponseEntity<?> addRoleAuthorization(RoleAuthorizationRequest roleAuthorizationRequest) {
        LOGGER.info("Attempting to add role authorization");

        try {
            if(roleAuthorizationRequest == null)
                throw new IllegalArgumentException("Role authorization request is required");
            if(roleAuthorizationRequest.getAuthorization() == null || roleAuthorizationRequest.getAuthorization().isBlank())
                throw new IllegalArgumentException("Authorization is required");

            if(roleAuthorizationRequest.getRole() == null)
                throw new IllegalArgumentException("Role is required");

            Authorization authorization = authorizationRepository.findByName(roleAuthorizationRequest.getAuthorization())
                    .orElseThrow(() -> new NoSuchElementException("Authorization was not found"));

            if(roleAuthorizationRepository.findByRoleAndAuthorization(roleAuthorizationRequest.getRole(), authorization).isPresent()) {
                LOGGER.error("Role authorization already exists");
                return ResponseEntity.status(409).body(new ErrorResponse("Role authorization already exists"));
            }

            RoleAuthorization roleAuthorization = roleAuthorizationRepository.save(
                    new RoleAuthorization(roleAuthorizationRequest.getRole(), authorization)
            );

            LOGGER.info("Role authorization successfully added");
            return ResponseEntity.ok(roleAuthorization);
        } catch(NoSuchElementException ex) {
            TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
            LOGGER.error("Failed to add role authorization: " + ex.getMessage());
            LOGGER.debug("Stack trace: ", ex);
            return ResponseEntity.status(404).body(new ErrorResponse(ex.getMessage()));
        } catch(IllegalArgumentException ex) {
            TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
            LOGGER.error("Failed to add role authorization: " + ex.getMessage());
            LOGGER.debug("Stack trace: ", ex);
            return ResponseEntity.status(400).body(new ErrorResponse(ex.getMessage()));
        } catch(Exception ex) {
            TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
            LOGGER.error("Failed to add role authorization: " + ex.getMessage());
            LOGGER.debug("Stack trace: ", ex);
            return ResponseEntity.status(500).body(new ErrorResponse("Failed to add role authorization"));
        }
    }

    public ResponseEntity<?> getRoleAuthorizations(Role role) {
        LOGGER.info("Attempting to get role authorizations");

        try {
            if(role == null)
                throw new IllegalArgumentException("Role is required");

            return ResponseEntity.ok(roleAuthorizationRepository.findByRole(role));
        } catch(IllegalArgumentException ex) {
            LOGGER.error("Failed to get role authorizations: " + ex.getMessage());
            LOGGER.debug("Stack trace: ", ex);
            return ResponseEntity.status(400).body(new ErrorResponse(ex.getMessage()));
        } catch(Exception ex) {
            LOGGER.error("Failed to get role authorizations: " + ex.getMessage());
            LOGGER.debug("Stack trace: ", ex);
            return ResponseEntity.status(500).body(new ErrorResponse("Failed to get role authorizations"));
        }
    }

    public ResponseEntity<?> getAllRoles() {
        LOGGER.info("Attempting to get all roles");

        try {
            return ResponseEntity.ok(Role.values());
        } catch(Exception ex) {
            LOGGER.error("Failed to get all roles: " + ex.getMessage());
            LOGGER.debug("Stack trace: ", ex);
            return ResponseEntity.status(500).body(new ErrorResponse("Failed to get all roles"));
        }
    }

    @Transactional
    public ResponseEntity<?> removeRoleAuthorization(RoleAuthorizationRequest roleAuthorizationRequest) {
        LOGGER.info("Attempting to remove role authorization");

        try {
            if(roleAuthorizationRequest == null)
                throw new IllegalArgumentException("Role authorization request is required");
            if(roleAuthorizationRequest.getAuthorization() == null || roleAuthorizationRequest.getAuthorization().isBlank())
                throw new IllegalArgumentException("Authorization is required");

            if(roleAuthorizationRequest.getRole() == null)
                throw new IllegalArgumentException("Role is required");

            Authorization authorization = authorizationRepository.findByName(roleAuthorizationRequest.getAuthorization())
                    .orElseThrow(() -> new NoSuchElementException("Authorization was not found"));

            RoleAuthorization roleAuthorization = roleAuthorizationRepository
                    .findByRoleAndAuthorization(roleAuthorizationRequest.getRole(), authorization)
                    .orElseThrow(() -> new NoSuchElementException("Role authorization was not found"));

            roleAuthorizationRepository.delete(roleAuthorization);

            LOGGER.info("Role authorization successfully removed");
            return ResponseEntity.ok().build();
        } catch(NoSuchElementException ex) {
            TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
            LOGGER.error("Failed to remove role authorization: " + ex.getMessage());
            LOGGER.debug("Stack trace: ", ex);
            return ResponseEntity.status(404).body(new ErrorResponse(ex.getMessage()));
        } catch(IllegalArgumentException ex) {
            TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
            LOGGER.error("Failed to remove role authorization: " + ex.getMessage());
            LOGGER.debug("Stack trace: ", ex);
            return ResponseEntity.status(400).body(new ErrorResponse(ex.getMessage()));
        } catch(Exception ex) {
            TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
            LOGGER.error("Failed to remove role authorization: " + ex.getMessage());
            LOGGER.debug("Stack trace: ", ex);
            return ResponseEntity.status(500).body(new ErrorResponse("Failed to remove role authorization"));
        }
    }
}
