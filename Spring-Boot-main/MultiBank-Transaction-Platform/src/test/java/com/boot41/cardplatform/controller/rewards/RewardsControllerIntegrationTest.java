package com.boot41.cardplatform.controller.rewards;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.boot41.cardplatform.config.SecurityConfig;
import com.boot41.cardplatform.dto.rewards.RedeemRewardsResponse;
import com.boot41.cardplatform.dto.rewards.RewardBalanceResponse;
import com.boot41.cardplatform.entity.onboarding.UserStatus;
import com.boot41.cardplatform.exception.GlobalExceptionHandler;
import com.boot41.cardplatform.security.jwt.UserPrincipal;
import com.boot41.cardplatform.service.rewards.RewardQueryService;
import com.boot41.cardplatform.service.rewards.RewardRedemptionService;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = RewardsController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
class RewardsControllerIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private RewardQueryService rewardQueryService;

    @MockBean
    private RewardRedemptionService rewardRedemptionService;

    @Test
    void balance_authenticatedUser_returnsOk() throws Exception {
        UUID userId = UUID.randomUUID();
        when(rewardQueryService.getBalance(userId))
                .thenReturn(new RewardBalanceResponse(userId, 1200, 0, OffsetDateTime.now()));

        mockMvc.perform(get("/v1/user/rewards/balance")
                        .with(authentication(auth(userId))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.availablePoints").value(1200));
    }

    @Test
    void redeem_authenticatedUser_returnsAccepted() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID redemptionId = UUID.randomUUID();
        when(rewardRedemptionService.redeem(eq(userId), any(), eq("idem-r-1")))
                .thenReturn(new RedeemRewardsResponse(redemptionId, "COMPLETED", 200, 1000, OffsetDateTime.now()));

        String body = """
                {
                  "points":200,
                  "checkoutReference":"order-1",
                  "description":"Apply points"
                }
                """;

        mockMvc.perform(post("/v1/user/rewards/redeem")
                        .with(authentication(auth(userId)))
                        .header("Idempotency-Key", "idem-r-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("COMPLETED"));
    }

    private UsernamePasswordAuthenticationToken auth(UUID userId) {
        UserPrincipal principal = new UserPrincipal(
                userId,
                "rewards@example.com",
                "x",
                UserStatus.ACTIVE,
                List.of(new SimpleGrantedAuthority("ROLE_USER")));
        return new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities());
    }
}
