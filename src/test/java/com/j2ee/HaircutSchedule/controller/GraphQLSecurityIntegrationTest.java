package com.j2ee.HaircutSchedule.controller;

import com.j2ee.HaircutSchedule.config.GraphQLConfig;
import com.j2ee.HaircutSchedule.controller.graphql.BarberScheduleController;
import com.j2ee.HaircutSchedule.controller.graphql.BookingController;
import com.j2ee.HaircutSchedule.controller.graphql.ServiceController;
import com.j2ee.HaircutSchedule.controller.graphql.UserController;
import com.j2ee.HaircutSchedule.dto.response.BookingResponse;
import com.j2ee.HaircutSchedule.dto.response.PageResponse;
import com.j2ee.HaircutSchedule.dto.response.ServiceResponse;
import com.j2ee.HaircutSchedule.entity.User;
import com.j2ee.HaircutSchedule.enums.BookingStatus;
import com.j2ee.HaircutSchedule.enums.UserRole;
import com.j2ee.HaircutSchedule.security.CustomUserDetails;
import com.j2ee.HaircutSchedule.service.BarberScheduleService;
import com.j2ee.HaircutSchedule.service.BookingService;
import com.j2ee.HaircutSchedule.service.ServiceService;
import com.j2ee.HaircutSchedule.service.UserService;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.graphql.test.autoconfigure.GraphQlTest;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.graphql.test.tester.GraphQlTester;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@GraphQlTest
@Import({
        GraphQLConfig.class,
        GraphQLSecurityIntegrationTest.MethodSecurityConfig.class,
        ServiceController.class,
        UserController.class,
        BookingController.class,
        BarberScheduleController.class
})
class GraphQLSecurityIntegrationTest {

    @Autowired
    private GraphQlTester graphQlTester;

    @MockitoBean
    private ServiceService serviceService;

    @MockitoBean
    private UserService userService;

    @MockitoBean
    private BookingService bookingService;

    @MockitoBean
    private BarberScheduleService barberScheduleService;

    @Configuration
    @EnableMethodSecurity
    static class MethodSecurityConfig {
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private CustomUserDetails authenticate(UserRole role, int id) {
        User user = User.builder()
                .id(id)
                .fullName(role.name() + " User")
                .email(role.name().toLowerCase() + id + "@example.com")
                .role(role)
                .isActive(true)
                .build();

        CustomUserDetails principal = new CustomUserDetails(user);
        UsernamePasswordAuthenticationToken authentication =
                new UsernamePasswordAuthenticationToken(
                        principal,
                        null,
                        principal.getAuthorities()
                );
        SecurityContextHolder.getContext().setAuthentication(authentication);
        return principal;
    }

    private void assertAuthorizationError(GraphQlTester.Response result) {
        result.errors().satisfy(errors -> {
            assertThat(errors).isNotEmpty();
        });
    }

    @Test
    void anonymousCanQueryPublicServices() {
        ServiceResponse item = ServiceResponse.builder()
                .id(1)
                .name("Cắt tóc nam")
                .price(new BigDecimal("100000"))
                .durationMinutes(30)
                .isActive(true)
                .build();
        PageResponse<ServiceResponse> page = new PageResponse<>(
                List.of(item),
                new PageResponse.PageInfo(1, 1, 10, 1)
        );

        when(serviceService.getPublicServices(
                nullable(Integer.class),
                nullable(Integer.class),
                nullable(String.class),
                nullable(BigDecimal.class),
                nullable(BigDecimal.class),
                nullable(Integer.class),
                nullable(Integer.class)
        )).thenReturn(page);

        graphQlTester.document("""
                query {
                    services(page: 1, limit: 10) {
                        items { id name }
                        pageInfo { total page limit pages }
                    }
                }
                """)
                .execute()
                .path("services.items[0].name")
                .entity(String.class)
                .isEqualTo("Cắt tóc nam");

        verify(serviceService).getPublicServices(
                eq(1), eq(10), eq(null), eq(null), eq(null), eq(null), eq(null)
        );
    }

    @Test
    void anonymousCannotQueryMe() {
        var result = graphQlTester.document("""
                query {
                    me { id email role }
                }
                """).execute();

        assertAuthorizationError(result);
        verifyNoInteractions(userService);
    }

    @Test
    @WithMockUser(authorities = "CUSTOMER")
    void customerCannotQueryAdminServices() {
        var result = graphQlTester.document("""
                query {
                    adminServices(page: 1, limit: 10) {
                        items { id name isActive }
                    }
                }
                """).execute();

        assertAuthorizationError(result);
        verify(serviceService, never()).getAdminServices(
                any(), any(), any(), any(), any(), any(), any(), any()
        );
    }

    @Test
    @WithMockUser(authorities = "ADMIN")
    void adminCanQueryAdminServices() {
        ServiceResponse item = ServiceResponse.builder()
                .id(7)
                .name("Admin service")
                .price(new BigDecimal("150000"))
                .durationMinutes(45)
                .isActive(true)
                .build();
        PageResponse<ServiceResponse> page = new PageResponse<>(
                List.of(item),
                new PageResponse.PageInfo(1, 1, 10, 1)
        );

        when(serviceService.getAdminServices(
                nullable(Integer.class),
                nullable(Integer.class),
                nullable(String.class),
                nullable(BigDecimal.class),
                nullable(BigDecimal.class),
                nullable(Integer.class),
                nullable(Integer.class),
                nullable(Boolean.class)
        )).thenReturn(page);

        graphQlTester.document("""
                query {
                    adminServices(page: 1, limit: 10) {
                        items { id name isActive }
                    }
                }
                """)
                .execute()
                .path("adminServices.items[0].name")
                .entity(String.class)
                .isEqualTo("Admin service");
    }

    @Test
    @WithMockUser(authorities = "CUSTOMER")
    void customerCannotCreateService() {
        var result = graphQlTester.document("""
                mutation {
                    createService(input: {
                        name: "Forbidden"
                        price: 100000
                        durationMinutes: 30
                    }) {
                        id
                        name
                    }
                }
                """).execute();

        assertAuthorizationError(result);
        verifyNoInteractions(serviceService);
    }

    @Test
    @WithMockUser(authorities = "CUSTOMER")
    void customerCanCreateOwnBookingOnlyThroughBookingFlow() {
        CustomUserDetails customer = authenticate(UserRole.CUSTOMER, 1);

        BookingResponse response = BookingResponse.builder()
                .id(100)
                .customerId(customer.getUser().getId())
                .barberId(2)
                .bookingDate(LocalDate.of(2026, 12, 1))
                .startTime(LocalTime.of(9, 0))
                .endTime(LocalTime.of(9, 30))
                .totalPrice(new BigDecimal("100000"))
                .status(BookingStatus.PENDING)
                .services(List.of())
                .build();

        when(bookingService.createBooking(
                eq(customer.getUser()),
                eq(2),
                eq(LocalDate.of(2026, 12, 1)),
                eq(LocalTime.of(9, 0)),
                eq(List.of(1))
        )).thenReturn(response);

        graphQlTester.document("""
                mutation {
                    createBooking(input: {
                        barberId: "2"
                        bookingDate: "2026-12-01"
                        startTime: "09:00"
                        serviceIds: [1]
                    }) {
                        id
                        customerId
                    }
                }
                """)
                .execute()
                .path("createBooking.customerId")
                .entity(Integer.class)
                .isEqualTo(1);

        verify(bookingService).createBooking(
                eq(customer.getUser()),
                eq(2),
                eq(LocalDate.of(2026, 12, 1)),
                eq(LocalTime.of(9, 0)),
                eq(List.of(1))
        );
    }

    @Test
    @WithMockUser(authorities = "BARBER")
    void barberCannotAccessAnotherBarbersSchedule() {
        CustomUserDetails barberA = authenticate(UserRole.BARBER, 1);

        when(barberScheduleService.getAllBarberSchedules(
                eq(barberA.getUser()),
                eq(2),
                eq(1),
                eq(10),
                eq(null),
                eq(null)
        )).thenThrow(new AccessDeniedException("You cannot access this barber's schedule"));

        var result = graphQlTester.document("""
                query {
                    barberSchedules(barberId: "2", page: 1, limit: 10) {
                        items { id barberId dateOfWeek }
                    }
                }
                """).execute();

        assertAuthorizationError(result);
        verify(barberScheduleService).getAllBarberSchedules(
                eq(barberA.getUser()),
                eq(2),
                eq(1),
                eq(10),
                eq(null),
                eq(null)
        );
    }

    @Test
    @WithMockUser(authorities = "BARBER")
    void barberCannotChangeAnotherBarbersBookingStatus() {
        CustomUserDetails barberA = authenticate(UserRole.BARBER, 1);

        when(bookingService.updateBookingStatus(
                eq(barberA.getUser()),
                eq(100),
                eq(BookingStatus.CONFIRMED)
        )).thenThrow(new AccessDeniedException(
                "Only the assigned barber or admin can update booking status"
        ));

        var result = graphQlTester.document("""
                mutation {
                    updateBookingStatus(
                        bookingId: "100"
                        status: CONFIRMED
                    ) {
                        id
                        status
                    }
                }
                """).execute();

        assertAuthorizationError(result);
        verify(bookingService).updateBookingStatus(
                eq(barberA.getUser()),
                eq(100),
                eq(BookingStatus.CONFIRMED)
        );
    }
}
