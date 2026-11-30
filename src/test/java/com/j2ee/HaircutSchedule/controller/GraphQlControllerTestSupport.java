package com.j2ee.HaircutSchedule.controller;

import com.j2ee.HaircutSchedule.entity.User;
import com.j2ee.HaircutSchedule.enums.UserRole;
import com.j2ee.HaircutSchedule.security.CustomUserDetails;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.graphql.data.ArgumentValue;

import java.util.Objects;

import static org.mockito.ArgumentMatchers.argThat;

final class GraphQlControllerTestSupport {

    private GraphQlControllerTestSupport() {}

    @TestConfiguration(proxyBeanMethods = false)
    @EnableMethodSecurity
    static class MethodSecurityConfiguration {}

    static User authenticate(UserRole role) {
        User user = User.builder()
                .id(7)
                .fullName("Test " + role)
                .email(role.name().toLowerCase() + "@example.com")
                .phone("0901234567")
                .hashedPassword("hashed-password")
                .role(role)
                .isActive(true)
                .build();
        CustomUserDetails principal = new CustomUserDetails(user);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(
                        principal,
                        principal.getPassword(),
                        principal.getAuthorities()
                )
        );
        return user;
    }

    static User user(UserRole role) {
        return User.builder()
                .id(7)
                .fullName("Test " + role)
                .email(role.name().toLowerCase() + "@example.com")
                .phone("0901234567")
                .hashedPassword("hashed-password")
                .role(role)
                .isActive(true)
                .build();
    }

    static void clearAuthentication() {
        SecurityContextHolder.clearContext();
    }

    static <T> ArgumentValue<T> providedArgumentValue(T expected) {
        return argThat(actual ->
                actual != null && !actual.isOmitted() && Objects.equals(actual.value(), expected)
        );
    }

    static <T> ArgumentValue<T> omittedArgumentValue() {
        return argThat(actual -> actual != null && actual.isOmitted());
    }
}
