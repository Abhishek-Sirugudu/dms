package com.example.dms.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.dms.tenant.Tenant;
import com.example.dms.tenant.TenantRepository;
import com.example.dms.user.AppUser;
import com.example.dms.user.AppUserRepository;
import com.example.dms.user.Role;
import com.example.dms.user.RoleRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@SpringBootTest(properties = {"app.demo.enabled=true", "app.ai.gemini.enabled=false"})
@ActiveProfiles({"test", "demo"})
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class AuthLifecycleIntegrationTest {

    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private TenantRepository tenantRepository;
    @Autowired private AppUserRepository userRepository;
    @Autowired private RoleRepository roleRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JdbcTemplate jdbcTemplate;

    @Test
    void loginLockoutAfterFiveFailuresReturns429WithRetryAfterAndAudits() throws Exception {
        String ip = "198.51.100.42";
        for (int i = 0; i < 5; i++) {
            mvc.perform(post("/api/auth/login")
                    .header("X-Forwarded-For", ip)
                    .header("User-Agent", "AuditTestAgent/1.0")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(Map.of(
                        "tenantCode", "demo",
                        "username", "sale",
                        "password", "wrong-password-" + i
                    ))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Bad credentials"));
        }

        mvc.perform(post("/api/auth/login")
                .header("X-Forwarded-For", ip)
                .header("User-Agent", "AuditTestAgent/1.0")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "tenantCode", "demo",
                    "username", "sale",
                    "password", "Demo@2026"
                ))))
            .andExpect(status().isTooManyRequests())
            .andExpect(header().exists("Retry-After"));

        Integer lockedCount = jdbcTemplate.queryForObject(
            "select count(*) from audit_logs where action = 'LOGIN_LOCKED' and ip_address = ?",
            Integer.class,
            ip
        );
        assertThat(lockedCount).isGreaterThanOrEqualTo(1);
    }

    @Test
    void refreshTokenRotationWorksAndReuseRevokesChain() throws Exception {
        MvcResult loginResult = mvc.perform(post("/api/auth/login")
                .header("X-Forwarded-For", "198.51.100.77")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "tenantCode", "demo",
                    "username", "accountant",
                    "password", "Demo@2026"
                ))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.accessToken").isNotEmpty())
            .andReturn();

        Cookie initialCookie = loginResult.getResponse().getCookie("dms_refresh_token");
        assertThat(initialCookie).isNotNull();
        assertThat(initialCookie.isHttpOnly()).isTrue();

        MvcResult refreshResult = mvc.perform(post("/api/auth/refresh")
                .cookie(initialCookie))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.accessToken").isNotEmpty())
            .andReturn();

        Cookie rotatedCookie = refreshResult.getResponse().getCookie("dms_refresh_token");
        assertThat(rotatedCookie).isNotNull();
        assertThat(rotatedCookie.getValue()).isNotEqualTo(initialCookie.getValue());

        // Reusing the old (already-rotated) refresh token must be rejected and revoke the rotated token too.
        mvc.perform(post("/api/auth/refresh").cookie(initialCookie))
            .andExpect(status().isUnauthorized());

        mvc.perform(post("/api/auth/refresh").cookie(rotatedCookie))
            .andExpect(status().isUnauthorized());
    }

    @Test
    void changePasswordInvalidatesOlderAccessTokensAndSupportsMultipleTenantsWithSameUsername() throws Exception {
        Tenant tenantA = tenantRepository.save(Tenant.builder().name("Alpha Co").tenantCode("alpha-co").active(true).build());
        Tenant tenantB = tenantRepository.save(Tenant.builder().name("Beta Co").tenantCode("beta-co").active(true).build());
        Role ownerRole = roleRepository.findByName("OWNER").orElseThrow();

        AppUser userA = userRepository.save(AppUser.builder()
            .tenantId(tenantA.getId())
            .username("sharedowner")
            .fullName("Alpha Owner")
            .passwordHash(passwordEncoder.encode("AlphaInitial#2026"))
            .active(true)
            .mustChangePassword(true)
            .tokenVersion(0L)
            .roles(new HashSet<>(Set.of(ownerRole)))
            .build());

        AppUser userB = userRepository.save(AppUser.builder()
            .tenantId(tenantB.getId())
            .username("sharedowner")
            .fullName("Beta Owner")
            .passwordHash(passwordEncoder.encode("BetaInitial#2026"))
            .active(true)
            .mustChangePassword(false)
            .tokenVersion(0L)
            .roles(new HashSet<>(Set.of(ownerRole)))
            .build());

        try {
            MvcResult loginA = mvc.perform(post("/api/auth/login")
                    .header("X-Forwarded-For", "198.51.100.88")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(Map.of(
                        "tenantCode", "alpha-co",
                        "username", "sharedowner",
                        "password", "AlphaInitial#2026"
                    ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.mustChangePassword").value(true))
                .andExpect(jsonPath("$.data.tenantCode").value("alpha-co"))
                .andReturn();

            JsonNode loginNodeA = objectMapper.readTree(loginA.getResponse().getContentAsString()).get("data");
            String oldTokenA = loginNodeA.get("accessToken").asText();

            // Verify tenant B can log in with the exact same username.
            mvc.perform(post("/api/auth/login")
                    .header("X-Forwarded-For", "198.51.100.89")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(Map.of(
                        "tenantCode", "beta-co",
                        "username", "sharedowner",
                        "password", "BetaInitial#2026"
                    ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.tenantCode").value("beta-co"));

            // Policy checks: too short / contains username -> 400
            mvc.perform(post("/api/auth/change-password")
                    .header("Authorization", "Bearer " + oldTokenA)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(Map.of(
                        "currentPassword", "AlphaInitial#2026",
                        "newPassword", "short"
                    ))))
                .andExpect(status().isBadRequest());

            mvc.perform(post("/api/auth/change-password")
                    .header("Authorization", "Bearer " + oldTokenA)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(Map.of(
                        "currentPassword", "AlphaInitial#2026",
                        "newPassword", "sharedowner1234"
                    ))))
                .andExpect(status().isBadRequest());

            // Valid change password clears mustChangePassword and bumps tokenVersion
            MvcResult changed = mvc.perform(post("/api/auth/change-password")
                    .header("Authorization", "Bearer " + oldTokenA)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(Map.of(
                        "currentPassword", "AlphaInitial#2026",
                        "newPassword", "AlphaStrongNew#2026"
                    ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.mustChangePassword").value(false))
                .andExpect(jsonPath("$.data.accessToken").isNotEmpty())
                .andReturn();

            String newTokenA = objectMapper.readTree(changed.getResponse().getContentAsString())
                .get("data").get("accessToken").asText();

            // Old token is now rejected with 401; new token works.
            mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + oldTokenA))
                .andExpect(status().isUnauthorized());
            mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + newTokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.mustChangePassword").value(false));
        } finally {
            jdbcTemplate.update("delete from refresh_tokens where user_id in (?, ?)", userA.getId(), userB.getId());
            jdbcTemplate.update("delete from audit_logs where tenant_id in (?, ?)", tenantA.getId(), tenantB.getId());
            jdbcTemplate.update("delete from user_roles where user_id in (?, ?)", userA.getId(), userB.getId());
            userRepository.deleteById(userA.getId());
            userRepository.deleteById(userB.getId());
            tenantRepository.deleteById(tenantA.getId());
            tenantRepository.deleteById(tenantB.getId());
        }
    }
}
