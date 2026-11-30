package com.j2ee.HaircutSchedule.controller;

import com.j2ee.HaircutSchedule.config.GraphQLConfig;
import com.j2ee.HaircutSchedule.dto.request.CreateBarberScheduleInput;
import com.j2ee.HaircutSchedule.dto.response.AvailableSlotResponse;
import com.j2ee.HaircutSchedule.dto.response.BarberScheduleResponse;
import com.j2ee.HaircutSchedule.dto.response.PageResponse;
import com.j2ee.HaircutSchedule.entity.User;
import com.j2ee.HaircutSchedule.enums.UserRole;
import com.j2ee.HaircutSchedule.service.BarberScheduleService;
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

@GraphQlTest(com.j2ee.HaircutSchedule.controller.graphql.BarberScheduleController.class)
@Import({
        GraphQLConfig.class,
        GraphQlControllerTestSupport.MethodSecurityConfiguration.class
})
class BarberScheduleControllerGraphQlTest {

    @Autowired
    private GraphQlTester graphQlTester;

    @MockitoBean
    private BarberScheduleService barberScheduleService;

    @AfterEach
    void clearAuthentication() {
        GraphQlControllerTestSupport.clearAuthentication();
    }

    @Test
    void barberSchedules_authenticated_returnsPage() {
        User barber = GraphQlControllerTestSupport.authenticate(UserRole.BARBER);
        when(barberScheduleService.getAllBarberSchedules(barber, 7, 2, 5, 1, false))
                .thenReturn(schedulePage());

        graphQlTester.document("""
                query {
                    barberSchedules(barberId: "7", page: 2, limit: 5, dateOfWeek: 1, isOff: false) {
                        items { id barberId }
                        pageInfo { total page limit pages }
                    }
                }
                """)
                .execute()
                .path("barberSchedules.items[0].id").entity(String.class).isEqualTo("20");

        verify(barberScheduleService).getAllBarberSchedules(barber, 7, 2, 5, 1, false);
    }

    @Test
    void barberSchedules_customerDenied() {
        GraphQlControllerTestSupport.authenticate(UserRole.CUSTOMER);
        var result = graphQlTester.document("""
                query { barberSchedules(barberId: "7") { items { id } pageInfo { total } } }
                """).execute();

        result.errors().satisfy(errors -> assertThat(errors).isNotEmpty());
        verifyNoInteractions(barberScheduleService);
    }

    @Test
    void createBarberSchedule_bindsInputObject() {
        User barber = GraphQlControllerTestSupport.authenticate(UserRole.BARBER);
        CreateBarberScheduleInput input = new CreateBarberScheduleInput(
                1, LocalTime.of(9, 0), LocalTime.of(17, 0), false
        );
        when(barberScheduleService.createBarberSchedule(
                barber, 7, input.dateOfWeek(), input.startTime(), input.endTime(), input.isOff()
        )).thenReturn(scheduleResponse());

        graphQlTester.document("""
                mutation {
                    createBarberSchedule(
                        barberId: "7"
                        input: { dateOfWeek: 1, startTime: "09:00:00", endTime: "17:00:00", isOff: false }
                    ) { id barberId dateOfWeek isOff }
                }
                """)
                .execute()
                .path("createBarberSchedule.barberId").entity(String.class).isEqualTo("7");

        verify(barberScheduleService).createBarberSchedule(
                barber, 7, 1, LocalTime.of(9, 0), LocalTime.of(17, 0), false
        );
    }

    @Test
    void createBarberSchedule_invalidId_returnsError() {
        GraphQlControllerTestSupport.authenticate(UserRole.BARBER);
        var result = graphQlTester.document("""
                mutation {
                    createBarberSchedule(
                        barberId: "invalid"
                        input: { dateOfWeek: 1, startTime: "09:00:00", endTime: "17:00:00" }
                    ) { id }
                }
                """).execute();

        result.errors().satisfy(errors -> assertThat(errors).isNotEmpty());
        verifyNoInteractions(barberScheduleService);
    }

    @Test
    void updateBarberSchedule_bindsInputObject() {
        User barber = GraphQlControllerTestSupport.authenticate(UserRole.BARBER);
        when(barberScheduleService.updateBarberSchedule(
                eq(barber),
                eq(7),
                eq(20),
                GraphQlControllerTestSupport.omittedArgumentValue(),
                GraphQlControllerTestSupport.providedArgumentValue(LocalTime.of(10, 0)),
                GraphQlControllerTestSupport.omittedArgumentValue(),
                GraphQlControllerTestSupport.omittedArgumentValue()
        )).thenReturn(scheduleResponse());

        graphQlTester.document("""
                mutation {
                    updateBarberSchedule(
                        barberId: "7"
                        scheduleId: "20"
                        input: { startTime: "10:00:00" }
                    ) { id }
                }
                """)
                .execute()
                .path("updateBarberSchedule.id").entity(String.class).isEqualTo("20");

        verify(barberScheduleService).updateBarberSchedule(
                eq(barber),
                eq(7),
                eq(20),
                GraphQlControllerTestSupport.omittedArgumentValue(),
                GraphQlControllerTestSupport.providedArgumentValue(LocalTime.of(10, 0)),
                GraphQlControllerTestSupport.omittedArgumentValue(),
                GraphQlControllerTestSupport.omittedArgumentValue()
        );
    }

    @Test
    void updateBarberSchedule_emptyInput_reachesServiceValidation() {
        User barber = GraphQlControllerTestSupport.authenticate(UserRole.BARBER);
        when(barberScheduleService.updateBarberSchedule(
                eq(barber),
                eq(7),
                eq(20),
                GraphQlControllerTestSupport.omittedArgumentValue(),
                GraphQlControllerTestSupport.omittedArgumentValue(),
                GraphQlControllerTestSupport.omittedArgumentValue(),
                GraphQlControllerTestSupport.omittedArgumentValue()
        )).thenThrow(new IllegalArgumentException("Schedule input is empty"));

        var result = graphQlTester.document("""
                mutation {
                    updateBarberSchedule(barberId: "7", scheduleId: "20", input: {}) { id }
                }
                """).execute();

        result.errors().satisfy(errors -> assertThat(errors).isNotEmpty());
        verify(barberScheduleService).updateBarberSchedule(
                eq(barber),
                eq(7),
                eq(20),
                GraphQlControllerTestSupport.omittedArgumentValue(),
                GraphQlControllerTestSupport.omittedArgumentValue(),
                GraphQlControllerTestSupport.omittedArgumentValue(),
                GraphQlControllerTestSupport.omittedArgumentValue()
        );
    }

    @Test
    void deleteBarberSchedule_success_returnsTrue() {
        User barber = GraphQlControllerTestSupport.authenticate(UserRole.BARBER);
        when(barberScheduleService.deleteBarberSchedule(barber, 7, 20)).thenReturn(true);

        graphQlTester.document("""
                mutation { deleteBarberSchedule(barberId: "7", scheduleId: "20") }
                """)
                .execute()
                .path("deleteBarberSchedule").entity(Boolean.class).isEqualTo(true);

        verify(barberScheduleService).deleteBarberSchedule(barber, 7, 20);
    }

    @Test
    void deleteBarberSchedule_wrongOwner_returnsError() {
        User barber = GraphQlControllerTestSupport.authenticate(UserRole.BARBER);
        when(barberScheduleService.deleteBarberSchedule(barber, 7, 20))
                .thenThrow(new IllegalArgumentException("Schedule belongs to another barber"));

        var result = graphQlTester.document("""
                mutation { deleteBarberSchedule(barberId: "7", scheduleId: "20") }
                """).execute();

        result.errors().satisfy(errors -> assertThat(errors).isNotEmpty());
    }

    @Test
    void availableSlots_defaultDurationIs30() {
        LocalDate date = LocalDate.of(2026, 12, 1);
        when(barberScheduleService.getAvailableSlots(7, date, 30))
                .thenReturn(AvailableSlotResponse.builder()
                        .bookingDate(date)
                        .slotDurationMinutes(30)
                        .availableSlots(List.of())
                        .build());

        graphQlTester.document("""
                query { availableSlots(barberId: "7", bookingDate: "2026-12-01") { slotDurationMinutes } }
                """)
                .execute()
                .path("availableSlots.slotDurationMinutes").entity(Integer.class).isEqualTo(30);

        verify(barberScheduleService).getAvailableSlots(7, date, 30);
    }

    @Test
    void availableSlots_customDuration() {
        LocalDate date = LocalDate.of(2026, 12, 1);
        when(barberScheduleService.getAvailableSlots(7, date, 45))
                .thenReturn(AvailableSlotResponse.builder()
                        .bookingDate(date)
                        .slotDurationMinutes(45)
                        .availableSlots(List.of())
                        .build());

        graphQlTester.document("""
                query {
                    availableSlots(barberId: "7", bookingDate: "2026-12-01", slotDurationMinutes: 45) {
                        slotDurationMinutes
                    }
                }
                """)
                .execute()
                .path("availableSlots.slotDurationMinutes").entity(Integer.class).isEqualTo(45);

        verify(barberScheduleService).getAvailableSlots(7, date, 45);
    }

    private PageResponse<BarberScheduleResponse> schedulePage() {
        return new PageResponse<>(
                List.of(scheduleResponse()),
                new PageResponse.PageInfo(1, 2, 5, 1)
        );
    }

    private BarberScheduleResponse scheduleResponse() {
        return BarberScheduleResponse.builder()
                .id(20)
                .barberId(7)
                .dateOfWeek(1)
                .startTime(LocalTime.of(9, 0))
                .endTime(LocalTime.of(17, 0))
                .isOff(false)
                .build();
    }
}
