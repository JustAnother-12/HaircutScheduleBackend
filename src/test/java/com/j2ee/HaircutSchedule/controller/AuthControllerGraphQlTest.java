package com.j2ee.HaircutSchedule.controller;

import com.j2ee.HaircutSchedule.config.GraphQLConfig;
import com.j2ee.HaircutSchedule.dto.response.AuthResponse;
import com.j2ee.HaircutSchedule.dto.response.MessageResponse;
import com.j2ee.HaircutSchedule.dto.response.RegistrationResult;
import com.j2ee.HaircutSchedule.dto.response.SessionResponse;
import com.j2ee.HaircutSchedule.enums.UserRole;
import com.j2ee.HaircutSchedule.service.AuthService;
import com.j2ee.HaircutSchedule.service.OAuthLoginTicketService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.graphql.test.autoconfigure.GraphQlTest;
import org.springframework.context.annotation.Import;
import org.springframework.graphql.test.tester.GraphQlTester;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

@GraphQlTest(com.j2ee.HaircutSchedule.controller.graphql.AuthController.class)
@Import({
        GraphQLConfig.class,
        GraphQlControllerTestSupport.MethodSecurityConfiguration.class
})
class AuthControllerGraphQlTest {

    @Autowired
    private GraphQlTester graphQlTester;

    @MockitoBean
    private AuthService authService;

    @MockitoBean
    private OAuthLoginTicketService ticketService;

    @AfterEach
    void clearAuthentication() {
        GraphQlControllerTestSupport.clearAuthentication();
    }

    @Test
    void register_acceptsRegisterInput() {
        when(authService.register("Test User", "user@example.com", "0901234567", "secret"))
                .thenReturn(new RegistrationResult("Check your email", "user@example.com"));

        graphQlTester.document("""
                mutation {
                    register(input: {
                        fullName: "Test User"
                        email: "user@example.com"
                        phone: "0901234567"
                        password: "secret"
                    }) {
                        email
                        message
                    }
                }
                """)
                .execute()
                .path("register.email").entity(String.class).isEqualTo("user@example.com");

        verify(authService).register("Test User", "user@example.com", "0901234567", "secret");
    }

    @Test
    void register_missingRequiredField_returnsError() {
        var result = graphQlTester.document("""
                mutation {
                    register(input: {
                        fullName: "Test User"
                        phone: "0901234567"
                    }) {
                        email
                    }
                }
                """).execute();

        result.errors().satisfy(errors -> assertThat(errors).isNotEmpty());
        verifyNoInteractions(authService);
    }

    @Test
    void confirmRegistration_success() {
        when(authService.confirmRegistration("valid-token")).thenReturn(authResponse());

        graphQlTester.document("""
                mutation {
                    confirmRegistration(token: "valid-token") {
                        email
                        accessToken
                        refreshToken
                        tokenType
                    }
                }
                """)
                .execute()
                .path("confirmRegistration.email").entity(String.class).isEqualTo("user@example.com");

        verify(authService).confirmRegistration("valid-token");
    }

    @Test
    void confirmRegistration_invalidToken_returnsError() {
        when(authService.confirmRegistration("expired-token"))
                .thenThrow(new IllegalArgumentException("Invalid registration token"));

        var result = graphQlTester.document("""
                mutation {
                    confirmRegistration(token: "expired-token") { email }
                }
                """).execute();

        result.errors().satisfy(errors -> assertThat(errors).isNotEmpty());
    }

    @Test
    void login_success() {
        when(authService.login("user@example.com", "secret")).thenReturn(authResponse());

        graphQlTester.document("""
                mutation {
                    login(email: "user@example.com", password: "secret") {
                        email
                        accessToken
                        refreshToken
                        tokenType
                    }
                }
                """)
                .execute()
                .path("login.accessToken").entity(String.class).isEqualTo("access-token");

        verify(authService).login("user@example.com", "secret");
    }

    @Test
    void login_invalidCredentials_returnsError() {
        when(authService.login("user@example.com", "wrong"))
                .thenThrow(new IllegalArgumentException("Invalid credentials"));

        var result = graphQlTester.document("""
                mutation {
                    login(email: "user@example.com", password: "wrong") { email }
                }
                """).execute();

        result.errors().satisfy(errors -> assertThat(errors).isNotEmpty());
    }

    @Test
    void refreshToken_success() {
        when(authService.refreshToken("refresh-token")).thenReturn(authResponse());

        graphQlTester.document("""
                mutation {
                    refreshToken(refreshToken: "refresh-token") {
                        email
                        accessToken
                        refreshToken
                    }
                }
                """)
                .execute()
                .path("refreshToken.email").entity(String.class).isEqualTo("user@example.com");

        verify(authService).refreshToken("refresh-token");
    }

    @Test
    void logout_success_returnsTrue() {
        graphQlTester.document("""
                mutation { logout(refreshToken: "refresh-token") }
                """)
                .execute()
                .path("logout").entity(Boolean.class).isEqualTo(true);

        verify(authService).logout("refresh-token");
    }

    @Test
    void requestPasswordReset_success() {
        when(authService.requestPasswordReset("user@example.com"))
                .thenReturn(new MessageResponse("Reset instructions sent"));

        graphQlTester.document("""
                mutation { requestPasswordReset(email: "user@example.com") { message } }
                """)
                .execute()
                .path("requestPasswordReset.message")
                .entity(String.class)
                .isEqualTo("Reset instructions sent");

        verify(authService).requestPasswordReset("user@example.com");
    }

    @Test
    void resetPassword_success() {
        when(authService.resetPassword("reset-token", "new-secret")).thenReturn(true);

        graphQlTester.document("""
                mutation {
                    resetPassword(token: "reset-token", newPassword: "new-secret")
                }
                """)
                .execute()
                .path("resetPassword").entity(Boolean.class).isEqualTo(true);

        verify(authService).resetPassword("reset-token", "new-secret");
    }

    @Test
    void exchangeSocialLogin_validCode_success() {
        when(ticketService.consume("ticket-code")).thenReturn(authResponse());

        graphQlTester.document("""
                mutation {
                    exchangeSocialLogin(code: "ticket-code") {
                        email
                        accessToken
                        refreshToken
                    }
                }
                """)
                .execute()
                .path("exchangeSocialLogin.email").entity(String.class).isEqualTo("user@example.com");

        verify(ticketService).consume("ticket-code");
    }

    @Test
    void activeDevices_authenticated_returnsSessions() {
        var user = GraphQlControllerTestSupport.authenticate(UserRole.CUSTOMER);
        when(authService.getActiveDevices(user))
                .thenReturn(List.of(SessionResponse.builder().id(21).build()));

        graphQlTester.document("""
                query { activeDevices { id } }
                """)
                .execute()
                .path("activeDevices[0].id").entity(Integer.class).isEqualTo(21);

        verify(authService).getActiveDevices(user);
    }

    @Test
    void logoutAll_authenticated_returnsTrue() {
        var user = GraphQlControllerTestSupport.authenticate(UserRole.CUSTOMER);

        graphQlTester.document("""
                mutation { logoutAll }
                """)
                .execute()
                .path("logoutAll").entity(Boolean.class).isEqualTo(true);

        verify(authService).logoutAll(user);
    }

    @Test
    void activeDevices_anonymous_denied() {
        var result = graphQlTester.document("query { activeDevices { id } }").execute();

        result.errors().satisfy(errors -> assertThat(errors).isNotEmpty());
        verifyNoInteractions(authService);
    }

    @Test
    void logoutAll_anonymous_denied() {
        var result = graphQlTester.document("mutation { logoutAll }").execute();

        result.errors().satisfy(errors -> assertThat(errors).isNotEmpty());
        verifyNoInteractions(authService);
    }

    private AuthResponse authResponse() {
        return AuthResponse.builder()
                .email("user@example.com")
                .accessToken("access-token")
                .refreshToken("refresh-token")
                .accessExpiresAt(OffsetDateTime.of(2026, 12, 1, 10, 0,0,0, ZoneOffset.UTC))
                .refreshExpiresAt(OffsetDateTime.of(2026, 12, 2, 10, 0,0,0, ZoneOffset.UTC))
                .tokenType("Bearer")
                .build();
    }
}
