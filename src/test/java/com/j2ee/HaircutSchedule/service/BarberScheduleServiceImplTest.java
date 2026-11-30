package com.j2ee.HaircutSchedule.service;

import com.j2ee.HaircutSchedule.dto.response.AvailableSlotResponse;
import com.j2ee.HaircutSchedule.dto.response.BarberScheduleResponse;
import com.j2ee.HaircutSchedule.dto.response.BookingResponse;
import com.j2ee.HaircutSchedule.dto.response.PageResponse;
import com.j2ee.HaircutSchedule.entity.BarberSchedule;
import com.j2ee.HaircutSchedule.entity.Booking;
import com.j2ee.HaircutSchedule.entity.Service;
import com.j2ee.HaircutSchedule.entity.User;
import com.j2ee.HaircutSchedule.enums.BookingStatus;
import com.j2ee.HaircutSchedule.enums.UserRole;
import com.j2ee.HaircutSchedule.exception.ResourceNotFoundException;
import com.j2ee.HaircutSchedule.mapper.BarberScheduleMapper;
import com.j2ee.HaircutSchedule.mapper.BookingMapper;
import com.j2ee.HaircutSchedule.repository.BarberScheduleRepository;
import com.j2ee.HaircutSchedule.repository.BookingRepository;
import com.j2ee.HaircutSchedule.repository.ServiceRepository;
import com.j2ee.HaircutSchedule.repository.UserRepository;
import com.j2ee.HaircutSchedule.service.impl.BarberScheduleServiceImpl;
import com.j2ee.HaircutSchedule.service.impl.BookingServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.graphql.data.ArgumentValue;
import org.springframework.security.access.AccessDeniedException;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class BarberScheduleServiceImplTest {

    @Mock private BookingRepository bookingRepository;
    @Mock private BarberScheduleRepository scheduleRepository;
    @Mock private UserRepository userRepository;
    @Mock private BarberScheduleMapper scheduleMapper;

    private BarberScheduleServiceImpl scheduleService;
    private final LocalDate today = LocalDate.of(2026, 11, 29);

    @BeforeEach
    void setUp() {
        scheduleService = new BarberScheduleServiceImpl(
                scheduleRepository, bookingRepository, userRepository, scheduleMapper
        );
    }

    private User user(int id, UserRole role) {
        return User.builder().id(id).fullName("User " + id).email("u" + id + "@test.com")
                .phone("0901234567").hashedPassword("hash").role(role).isActive(true).build();
    }

    private Booking booking(int id, User customer, User barber, BookingStatus status) {
        return Booking.builder().id(id).customer(customer).barber(barber)
                .bookingDate(today).startTime(LocalTime.of(9, 0)).endTime(LocalTime.of(9, 30))
                .totalPrice(BigDecimal.valueOf(100)).status(status).build();
    }

    private BarberSchedule schedule(int id, User barber, int dow, LocalTime start, LocalTime end, boolean off) {
        return BarberSchedule.builder().id(id).barber(barber).dateOfWeek(dow)
                .startTime(start).endTime(end).isOff(off).build();
    }

    // Barber schedule - list and access
    @Test void getSchedules_adminCanViewAnyBarber() {
        User admin = user(1, UserRole.ADMIN);
        BarberSchedule schedule = schedule(10, user(3, UserRole.BARBER), 0, LocalTime.of(8, 0), LocalTime.of(18, 0), false);
        when(scheduleRepository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(schedule), org.springframework.data.domain.PageRequest.of(0, 10), 1));
        when(scheduleMapper.toResponse(schedule)).thenReturn(BarberScheduleResponse.builder().id(10).barberId(3).build());
        PageResponse<BarberScheduleResponse> result = scheduleService.getAllBarberSchedules(admin, 3, 1, 10, null, null);
        assertThat(result.items()).hasSize(1);
        assertThat(result.pageInfo().total()).isEqualTo(1);
    }

    @Test void getSchedules_filterByDateOfWeek() {
        when(scheduleRepository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(), org.springframework.data.domain.PageRequest.of(0, 10), 0));
        scheduleService.getAllBarberSchedules(user(1, UserRole.ADMIN), 3, 1, 10, 2, null);
        verify(scheduleRepository).findAll(any(Specification.class), any(Pageable.class));
    }

    @Test void getSchedules_filterByIsOff() {
        when(scheduleRepository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(), org.springframework.data.domain.PageRequest.of(0, 10), 0));
        scheduleService.getAllBarberSchedules(user(1, UserRole.ADMIN), 3, 1, 10, null, true);
        verify(scheduleRepository).findAll(any(Specification.class), any(Pageable.class));
    }

    @Test void getSchedules_invalidDateOfWeek_rejected() {
        assertThatThrownBy(() -> scheduleService.getAllBarberSchedules(user(1, UserRole.ADMIN), 3, 1, 10, 7, null))
                .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(scheduleRepository);
    }

    @Test void getSchedules_customerCannotAccess() {
        assertThatThrownBy(() -> scheduleService.getAllBarberSchedules(user(2, UserRole.CUSTOMER), 3, 1, 10, null, null))
                .isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(scheduleRepository);
    }

    @Test void getScheduleById_notFound_throwsException() {
        when(scheduleRepository.findById(404)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> scheduleService.getBarberScheduleById(404))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    // Barber schedule - create/update/delete
    @Test void createSchedule_adminCreatesForBarber_success() {
        User barber = user(3, UserRole.BARBER);
        when(userRepository.findByIdAndRole(3, UserRole.BARBER)).thenReturn(Optional.of(barber));
        when(scheduleRepository.saveAndFlush(any(BarberSchedule.class))).thenAnswer(i -> {
            BarberSchedule s = i.getArgument(0); s.setId(10); return s;
        });
        when(scheduleRepository.findByBarber_IdAndDateOfWeekOrderByStartTimeAsc(3, 0)).thenReturn(List.of());
        when(scheduleMapper.toResponse(any(BarberSchedule.class))).thenAnswer(i -> {
            BarberSchedule s = i.getArgument(0);
            return BarberScheduleResponse.builder().id(s.getId()).barberId(3).dateOfWeek(0)
                    .startTime(s.getStartTime()).endTime(s.getEndTime()).isOff(s.isOff()).build();
        });
        BarberScheduleResponse result = scheduleService.createBarberSchedule(
                user(1, UserRole.ADMIN), 3, 0, LocalTime.of(8, 0), LocalTime.of(18, 0), false);
        assertThat(result.id()).isEqualTo(10);
        assertThat(result.dateOfWeek()).isEqualTo(0);
        assertThat(result.startTime()).isEqualTo(LocalTime.of(8, 0));
    }

    @Test void createSchedule_nonBarberTarget_rejected() {
        User customer = user(2, UserRole.CUSTOMER);
        assertThatThrownBy(() -> scheduleService.createBarberSchedule(
                user(1, UserRole.ADMIN), 2, 0, LocalTime.of(8, 0), LocalTime.of(18, 0), false))
                .isInstanceOf(ResourceNotFoundException.class);
        verify(scheduleRepository, never()).saveAndFlush(any());
    }

    @Test void createSchedule_barberCannotCreateForAnotherBarber() {
        assertThatThrownBy(() -> scheduleService.createBarberSchedule(
                user(3, UserRole.BARBER), 4, 0, LocalTime.of(8, 0), LocalTime.of(18, 0), false))
                .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(scheduleRepository, userRepository);
    }

    @Test void createSchedule_isOffTrue_success() {
        User barber = user(3, UserRole.BARBER);
        when(userRepository.findByIdAndRole(3, UserRole.BARBER)).thenReturn(Optional.of(barber));
        when(scheduleRepository.saveAndFlush(any(BarberSchedule.class))).thenAnswer(i -> {
            BarberSchedule s = i.getArgument(0); s.setId(10); return s;
        });
        when(scheduleMapper.toResponse(any(BarberSchedule.class))).thenAnswer(i -> {
            BarberSchedule s = i.getArgument(0);
            return BarberScheduleResponse.builder().id(10).isOff(s.isOff()).build();
        });
        BarberScheduleResponse result = scheduleService.createBarberSchedule(
                user(1, UserRole.ADMIN), 3, 0, LocalTime.of(8, 0), LocalTime.of(18, 0), true);
        assertThat(result.isOff()).isTrue();
        verify(scheduleRepository, never()).findByBarber_IdAndDateOfWeekOrderByStartTimeAsc(any(), any());
    }

    @Test void updateSchedule_onlyStartTime_success() {
        User barber = user(3, UserRole.BARBER);
        BarberSchedule schedule = schedule(10, barber, 0, LocalTime.of(8, 0), LocalTime.of(18, 0), false);
        when(scheduleRepository.findByIdAndBarber_Id(10, 3)).thenReturn(Optional.of(schedule));
        scheduleService.updateBarberSchedule(barber, 3, 10, ArgumentValue.omitted(),
                ArgumentValue.ofNullable(LocalTime.of(9, 0)), ArgumentValue.omitted(), ArgumentValue.omitted());
        assertThat(schedule.getStartTime()).isEqualTo(LocalTime.of(9, 0));
        assertThat(schedule.getEndTime()).isEqualTo(LocalTime.of(18, 0));
        assertThat(schedule.getDateOfWeek()).isEqualTo(0);
    }

    @Test void updateSchedule_onlyEndTime_success() {
        User barber = user(3, UserRole.BARBER);
        BarberSchedule schedule = schedule(10, barber, 0, LocalTime.of(8, 0), LocalTime.of(18, 0), false);
        when(scheduleRepository.findByIdAndBarber_Id(10, 3)).thenReturn(Optional.of(schedule));
        scheduleService.updateBarberSchedule(barber, 3, 10, ArgumentValue.omitted(),
                ArgumentValue.omitted(), ArgumentValue.ofNullable(LocalTime.of(17, 0)), ArgumentValue.omitted());
        assertThat(schedule.getEndTime()).isEqualTo(LocalTime.of(17, 0));
        assertThat(schedule.getStartTime()).isEqualTo(LocalTime.of(8, 0));
    }

    @Test void updateSchedule_onlyIsOff_success() {
        User barber = user(3, UserRole.BARBER);
        BarberSchedule schedule = schedule(10, barber, 0, LocalTime.of(8, 0), LocalTime.of(18, 0), false);
        when(scheduleRepository.findByIdAndBarber_Id(10, 3)).thenReturn(Optional.of(schedule));
        scheduleService.updateBarberSchedule(barber, 3, 10, ArgumentValue.omitted(),
                ArgumentValue.omitted(), ArgumentValue.omitted(), ArgumentValue.ofNullable(true));
        assertThat(schedule.isOff()).isTrue();
    }

    @Test void updateSchedule_explicitNullForStartTime_rejected() {
        User barber = user(3, UserRole.BARBER);
        BarberSchedule schedule = schedule(10, barber, 0, LocalTime.of(8, 0), LocalTime.of(18, 0), false);
        when(scheduleRepository.findByIdAndBarber_Id(10, 3)).thenReturn(Optional.of(schedule));
        assertThatThrownBy(() -> scheduleService.updateBarberSchedule(barber, 3, 10, ArgumentValue.omitted(),
                ArgumentValue.ofNullable(null), ArgumentValue.omitted(), ArgumentValue.omitted()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(schedule.getStartTime()).isEqualTo(LocalTime.of(8, 0));
    }

    @Test void updateSchedule_noFieldsProvided_rejected() {
        User barber = user(3, UserRole.BARBER);
        BarberSchedule schedule = schedule(10, barber, 0, LocalTime.of(8, 0), LocalTime.of(18, 0), false);
        when(scheduleRepository.findByIdAndBarber_Id(10, 3)).thenReturn(Optional.of(schedule));
        assertThatThrownBy(() -> scheduleService.updateBarberSchedule(barber, 3, 10,
                ArgumentValue.omitted(), ArgumentValue.omitted(), ArgumentValue.omitted(), ArgumentValue.omitted()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test void updateSchedule_scheduleNotBelongToBarber_rejected() {
        User barber = user(3, UserRole.BARBER);
        when(scheduleRepository.findByIdAndBarber_Id(10, 3)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> scheduleService.updateBarberSchedule(barber, 3, 10, ArgumentValue.ofNullable(1),
                ArgumentValue.omitted(), ArgumentValue.omitted(), ArgumentValue.omitted()))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test void deleteSchedule_validOwner_success() {
        User barber = user(3, UserRole.BARBER);
        BarberSchedule schedule = schedule(10, barber, 0, LocalTime.of(8, 0), LocalTime.of(18, 0), false);
        when(scheduleRepository.findByIdAndBarber_Id(10, 3)).thenReturn(Optional.of(schedule));
        assertThat(scheduleService.deleteBarberSchedule(barber, 3, 10)).isTrue();
        verify(scheduleRepository).delete((BarberSchedule) schedule);
    }

    @Test void deleteSchedule_adminCanDeleteAnyBarberSchedule() {
        BarberSchedule schedule = schedule(10, user(3, UserRole.BARBER), 0, LocalTime.of(8, 0), LocalTime.of(18, 0), false);
        when(scheduleRepository.findByIdAndBarber_Id(10, 3)).thenReturn(Optional.of(schedule));
        assertThat(scheduleService.deleteBarberSchedule(user(1, UserRole.ADMIN), 3, 10)).isTrue();
        verify(scheduleRepository).delete((BarberSchedule) schedule);
    }

    @Test void deleteSchedule_barberCannotDeleteOthersSchedule() {
        User barber = user(3, UserRole.BARBER);
        assertThatThrownBy(() -> scheduleService.deleteBarberSchedule(barber, 4, 10))
                .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(scheduleRepository);
    }

    @Test void deleteSchedule_scheduleNotFound_throwsException() {
        when(scheduleRepository.findByIdAndBarber_Id(404, 3)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> scheduleService.deleteBarberSchedule(user(3, UserRole.BARBER), 3, 404))
                .isInstanceOf(ResourceNotFoundException.class);
        verify(scheduleRepository, never()).delete(any(BarberSchedule.class));
    }

    @Test void createSchedule_doesNotDisableOtherWorkingSchedules() {
        User barber = user(3, UserRole.BARBER);
        BarberSchedule old = schedule(9, barber, 0, LocalTime.of(8, 0), LocalTime.of(12, 0), false);
        when(userRepository.findByIdAndRole(3, UserRole.BARBER)).thenReturn(Optional.of(barber));
        when(scheduleRepository.saveAndFlush(any(BarberSchedule.class))).thenAnswer(i -> {
            BarberSchedule s = i.getArgument(0); s.setId(10); return s;
        });
        when(scheduleRepository.findByBarber_IdAndDateOfWeekOrderByStartTimeAsc(3, 0)).thenReturn(List.of(old));
        scheduleService.createBarberSchedule(user(1, UserRole.ADMIN), 3, 0,
                LocalTime.of(13, 0), LocalTime.of(18, 0), false);
        assertThat(old.isOff()).isFalse();
    }

    @Test void updateSchedule_changeTime_success() {
        User barber = user(3, UserRole.BARBER);
        BarberSchedule schedule = schedule(10, barber, 0, LocalTime.of(8, 0), LocalTime.of(12, 0), false);
        when(scheduleRepository.findByIdAndBarber_Id(10, 3)).thenReturn(Optional.of(schedule));
        scheduleService.updateBarberSchedule(barber, 3, 10, ArgumentValue.ofNullable(1),
                ArgumentValue.ofNullable(LocalTime.of(9, 0)), ArgumentValue.ofNullable(LocalTime.of(13, 0)), ArgumentValue.omitted());
        assertThat(schedule.getDateOfWeek()).isEqualTo(1);
        assertThat(schedule.getStartTime()).isEqualTo(LocalTime.of(9, 0));
        assertThat(schedule.getEndTime()).isEqualTo(LocalTime.of(13, 0));
    }

    @Test void createSchedule_validInput_success() {
        createSchedule_adminCreatesForBarber_success();
    }

    @Test void createSchedule_customerCannotCreateSchedule() {
        assertThatThrownBy(() -> scheduleService.createBarberSchedule(
                user(2, UserRole.CUSTOMER), 3, 0, LocalTime.of(8, 0), LocalTime.of(18, 0), false))
                .isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(scheduleRepository, userRepository);
    }

    @Test void createSchedule_invalidTimeRange_throwsException() {
        User admin = user(1, UserRole.ADMIN);
        when(userRepository.findByIdAndRole(3, UserRole.BARBER)).thenReturn(Optional.of(user(3, UserRole.BARBER)));
        assertThatThrownBy(() -> scheduleService.createBarberSchedule(
                admin, 3, 0, LocalTime.of(18, 0), LocalTime.of(8, 0), false))
                .isInstanceOf(IllegalArgumentException.class);
        verify(scheduleRepository, never()).saveAndFlush(any());
    }

    // Available slots
    @Test void availableSlots_noSchedule_returnsEmpty() {
        int dow = today.getDayOfWeek().getValue() - 1;
        when(scheduleRepository.findByBarber_IdAndDateOfWeekAndIsOffOrderByStartTimeAsc(3, dow, false))
                .thenReturn(List.of());
        AvailableSlotResponse result = scheduleService.getAvailableSlots(3, today, 30);
        assertThat(result.availableSlots()).isEmpty();
        assertThat(result.bookingDate()).isEqualTo(today);
        assertThat(result.slotDurationMinutes()).isEqualTo(30);
    }

    @Test void availableSlots_noBookings_returnsAllSlots() {
        User barber = user(3, UserRole.BARBER);
        int dow = today.getDayOfWeek().getValue() - 1;
        when(scheduleRepository.findByBarber_IdAndDateOfWeekAndIsOffOrderByStartTimeAsc(3, dow, false))
                .thenReturn(List.of(schedule(10, barber, dow, LocalTime.of(9, 0), LocalTime.of(10, 0), false)));
        when(bookingRepository.findAllByBookingDateAndBarber_IdAndStatusIn(eq(today), eq(3), any()))
                .thenReturn(List.of());
        AvailableSlotResponse result = scheduleService.getAvailableSlots(3, today, 30);
        assertThat(result.availableSlots()).containsExactly(
                new AvailableSlotResponse.TimeSlot(LocalTime.of(9, 0), LocalTime.of(9, 30)),
                new AvailableSlotResponse.TimeSlot(LocalTime.of(9, 30), LocalTime.of(10, 0)));
    }

    @Test void availableSlots_pendingBooking_excludesOverlap() {
        User barber = user(3, UserRole.BARBER);
        int dow = today.getDayOfWeek().getValue() - 1;
        when(scheduleRepository.findByBarber_IdAndDateOfWeekAndIsOffOrderByStartTimeAsc(3, dow, false))
                .thenReturn(List.of(schedule(10, barber, dow, LocalTime.of(9, 0), LocalTime.of(11, 0), false)));
        Booking booking = booking(10, user(2, UserRole.CUSTOMER), barber, BookingStatus.PENDING);
        booking.setStartTime(LocalTime.of(9, 30)); booking.setEndTime(LocalTime.of(10, 0));
        when(bookingRepository.findAllByBookingDateAndBarber_IdAndStatusIn(eq(today), eq(3), any()))
                .thenReturn(List.of(booking));
        AvailableSlotResponse result = scheduleService.getAvailableSlots(3, today, 30);
        assertThat(result.availableSlots()).doesNotContain(
                new AvailableSlotResponse.TimeSlot(LocalTime.of(9, 30), LocalTime.of(10, 0)));
    }

    @Test void availableSlots_confirmedBooking_excludesOverlap() {
        User barber = user(3, UserRole.BARBER);
        int dow = today.getDayOfWeek().getValue() - 1;
        when(scheduleRepository.findByBarber_IdAndDateOfWeekAndIsOffOrderByStartTimeAsc(3, dow, false))
                .thenReturn(List.of(schedule(10, barber, dow, LocalTime.of(9, 0), LocalTime.of(11, 0), false)));
        Booking booking = booking(10, user(2, UserRole.CUSTOMER), barber, BookingStatus.CONFIRMED);
        booking.setStartTime(LocalTime.of(9, 30)); booking.setEndTime(LocalTime.of(10, 0));
        when(bookingRepository.findAllByBookingDateAndBarber_IdAndStatusIn(eq(today), eq(3), any()))
                .thenReturn(List.of(booking));
        AvailableSlotResponse result = scheduleService.getAvailableSlots(3, today, 30);
        assertThat(result.availableSlots()).doesNotContain(
                new AvailableSlotResponse.TimeSlot(LocalTime.of(9, 30), LocalTime.of(10, 0)));
    }

    @Test void availableSlots_completedBooking_doesNotBlock() {
        int dow = today.getDayOfWeek().getValue() - 1;
        when(scheduleRepository.findByBarber_IdAndDateOfWeekAndIsOffOrderByStartTimeAsc(3, dow, false))
                .thenReturn(List.of(schedule(10, user(3, UserRole.BARBER), dow, LocalTime.of(9, 0), LocalTime.of(9, 30), false)));
        when(bookingRepository.findAllByBookingDateAndBarber_IdAndStatusIn(eq(today), eq(3), any()))
                .thenReturn(List.of());
        AvailableSlotResponse result = scheduleService.getAvailableSlots(3, today, 30);
        assertThat(result.availableSlots()).hasSize(1);
    }

    @Test void availableSlots_cancelledBooking_doesNotBlock() {
        int dow = today.getDayOfWeek().getValue() - 1;
        when(scheduleRepository.findByBarber_IdAndDateOfWeekAndIsOffOrderByStartTimeAsc(3, dow, false))
                .thenReturn(List.of(schedule(10, user(3, UserRole.BARBER), dow, LocalTime.of(9, 0), LocalTime.of(9, 30), false)));
        when(bookingRepository.findAllByBookingDateAndBarber_IdAndStatusIn(eq(today), eq(3), any()))
                .thenReturn(List.of());
        assertThat(scheduleService.getAvailableSlots(3, today, 30).availableSlots()).hasSize(1);
    }

    @Test void availableSlots_slotEndsExactlyAtScheduleEnd() {
        int dow = today.getDayOfWeek().getValue() - 1;
        when(scheduleRepository.findByBarber_IdAndDateOfWeekAndIsOffOrderByStartTimeAsc(3, dow, false))
                .thenReturn(List.of(schedule(10, user(3, UserRole.BARBER), dow, LocalTime.of(9, 0), LocalTime.of(9, 30), false)));
        when(bookingRepository.findAllByBookingDateAndBarber_IdAndStatusIn(eq(today), eq(3), any())).thenReturn(List.of());
        assertThat(scheduleService.getAvailableSlots(3, today, 30).availableSlots())
                .contains(new AvailableSlotResponse.TimeSlot(LocalTime.of(9, 0), LocalTime.of(9, 30)));
    }

    @Test void availableSlots_slotWouldExceedScheduleEnd() {
        int dow = today.getDayOfWeek().getValue() - 1;
        when(scheduleRepository.findByBarber_IdAndDateOfWeekAndIsOffOrderByStartTimeAsc(3, dow, false))
                .thenReturn(List.of(schedule(10, user(3, UserRole.BARBER), dow, LocalTime.of(9, 0), LocalTime.of(9, 45), false)));
        when(bookingRepository.findAllByBookingDateAndBarber_IdAndStatusIn(eq(today), eq(3), any())).thenReturn(List.of());
        assertThat(scheduleService.getAvailableSlots(3, today, 30).availableSlots())
                .containsExactly(new AvailableSlotResponse.TimeSlot(LocalTime.of(9, 0), LocalTime.of(9, 30)));
    }

    @Test void availableSlots_multipleSchedules_returnsSlotsPerSchedule() {
        User barber = user(3, UserRole.BARBER);
        int dow = today.getDayOfWeek().getValue() - 1;
        when(scheduleRepository.findByBarber_IdAndDateOfWeekAndIsOffOrderByStartTimeAsc(3, dow, false))
                .thenReturn(List.of(
                        schedule(10, barber, dow, LocalTime.of(9, 0), LocalTime.of(10, 0), false),
                        schedule(11, barber, dow, LocalTime.of(12, 0), LocalTime.of(13, 0), false)));
        when(bookingRepository.findAllByBookingDateAndBarber_IdAndStatusIn(eq(today), eq(3), any())).thenReturn(List.of());
        AvailableSlotResponse result = scheduleService.getAvailableSlots(3, today, 60);
        assertThat(result.availableSlots()).containsExactly(
                new AvailableSlotResponse.TimeSlot(LocalTime.of(9, 0), LocalTime.of(10, 0)),
                new AvailableSlotResponse.TimeSlot(LocalTime.of(12, 0), LocalTime.of(13, 0)));
    }

    @Test void availableSlots_nonPositiveDuration_rejected() {
        assertThatThrownBy(() -> scheduleService.getAvailableSlots(3, today, 0))
                .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(scheduleRepository, bookingRepository);
        assertThatThrownBy(() -> scheduleService.getAvailableSlots(3, today, -30))
                .isInstanceOf(IllegalArgumentException.class);
    }}
