package com.example.dms.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.example.dms.common.TenantContext;
import com.example.dms.user.AppUser;
import com.example.dms.user.AppUserRepository;
import io.jsonwebtoken.Jwts;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.User;
import org.springframework.test.util.ReflectionTestUtils;

class JwtAuthenticationFilterTest {

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
        TenantContext.clear();
    }

    @Test
    void rejectsTokenWithMissingTenantOrUserClaimsWith401() throws Exception {
        JwtService jwtService = createJwtService();
        AppUserRepository userRepository = mock(AppUserRepository.class);
        DmsUserDetailsService userDetailsService = mock(DmsUserDetailsService.class);
        JwtAuthenticationFilter filter = new JwtAuthenticationFilter(jwtService, userDetailsService, userRepository);

        String missingClaimsToken = Jwts.builder()
            .subject("owner")
            .issuedAt(Date.from(Instant.now()))
            .expiration(Date.from(Instant.now().plusSeconds(300)))
            .signWith(jwtService.key())
            .compact();

        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/products");
        request.addHeader("Authorization", "Bearer " + missingClaimsToken);
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    @Test
    void rejectsTokenWhenClaimsDisagreeWithDatabaseUser() throws Exception {
        JwtService jwtService = createJwtService();
        AppUserRepository userRepository = mock(AppUserRepository.class);
        DmsUserDetailsService userDetailsService = mock(DmsUserDetailsService.class);
        JwtAuthenticationFilter filter = new JwtAuthenticationFilter(jwtService, userDetailsService, userRepository);

        AppUser dbUser = AppUser.builder().id(10L).tenantId(1L).username("owner").active(true).tokenVersion(0L).build();
        when(userRepository.findByTenantIdAndUsernameIgnoreCase(1L, "owner")).thenReturn(Optional.of(dbUser));

        AppUser forgedClaimsUser = AppUser.builder().id(10L).tenantId(99L).username("owner").active(true).tokenVersion(0L).build();
        String mismatchedToken = jwtService.token(forgedClaimsUser);

        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/products");
        request.addHeader("Authorization", "Bearer " + mismatchedToken);
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    @Test
    void rejectsTokenWhenTokenVersionIsStale() throws Exception {
        JwtService jwtService = createJwtService();
        AppUserRepository userRepository = mock(AppUserRepository.class);
        DmsUserDetailsService userDetailsService = mock(DmsUserDetailsService.class);
        JwtAuthenticationFilter filter = new JwtAuthenticationFilter(jwtService, userDetailsService, userRepository);

        AppUser dbUser = AppUser.builder().id(10L).tenantId(2L).username("owner").active(true).tokenVersion(2L).build();
        when(userRepository.findByTenantIdAndUsernameIgnoreCase(2L, "owner")).thenReturn(Optional.of(dbUser));

        AppUser staleTokenUser = AppUser.builder().id(10L).tenantId(2L).username("owner").active(true).tokenVersion(1L).build();
        String staleToken = jwtService.token(staleTokenUser);

        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/products");
        request.addHeader("Authorization", "Bearer " + staleToken);
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    @Test
    void populatesSecurityAndTenantContextFromDatabaseUserOnValidToken() throws Exception {
        JwtService jwtService = createJwtService();
        AppUserRepository userRepository = mock(AppUserRepository.class);
        DmsUserDetailsService userDetailsService = mock(DmsUserDetailsService.class);
        JwtAuthenticationFilter filter = new JwtAuthenticationFilter(jwtService, userDetailsService, userRepository);

        AppUser dbUser = AppUser.builder().id(10L).tenantId(2L).username("owner").active(true).tokenVersion(1L).build();
        when(userRepository.findByTenantIdAndUsernameIgnoreCase(2L, "owner")).thenReturn(Optional.of(dbUser));
        when(userDetailsService.toUserDetails(dbUser)).thenReturn(
            User.withUsername("owner")
                .password("hash")
                .authorities(List.of(new SimpleGrantedAuthority("PRODUCT_VIEW")))
                .build()
        );

        String validToken = jwtService.token(dbUser);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/products");
        request.addHeader("Authorization", "Bearer " + validToken);
        MockHttpServletResponse response = new MockHttpServletResponse();

        final Long[] observedTenant = new Long[1];
        final Long[] observedUser = new Long[1];
        filter.doFilter(request, response, (req, res) -> {
            observedTenant[0] = TenantContext.tenant();
            observedUser[0] = TenantContext.user();
        });

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(observedTenant[0]).isEqualTo(2L);
        assertThat(observedUser[0]).isEqualTo(10L);
        assertThat(TenantContext.tenant()).isNull();
    }

    private JwtService createJwtService() {
        JwtService jwtService = new JwtService(new MockEnvironment().withProperty("spring.profiles.active", "test"));
        ReflectionTestUtils.setField(jwtService, "secret", "dms-lite-test-only-secret-key-at-least-32-bytes");
        ReflectionTestUtils.setField(jwtService, "previousSecret", "");
        ReflectionTestUtils.setField(jwtService, "minutes", 15L);
        return jwtService;
    }
}
