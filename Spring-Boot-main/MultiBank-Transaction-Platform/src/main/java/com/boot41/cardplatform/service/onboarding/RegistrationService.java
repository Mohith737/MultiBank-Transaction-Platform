package com.boot41.cardplatform.service.onboarding;

import com.boot41.cardplatform.exception.DuplicateResourceException;
import com.boot41.cardplatform.idempotency.IdempotencyReplay;
import com.boot41.cardplatform.idempotency.IdempotencyService;
import com.boot41.cardplatform.outbox.OutboxService;
import com.boot41.cardplatform.integration.onboarding.kyc.KycProviderPort;
import com.boot41.cardplatform.integration.onboarding.stripe.StripeCustomerPort;
import com.boot41.cardplatform.dto.onboarding.RegisterUserRequest;
import com.boot41.cardplatform.dto.onboarding.RegisterUserResponse;
import com.boot41.cardplatform.entity.onboarding.KycStatus;
import com.boot41.cardplatform.entity.onboarding.UserStatus;
import com.boot41.cardplatform.entity.security.UserRoleEntity;
import com.boot41.cardplatform.event.onboarding.KycSubmittedEvent;
import com.boot41.cardplatform.event.onboarding.UserRegisteredEvent;
import com.boot41.cardplatform.entity.onboarding.KycCaseEntity;
import com.boot41.cardplatform.repository.onboarding.KycCaseRepository;
import com.boot41.cardplatform.entity.onboarding.UserEntity;
import com.boot41.cardplatform.repository.onboarding.UserRepository;
import com.boot41.cardplatform.repository.security.UserRoleRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class RegistrationService {

    private static final String IDEMPOTENCY_SCOPE = "REGISTER_USER";

    private final UserRepository userRepository;
    private final KycCaseRepository kycCaseRepository;
    private final PasswordEncoder passwordEncoder;
    private final StripeCustomerPort stripeCustomerPort;
    private final KycProviderPort kycProviderPort;
    private final UserRoleRepository userRoleRepository;
    private final IdempotencyService idempotencyService;
    private final OutboxService outboxService;
    private final ObjectMapper objectMapper;

    @Transactional
    public RegisterUserResponse registerUser(RegisterUserRequest request, String idempotencyKey) {
        String requestPayload = toJson(request);
        Optional<IdempotencyReplay> replay = idempotencyService.begin(IDEMPOTENCY_SCOPE, idempotencyKey, requestPayload);
        if (replay.isPresent()) {
            log.info("Idempotency replay for register user with key={}", idempotencyKey);
            return fromJson(replay.get().responseBody(), RegisterUserResponse.class);
        }

        String normalizedEmail = request.email().trim().toLowerCase();
        String normalizedPhone = request.phone().trim();

        if (userRepository.existsByEmail(normalizedEmail)) {
            throw new DuplicateResourceException("Email already registered");
        }
        if (userRepository.existsByPhone(normalizedPhone)) {
            throw new DuplicateResourceException("Phone already registered");
        }

        String stripeCustomerId = stripeCustomerPort.createCustomer(request, idempotencyKey);

        UserEntity user = new UserEntity();
        user.setFullName(request.fullName().trim());
        user.setEmail(normalizedEmail);
        user.setPhone(normalizedPhone);
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setDateOfBirth(request.dateOfBirth());
        user.setCountryCode(request.countryCode());
        user.setStatus(UserStatus.PENDING_KYC);
        user.setStripeCustomerId(stripeCustomerId);
        user = userRepository.save(user);

        UserRoleEntity role = new UserRoleEntity();
        role.setUser(user);
        role.setRoleName("ROLE_USER");
        userRoleRepository.save(role);

        KycCaseEntity kycCase = new KycCaseEntity();
        kycCase.setUser(user);
        kycCase.setStatus(KycStatus.PENDING);
        kycCase.setSubmittedAt(OffsetDateTime.now());
        kycCase = kycCaseRepository.save(kycCase);

        String providerRefId = "mock_kyc_" + kycCase.getId();
        kycCase.setProviderRefId(providerRefId);
        kycCaseRepository.save(kycCase);

        outboxService.publish(
                "user.registered.v1",
                user.getId().toString(),
                new UserRegisteredEvent(user.getId(), user.getEmail(), user.getStripeCustomerId(), OffsetDateTime.now()));

        outboxService.publish(
                "kyc.submitted.v1",
                kycCase.getId().toString(),
                new KycSubmittedEvent(user.getId(), kycCase.getId(), OffsetDateTime.now()));

        kycProviderPort.submitForVerification(user.getId(), kycCase.getId());

        RegisterUserResponse response = new RegisterUserResponse(
                user.getId(),
                user.getStatus(),
                kycCase.getStatus(),
                user.getStripeCustomerId(),
                "Registration accepted. KYC verification in progress.");

        idempotencyService.complete(IDEMPOTENCY_SCOPE, idempotencyKey, 202, toJson(response));
        return response;
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to serialize JSON", ex);
        }
    }

    private <T> T fromJson(String value, Class<T> type) {
        try {
            return objectMapper.readValue(value, type);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to deserialize JSON", ex);
        }
    }
}
