package com.contractai.auth;

import com.contractai.auth.dto.*;
import com.contractai.rag.DeterministicEmbeddingTestConfig;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(DeterministicEmbeddingTestConfig.class)
class AuthVerificationAndResetTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private UserRepository userRepository;

    @SpyBean private EmailNotificationService emailNotificationService;

    @Test
    void supportsEmailVerificationPasswordResetCustom404AndSwagger() throws Exception {
        // 1. Reject disposable email domain
        var disposableReq = new RegisterRequest("bad@mailinator.com", "StrongPass!123", "Bad Domain", "US-CA");
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(disposableReq)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value("BAD_REQUEST"));

        // 2. Capture verification OTP on valid registration & verify email
        AtomicReference<String> capturedVerifyOtp = new AtomicReference<>();
        doAnswer(inv -> {
            capturedVerifyOtp.set(inv.getArgument(1));
            return null;
        }).when(emailNotificationService).sendVerificationCode(eq("realuser@contractai.test"), Mockito.anyString());

        var regReq = new RegisterRequest("realuser@contractai.test", "StrongPass!123", "Real User", "US-CA");
        MvcResult regRes = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(regReq)))
                .andExpect(status().isCreated())
                .andReturn();
        String accessToken = objectMapper.readTree(regRes.getResponse().getContentAsString())
                .path("data").path("accessToken").asText();

        assertThat(capturedVerifyOtp.get()).hasSize(6);

        // Duplicate registration with same email rejected (1 email = 1 account)
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(regReq)))
                .andExpect(status().isBadRequest());

        // Verify email with captured 6-digit OTP
        mockMvc.perform(post("/api/v1/auth/verify-email")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new VerifyEmailRequest("realuser@contractai.test", capturedVerifyOtp.get()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));

        assertThat(userRepository.findByEmailIgnoreCase("realuser@contractai.test").orElseThrow().isEmailVerified())
                .isTrue();

        // 3. Forgot password + Reset password flow
        AtomicReference<String> capturedResetOtp = new AtomicReference<>();
        doAnswer(inv -> {
            capturedResetOtp.set(inv.getArgument(1));
            return null;
        }).when(emailNotificationService).sendPasswordResetCode(eq("realuser@contractai.test"), Mockito.anyString());

        mockMvc.perform(post("/api/v1/auth/forgot-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new ForgotPasswordRequest("realuser@contractai.test"))))
                .andExpect(status().isOk());
        assertThat(capturedResetOtp.get()).hasSize(6);

        mockMvc.perform(post("/api/v1/auth/reset-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new ResetPasswordRequest("realuser@contractai.test", capturedResetOtp.get(), "NewStrongPass!456"))))
                .andExpect(status().isOk());

        // Log in with new password
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new LoginRequest("realuser@contractai.test", "NewStrongPass!456"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.accessToken").isNotEmpty());

        // 4. Custom JSON 404 for unknown API endpoint
        mockMvc.perform(get("/api/v1/does-not-exist")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value("NOT_FOUND"));

        // 5. OpenAPI / Swagger spec endpoint
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.info.title").value("ClauseGuard — Contract Intelligence & Compliance API"));
    }
}
