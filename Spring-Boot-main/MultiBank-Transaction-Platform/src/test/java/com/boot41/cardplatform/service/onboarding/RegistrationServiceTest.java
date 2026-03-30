package com.boot41.cardplatform.service.onboarding;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.boot41.cardplatform.idempotency.IdempotencyService;
import com.boot41.cardplatform.outbox.OutboxService;
import com.boot41.cardplatform.integration.onboarding.kyc.KycProviderPort;
import com.boot41.cardplatform.integration.onboarding.stripe.StripeCustomerPort;
import com.boot41.cardplatform.dto.onboarding.RegisterUserRequest;
import com.boot41.cardplatform.dto.onboarding.RegisterUserResponse;
import com.boot41.cardplatform.service.onboarding.RegistrationService;
import com.boot41.cardplatform.entity.onboarding.KycCaseEntity;
import com.boot41.cardplatform.repository.onboarding.KycCaseRepository;
import com.boot41.cardplatform.entity.onboarding.UserEntity;
import com.boot41.cardplatform.repository.onboarding.UserRepository;
import com.boot41.cardplatform.repository.security.UserRoleRepository;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

@ExtendWith(MockitoExtension.class)
class RegistrationServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private KycCaseRepository kycCaseRepository;

    @Mock
    private StripeCustomerPort stripeCustomerPort;

    @Mock
    private KycProviderPort kycProviderPort;

    @Mock
    private UserRoleRepository userRoleRepository;

    @Mock
    private IdempotencyService idempotencyService;

    @Mock
    private OutboxService outboxService;

    private PasswordEncoder passwordEncoder;

    @InjectMocks
    private RegistrationService registrationService;

    @BeforeEach
    void setUp() {
        passwordEncoder = new BCryptPasswordEncoder();
        ObjectMapper objectMapper = new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        registrationService = new RegistrationService(
                userRepository,
                kycCaseRepository,
                passwordEncoder,
                stripeCustomerPort,
                kycProviderPort,
                userRoleRepository,
                idempotencyService,
                outboxService,
                objectMapper);
    }

    @Test
    void registerUser_happyPath_returnsAcceptedResponse() {
        RegisterUserRequest request = new RegisterUserRequest(
                "Jane Doe",
                "jane@example.com",
                "+15551234567",
                "StrongPass#123",
                LocalDate.of(1996, 8, 11),
                "US",
                new RegisterUserRequest.Address("221B Baker Street", "New York", "NY", "10001"));

        when(idempotencyService.begin(any(), any(), any())).thenReturn(Optional.empty());
        when(userRepository.existsByEmail(any())).thenReturn(false);
        when(userRepository.existsByPhone(any())).thenReturn(false);
        when(stripeCustomerPort.createCustomer(any(), any())).thenReturn("cus_test_123");
        when(userRepository.save(any())).thenAnswer(invocation -> {
            UserEntity user = invocation.getArgument(0);
            user.setId(UUID.randomUUID());
            return user;
        });
        when(kycCaseRepository.save(any())).thenAnswer(invocation -> {
            KycCaseEntity kycCase = invocation.getArgument(0);
            if (kycCase.getId() == null) {
                kycCase.setId(UUID.randomUUID());
            }
            return kycCase;
        });

        RegisterUserResponse response = registrationService.registerUser(request, "idem-1");

        assertNotNull(response.userId());
        assertEquals("cus_test_123", response.stripeCustomerId());
        assertEquals("Registration accepted. KYC verification in progress.", response.message());
    }
}
