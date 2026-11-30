package com.j2ee.HaircutSchedule.controller;

import com.j2ee.HaircutSchedule.config.GraphQLConfig;
import com.j2ee.HaircutSchedule.dto.response.BookingResponse;
import com.j2ee.HaircutSchedule.dto.response.PageResponse;
import com.j2ee.HaircutSchedule.entity.User;
import com.j2ee.HaircutSchedule.enums.BookingStatus;
import com.j2ee.HaircutSchedule.enums.UserRole;
import com.j2ee.HaircutSchedule.service.BookingService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.graphql.test.autoconfigure.GraphQlTest;
import org.springframework.context.annotation.Import;
import org.springframework.graphql.test.tester.GraphQlTester;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

@GraphQlTest(com.j2ee.HaircutSchedule.controller.graphql.BookingController.class)
@Import({
        GraphQLConfig.class,
        GraphQlControllerTestSupport.MethodSecurityConfiguration.class
})
class BookingControllerGraphQlTest {

    @Autowired
    private GraphQlTester graphQlTester;

    @MockitoBean
    private BookingService bookingService;

    @AfterEach
    void clearAuthentication() {
        GraphQlControllerTestSupport.clearAuthentication();
    }

    @Test
    void bookings_authenticated_returnsPage() {
        User user = GraphQlControllerTestSupport.authenticate(UserRole.ADMIN);
        LocalDate date = LocalDate.of(2026, 12, 1);
        when(bookingService.getAllBookings(user, 2, 5, date, BookingStatus.PENDING, 3, 4))
                .thenReturn(bookingPage());

        graphQlTester.document("""
                query {
                    bookings(
                        page: 2
                        limit: 5
                        bookingDate: "2026-12-01"
                        status: PENDING
                        barberId: "3"
                        customerId: "4"
                    ) {
                        items { id status }
                        pageInfo { total page limit pages }
                    }
                }
                """)
                .execute()
                .path("bookings.items[0].id").entity(String.class).isEqualTo("25");

        verify(bookingService).getAllBookings(user, 2, 5, date, BookingStatus.PENDING, 3, 4);
    }

    @Test
    void bookings_anonymousDenied() {
        var result = graphQlTester.document("query { bookings { items { id } pageInfo { total } } }").execute();

        result.errors().satisfy(errors -> assertThat(errors).isNotEmpty());
        verifyNoInteractions(bookingService);
    }

    @Test
    void booking_authenticated_returnsDetail() {
        User user = GraphQlControllerTestSupport.authenticate(UserRole.CUSTOMER);
        when(bookingService.getBookingById(user, 25)).thenReturn(bookingResponse());

        graphQlTester.document("query { booking(id: \"25\") { id status } }")
                .execute()
                .path("booking.id").entity(String.class).isEqualTo("25");

        verify(bookingService).getBookingById(user, 25);
    }

    @Test
    void booking_invalidId_returnsGraphQlError() {
        GraphQlControllerTestSupport.authenticate(UserRole.CUSTOMER);
        var result = graphQlTester.document("query { booking(id: \"invalid\") { id } }").execute();

        result.errors().satisfy(errors -> assertThat(errors).isNotEmpty());
        verifyNoInteractions(bookingService);
    }

    @Test
    void createBooking_bindsAllFieldsFromInput() {
        User customer = GraphQlControllerTestSupport.authenticate(UserRole.CUSTOMER);
        LocalDate date = LocalDate.of(2026, 12, 1);
        LocalTime time = LocalTime.of(9, 30);
        when(bookingService.createBooking(customer, 3, date, time, List.of(1, 2)))
                .thenReturn(bookingResponse());

        graphQlTester.document("""
                mutation {
                    createBooking(input: {
                        barberId: "3"
                        bookingDate: "2026-12-01"
                        startTime: "09:30:00"
                        serviceIds: [1, 2]
                    }) { id }
                }
                """)
                .execute()
                .path("createBooking.id").entity(String.class).isEqualTo("25");

        verify(bookingService).createBooking(customer, 3, date, time, List.of(1, 2));
    }

    @Test
    void createBooking_nonCustomerDenied() {
        GraphQlControllerTestSupport.authenticate(UserRole.BARBER);
        var result = graphQlTester.document("""
                mutation {
                    createBooking(input: {
                        barberId: "3"
                        bookingDate: "2026-12-01"
                        startTime: "09:30:00"
                        serviceIds: [1]
                    }) { id }
                }
                """).execute();

        result.errors().satisfy(errors -> assertThat(errors).isNotEmpty());
        verifyNoInteractions(bookingService);
    }

    @Test
    void cancelBooking_authenticated_success() {
        User user = GraphQlControllerTestSupport.authenticate(UserRole.CUSTOMER);
        when(bookingService.cancelBooking(user, 25)).thenReturn(bookingResponse());

        graphQlTester.document("mutation { cancelBooking(bookingId: \"25\") { id status } }")
                .execute()
                .path("cancelBooking.id").entity(String.class).isEqualTo("25");

        verify(bookingService).cancelBooking(user, 25);
    }

    @Test
    void rescheduleBooking_bindsInput() {
        User user = GraphQlControllerTestSupport.authenticate(UserRole.CUSTOMER);
        when(bookingService.updateBookingSchedule(
                eq(user),
                eq(25),
                GraphQlControllerTestSupport.omittedArgumentValue(),
                GraphQlControllerTestSupport.providedArgumentValue(LocalTime.of(10, 0))
        )).thenReturn(bookingResponse());

        graphQlTester.document("""
                mutation {
                    rescheduleBooking(bookingId: "25", input: { startTime: "10:00:00" }) { id }
                }
                """)
                .execute()
                .path("rescheduleBooking.id").entity(String.class).isEqualTo("25");

        verify(bookingService).updateBookingSchedule(
                eq(user),
                eq(25),
                GraphQlControllerTestSupport.omittedArgumentValue(),
                GraphQlControllerTestSupport.providedArgumentValue(LocalTime.of(10, 0))
        );
    }

    @Test
    void updateBookingStatus_adminOrBarber_success() {
        User barber = GraphQlControllerTestSupport.authenticate(UserRole.BARBER);
        when(bookingService.updateBookingStatus(barber, 25, BookingStatus.CONFIRMED))
                .thenReturn(bookingResponse());

        graphQlTester.document("""
                mutation { updateBookingStatus(bookingId: "25", status: CONFIRMED) { id status } }
                """)
                .execute()
                .path("updateBookingStatus.id").entity(String.class).isEqualTo("25");

        verify(bookingService).updateBookingStatus(barber, 25, BookingStatus.CONFIRMED);
    }

    @Test
    void updateBookingStatus_customerDenied() {
        GraphQlControllerTestSupport.authenticate(UserRole.CUSTOMER);
        var result = graphQlTester.document("""
                mutation { updateBookingStatus(bookingId: "25", status: CONFIRMED) { id } }
                """).execute();

        result.errors().satisfy(errors -> assertThat(errors).isNotEmpty());
        verifyNoInteractions(bookingService);
    }

    private PageResponse<BookingResponse> bookingPage() {
        return new PageResponse<>(
                List.of(bookingResponse()),
                new PageResponse.PageInfo(1, 2, 5, 1)
        );
    }

    private BookingResponse bookingResponse() {
        return BookingResponse.builder()
                .id(25)
                .customerId(4)
                .barberId(3)
                .bookingDate(LocalDate.of(2026, 12, 1))
                .startTime(LocalTime.of(9, 30))
                .endTime(LocalTime.of(10, 0))
                .totalPrice(java.math.BigDecimal.valueOf(100))
                .status(BookingStatus.PENDING)
                .services(List.of())
                .build();
    }
}
