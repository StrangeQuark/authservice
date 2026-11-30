package com.strangequark.authservice.invitation;

import com.strangequark.authservice.error.ErrorResponse;
import com.strangequark.authservice.utility.EmailUtility;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionAspectSupport;
import org.springframework.web.client.RestClientException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.UUID;
import java.util.NoSuchElementException;

@Service
public class InvitationService {
    private static final Logger LOGGER = LoggerFactory.getLogger(InvitationService.class);
    private final InvitationRepository invitationRepository;

    @Value("${invite.only}")
    private boolean INVITE_ONLY;
    @Value("${emailservice.integration}")
    private boolean emailserviceIntegration;
    @Autowired
    private EmailUtility emailUtility;

    public InvitationService(InvitationRepository invitationRepository) {
        this.invitationRepository = invitationRepository;
    }

    @Transactional
    public ResponseEntity<?> createInvitation(InvitationRequest invitationRequest) {
        LOGGER.info("Attempting to create invitation");

        try {
            if(invitationRequest == null)
                throw new IllegalArgumentException("Invitation request is required");

            if(invitationRequest.getEmail() == null || invitationRequest.getEmail().isBlank())
                throw new IllegalArgumentException("Email cannot be empty or null");

            String token = UUID.randomUUID().toString();
            Invitation invitation = new Invitation(invitationRequest.getEmail(), hashToken(token), LocalDateTime.now().plusDays(1));
            invitationRepository.save(invitation);
            if(emailserviceIntegration) {
                try {
                    ResponseEntity<?> response = emailUtility.sendInviteEmail(invitationRequest.getEmail(), token);
                    if(response == null || !response.getStatusCode().is2xxSuccessful())
                        throw new RestClientException("Unable to send invitation email");
                } catch(RestClientException ex) {
                    LOGGER.error("Unable to send invitation email: " + ex.getMessage());
                    LOGGER.debug("Stack trace: ", ex);
                }
            }

            LOGGER.info("Invitation successfully created");
            return ResponseEntity.ok(new InvitationResponse(invitation.getId(), token, invitation.getExpiresAt()));
        } catch(IllegalArgumentException ex) {
            TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
            LOGGER.error("Failed to create invitation: " + ex.getMessage());
            LOGGER.debug("Stack trace: ", ex);
            return ResponseEntity.status(400).body(new ErrorResponse(ex.getMessage()));
        } catch(Exception ex) {
            TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
            LOGGER.error("Failed to create invitation: " + ex.getMessage());
            LOGGER.debug("Stack trace: ", ex);
            return ResponseEntity.status(500).body(new ErrorResponse("Failed to create invitation"));
        }
    }

    @Transactional
    public ResponseEntity<?> deleteInvitation(UUID id) {
        LOGGER.info("Attempting to delete invitation");

        try {
            if(id == null)
                throw new IllegalArgumentException("Invitation ID is required");

            Invitation invitation = invitationRepository.findById(id)
                    .orElseThrow(() -> new NoSuchElementException("Invitation was not found"));

            invitationRepository.delete(invitation);
            LOGGER.info("Invitation successfully deleted");
            return ResponseEntity.ok(new InvitationResponse(invitation.getId(), null, invitation.getExpiresAt()));
        } catch(NoSuchElementException ex) {
            TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
            LOGGER.error("Failed to delete invitation: " + ex.getMessage());
            LOGGER.debug("Stack trace: ", ex);
            return ResponseEntity.status(404).body(new ErrorResponse(ex.getMessage()));
        } catch(IllegalArgumentException ex) {
            TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
            LOGGER.error("Failed to delete invitation: " + ex.getMessage());
            LOGGER.debug("Stack trace: ", ex);
            return ResponseEntity.status(400).body(new ErrorResponse(ex.getMessage()));
        } catch(Exception ex) {
            TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
            LOGGER.error("Failed to delete invitation: " + ex.getMessage());
            LOGGER.debug("Stack trace: ", ex);
            return ResponseEntity.status(500).body(new ErrorResponse("Failed to delete invitation"));
        }
    }

    @Transactional
    public ResponseEntity<?> deleteAllInvitations() {
        LOGGER.info("Attempting to delete all invitations");

        try {
            invitationRepository.deleteAll();
            LOGGER.info("All invitations successfully deleted");
            return ResponseEntity.ok().build();
        } catch(Exception ex) {
            TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
            LOGGER.error("Failed to delete all invitations: " + ex.getMessage());
            LOGGER.debug("Stack trace: ", ex);
            return ResponseEntity.status(500).body(new ErrorResponse("Failed to delete all invitations"));
        }
    }

    public ResponseEntity<?> getInviteOnly() {
        return ResponseEntity.ok(new InvitationStatusResponse(INVITE_ONLY));
    }

    public ResponseEntity<?> getAllInvitations() {
        LOGGER.info("Attempting to get all invitations");

        try {
            return ResponseEntity.ok(invitationRepository.findAll());
        } catch(Exception ex) {
            LOGGER.error("Failed to get all invitations: " + ex.getMessage());
            LOGGER.debug("Stack trace: ", ex);
            return ResponseEntity.status(500).body(new ErrorResponse("Failed to get all invitations"));
        }
    }

    public Invitation getValidInvitation(String email, String token) {
        if(token == null || token.isBlank())
            throw new IllegalArgumentException("Invitation is invalid or expired");

        Invitation invitation = invitationRepository.findByTokenHashForUpdate(hashToken(token))
                .orElseThrow(() -> new IllegalArgumentException("Invitation is invalid or expired"));

        if(invitation.isUsed() || invitation.getExpiresAt().isBefore(LocalDateTime.now()) || !invitation.getEmail().equals(email))
            throw new IllegalArgumentException("Invitation is invalid or expired");

        return invitation;
    }

    public void useInvitation(Invitation invitation) {
        invitation.setUsed(true);
        invitationRepository.save(invitation);
    }

    @Scheduled(fixedRateString = "${invitation.cleanup.interval}")
    public void deleteExpiredInvitations() {
        invitationRepository.deleteByUsedTrueOrExpiresAtBefore(LocalDateTime.now());
    }

    private String hashToken(String token) {
        try {
            MessageDigest messageDigest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(messageDigest.digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch(Exception ex) {
            LOGGER.error("Unable to hash invitation token: " + ex.getMessage());
            LOGGER.debug("Stack trace: ", ex);
            throw new IllegalStateException("Unable to hash invitation token", ex);
        }
    }
}
