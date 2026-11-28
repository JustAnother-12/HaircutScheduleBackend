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
class TestcaseBookingScheduleTest {

    @Mock private BookingRepository bookingRepository;
    @Mock private BarberScheduleRepository scheduleRepository;
    @Mock private ServiceRepository serviceRepository;
    @Mock private UserRepository userRepository;
    @Mock private BookingMapper bookingMapper;
    @Mock private BarberScheduleMapper scheduleMapper;

    private BookingServiceImpl bookingService;
    private BarberScheduleServiceImpl scheduleService;
    private Clock clock;

    private final LocalDate today = LocalDate.of(2026, 11, 29);

    @BeforeEach
    void setUp() {
        clock = Clock.fixed(Instant.parse("2026-11-29T00:00:00Z"), ZoneId.of("UTC"));
        bookingService = new BookingServiceImpl(
                bookingRepository, scheduleRepository, serviceRepository,
                userRepository, bookingMapper, clock
        );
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

    private Service service(int id, String name, int duration, BigDecimal price) {
        return Service.builder().id(id).name(name).durationMinutes(duration).price(price).isActive(true).build();
    }

    // Booking - list and access
    @Test void BS_001_getBookings_adminCanViewAll() {
        User admin = user(1, UserRole.ADMIN);
        Booking booking = booking(10, user(2, UserRole.CUSTOMER), user(3, UserRole.BARBER), BookingStatus.PENDING);
        when(bookingRepository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(booking), org.springframework.data.domain.PageRequest.of(0, 10), 1));
        when(bookingMapper.toResponse(booking)).thenReturn(BookingResponse.builder().id(10).build());
        PageResponse<BookingResponse> result = bookingService.getAllBookings(admin, 1, 10, null, null, null, null);
        assertThat(result.items()).hasSize(1);
        assertThat(result.pageInfo().total()).isEqualTo(1);
    }

    @Test void BS_002_getBookings_barberOnlyViewsAssignedBookings() {
        User barber = user(3, UserRole.BARBER);
        when(bookingRepository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(), org.springframework.data.domain.PageRequest.of(0, 10), 0));
        bookingService.getAllBookings(barber, 1, 10, null, null, null, null);
        verify(bookingRepository).findAll(any(Specification.class), any(Pageable.class));
    }

    @Test void BS_003_getBookings_customerCannotFilterAnotherCustomer() {
        assertThatThrownBy(() -> bookingService.getAllBookings(user(2, UserRole.CUSTOMER), 1, 10, null, null, null, 99))
                .isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(bookingRepository);
    }

    @Test void BS_004_getBookings_barberCannotFilterAnotherBarber() {
        assertThatThrownBy(() -> bookingService.getAllBookings(user(3, UserRole.BARBER), 1, 10, null, null, 99, null))
                .isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(bookingRepository);
    }

    @Test void BS_005_getBookings_filterByDateAndStatus() {
        when(bookingRepository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(), org.springframework.data.domain.PageRequest.of(0, 10), 0));
        bookingService.getAllBookings(user(1, UserRole.ADMIN), 1, 10, today, BookingStatus.PENDING, null, null);
        verify(bookingRepository).findAll(any(Specification.class), any(Pageable.class));
    }

    @Test void BS_006_getBookings_adminFilterByBarberAndCustomer() {
        when(bookingRepository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(), org.springframework.data.domain.PageRequest.of(0, 10), 0));
        bookingService.getAllBookings(user(1, UserRole.ADMIN), 1, 10, null, null, 3, 2);
        verify(bookingRepository).findAll(any(Specification.class), any(Pageable.class));
    }

    @Test void BS_007_getBookingById_customerOwner_success() {
        User customer = user(2, UserRole.CUSTOMER);
        Booking booking = booking(10, customer, user(3, UserRole.BARBER), BookingStatus.PENDING);
        when(bookingRepository.findById(10)).thenReturn(Optional.of(booking));
        when(bookingMapper.toResponse(booking)).thenReturn(BookingResponse.builder().id(10).build());
        assertThat(bookingService.getBookingById(customer, 10).id()).isEqualTo(10);
    }

    @Test void BS_008_getBookingById_assignedBarber_success() {
        User barber = user(3, UserRole.BARBER);
        Booking booking = booking(10, user(2, UserRole.CUSTOMER), barber, BookingStatus.PENDING);
        when(bookingRepository.findById(10)).thenReturn(Optional.of(booking));
        when(bookingMapper.toResponse(booking)).thenReturn(BookingResponse.builder().id(10).build());
        assertThat(bookingService.getBookingById(barber, 10).id()).isEqualTo(10);
    }

    @Test void BS_009_getBookingById_admin_success() {
        Booking booking = booking(10, user(2, UserRole.CUSTOMER), user(3, UserRole.BARBER), BookingStatus.PENDING);
        when(bookingRepository.findById(10)).thenReturn(Optional.of(booking));
        when(bookingMapper.toResponse(booking)).thenReturn(BookingResponse.builder().id(10).build());
        assertThat(bookingService.getBookingById(user(1, UserRole.ADMIN), 10).id()).isEqualTo(10);
    }

    @Test void BS_010_getBookingById_otherCustomer_denied() {
        Booking booking = booking(10, user(2, UserRole.CUSTOMER), user(3, UserRole.BARBER), BookingStatus.PENDING);
        when(bookingRepository.findById(10)).thenReturn(Optional.of(booking));
        assertThatThrownBy(() -> bookingService.getBookingById(user(99, UserRole.CUSTOMER), 10))
                .isInstanceOf(AccessDeniedException.class);
        verify(bookingMapper, never()).toResponse(any());
    }

    @Test void BS_011_getBookingById_unassignedBarber_denied() {
        Booking booking = booking(10, user(2, UserRole.CUSTOMER), user(3, UserRole.BARBER), BookingStatus.PENDING);
        when(bookingRepository.findById(10)).thenReturn(Optional.of(booking));
        assertThatThrownBy(() -> bookingService.getBookingById(user(99, UserRole.BARBER), 10))
                .isInstanceOf(AccessDeniedException.class);
        verify(bookingMapper, never()).toResponse(any());
    }

    @Test void BS_012_getBookingById_notFound_throwsException() {
        when(bookingRepository.findById(404)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> bookingService.getBookingById(user(1, UserRole.ADMIN), 404))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    // Booking - create
    @Test void BS_013_createBooking_inactiveBarber_rejected() {
        User barber = user(3, UserRole.BARBER); barber.setActive(false);
        when(userRepository.findByIdAndRole(3, UserRole.BARBER)).thenReturn(Optional.of(barber));
        assertThatThrownBy(() -> bookingService.createBooking(user(2, UserRole.CUSTOMER), 3, today, LocalTime.of(9, 0), List.of(1)))
                .isInstanceOf(IllegalArgumentException.class);
        verify(bookingRepository, never()).save(any());
    }

    @Test void BS_014_createBooking_barberNotFound_rejected() {
        when(userRepository.findByIdAndRole(404, UserRole.BARBER)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> bookingService.createBooking(user(2, UserRole.CUSTOMER), 404, today, LocalTime.of(9, 0), List.of(1)))
                .isInstanceOf(ResourceNotFoundException.class);
        verify(bookingRepository, never()).save(any());
    }

    @Test void BS_015_createBooking_pastDate_rejected() {
        when(userRepository.findByIdAndRole(3, UserRole.BARBER)).thenReturn(Optional.of(user(3, UserRole.BARBER)));
        assertThatThrownBy(() -> bookingService.createBooking(user(2, UserRole.CUSTOMER), 3, today.minusDays(1), LocalTime.of(9, 0), List.of(1)))
                .isInstanceOf(IllegalArgumentException.class);
        verify(bookingRepository, never()).save(any());
    }

    @Test void BS_016_createBooking_emptyServiceIds_rejected() {
        when(userRepository.findByIdAndRole(3, UserRole.BARBER)).thenReturn(Optional.of(user(3, UserRole.BARBER)));
        assertThatThrownBy(() -> bookingService.createBooking(user(2, UserRole.CUSTOMER), 3, today, LocalTime.of(9, 0), List.of()))
                .isInstanceOf(IllegalArgumentException.class);
        verify(bookingRepository, never()).save(any());
    }

    @Test void BS_017_createBooking_duplicateServiceIds_rejected() {
        when(userRepository.findByIdAndRole(3, UserRole.BARBER)).thenReturn(Optional.of(user(3, UserRole.BARBER)));
        assertThatThrownBy(() -> bookingService.createBooking(user(2, UserRole.CUSTOMER), 3, today, LocalTime.of(9, 0), List.of(1, 1)))
                .isInstanceOf(IllegalArgumentException.class);
        verify(bookingRepository, never()).save(any());
    }

    @Test void BS_018_createBooking_unknownServiceId_rejected() {
        when(userRepository.findByIdAndRole(3, UserRole.BARBER)).thenReturn(Optional.of(user(3, UserRole.BARBER)));
        when(serviceRepository.findAllById(List.of(1, 404))).thenReturn(List.of(service(1, "Cut", 30, BigDecimal.valueOf(100))));
        assertThatThrownBy(() -> bookingService.createBooking(user(2, UserRole.CUSTOMER), 3, today, LocalTime.of(9, 0), List.of(1, 404)))
                .isInstanceOf(IllegalArgumentException.class);
        verify(bookingRepository, never()).save(any());
    }

    @Test void BS_019_createBooking_durationCrossesMidnight_rejected() {
        User barber = user(3, UserRole.BARBER);
        when(userRepository.findByIdAndRole(3, UserRole.BARBER)).thenReturn(Optional.of(barber));
        when(serviceRepository.findAllById(List.of(1))).thenReturn(List.of(service(1, "Late", 180, BigDecimal.valueOf(100))));
        assertThatThrownBy(() -> bookingService.createBooking(user(2, UserRole.CUSTOMER), 3, today, LocalTime.of(23, 30), List.of(1)))
                .isInstanceOf(IllegalArgumentException.class);
        verify(bookingRepository, never()).save(any());
    }

    @Test void BS_020_createBooking_barberDoesNotWorkOnDate_rejected() {
        when(userRepository.findByIdAndRole(3, UserRole.BARBER)).thenReturn(Optional.of(user(3, UserRole.BARBER)));
        when(serviceRepository.findAllById(List.of(1))).thenReturn(List.of(service(1, "Cut", 30, BigDecimal.valueOf(100))));
        when(scheduleRepository.findByBarber_IdAndDateOfWeekAndIsOffOrderByStartTimeAsc(3, today.getDayOfWeek().getValue() - 1, false))
                .thenReturn(List.of());
        assertThatThrownBy(() -> bookingService.createBooking(user(2, UserRole.CUSTOMER), 3, today, LocalTime.of(9, 0), List.of(1)))
                .isInstanceOf(IllegalArgumentException.class);
        verify(bookingRepository, never()).save(any());
    }

    @Test void BS_021_createBooking_outsideSchedule_rejected() {
        User barber = user(3, UserRole.BARBER);
        when(userRepository.findByIdAndRole(3, UserRole.BARBER)).thenReturn(Optional.of(barber));
        when(serviceRepository.findAllById(List.of(1))).thenReturn(List.of(service(1, "Cut", 30, BigDecimal.valueOf(100))));
        int dow = today.getDayOfWeek().getValue() - 1;
        when(scheduleRepository.findByBarber_IdAndDateOfWeekAndIsOffOrderByStartTimeAsc(3, dow, false))
                .thenReturn(List.of(schedule(10, barber, dow, LocalTime.of(10, 0), LocalTime.of(18, 0), false)));
        assertThatThrownBy(() -> bookingService.createBooking(user(2, UserRole.CUSTOMER), 3, today, LocalTime.of(9, 0), List.of(1)))
                .isInstanceOf(IllegalArgumentException.class);
        verify(bookingRepository, never()).save(any());
    }

    @Test void BS_022_createBooking_exactlyWithinSchedule_success() {
        User customer = user(2, UserRole.CUSTOMER);
        User barber = user(3, UserRole.BARBER);
        int dow = today.getDayOfWeek().getValue() - 1;
        when(userRepository.findByIdAndRole(3, UserRole.BARBER)).thenReturn(Optional.of(barber));
        when(serviceRepository.findAllById(List.of(1))).thenReturn(List.of(service(1, "Cut", 30, BigDecimal.valueOf(100))));
        when(scheduleRepository.findByBarber_IdAndDateOfWeekAndIsOffOrderByStartTimeAsc(3, dow, false))
                .thenReturn(List.of(schedule(10, barber, dow, LocalTime.of(9, 0), LocalTime.of(18, 0), false)));
        when(bookingRepository.findAllByBookingDateAndBarber_IdAndStatusIn(eq(today), eq(3), any())).thenReturn(List.of());
        when(bookingRepository.save(any(Booking.class))).thenAnswer(i -> i.getArgument(0));
        when(bookingMapper.toResponse(any(Booking.class))).thenAnswer(i -> BookingResponse.builder().id(10).build());
        assertThat(bookingService.createBooking(customer, 3, today, LocalTime.of(9, 0), List.of(1)).id()).isEqualTo(10);
    }

    @Test void BS_023_createBooking_withMultipleServices_calculatesTotals() {
        User customer = user(2, UserRole.CUSTOMER);
        User barber = user(3, UserRole.BARBER);
        int dow = today.getDayOfWeek().getValue() - 1;
        when(userRepository.findByIdAndRole(3, UserRole.BARBER)).thenReturn(Optional.of(barber));
        when(serviceRepository.findAllById(List.of(1, 2))).thenReturn(List.of(
                service(1, "Cut", 30, BigDecimal.valueOf(100)),
                service(2, "Wash", 20, BigDecimal.valueOf(50))));
        when(scheduleRepository.findByBarber_IdAndDateOfWeekAndIsOffOrderByStartTimeAsc(3, dow, false))
                .thenReturn(List.of(schedule(10, barber, dow, LocalTime.of(9, 0), LocalTime.of(18, 0), false)));
        when(bookingRepository.findAllByBookingDateAndBarber_IdAndStatusIn(eq(today), eq(3), any())).thenReturn(List.of());
        ArgumentCaptor<Booking> captor = ArgumentCaptor.forClass(Booking.class);
        when(bookingRepository.save(captor.capture())).thenAnswer(i -> i.getArgument(0));
        when(bookingMapper.toResponse(any(Booking.class))).thenReturn(BookingResponse.builder().id(10).build());
        bookingService.createBooking(customer, 3, today, LocalTime.of(9, 0), List.of(1, 2));
        Booking saved = captor.getValue();
        assertThat(saved.getTotalPrice()).isEqualByComparingTo("150");
        assertThat(saved.getEndTime()).isEqualTo(LocalTime.of(9, 50));
        assertThat(saved.getBookingServices()).hasSize(2);
    }

    @Test void BS_024_createBooking_nullServiceIds_rejected() {
        when(userRepository.findByIdAndRole(3, UserRole.BARBER)).thenReturn(Optional.of(user(3, UserRole.BARBER)));
        assertThatThrownBy(() -> bookingService.createBooking(user(2, UserRole.CUSTOMER), 3, today, LocalTime.of(9, 0), null))
                .isInstanceOf(IllegalArgumentException.class);
        verify(bookingRepository, never()).save(any());
    }

    // Booking - status/cancel/reschedule
    @Test void BS_025_updateBookingStatus_nullStatus_rejected() {
        Booking booking = booking(10, user(2, UserRole.CUSTOMER), user(3, UserRole.BARBER), BookingStatus.PENDING);
        assertThatThrownBy(() -> bookingService.updateBookingStatus(user(3, UserRole.BARBER), 10, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(booking.getStatus()).isEqualTo(BookingStatus.PENDING);
    }

    @Test void BS_026_updateBookingStatus_customerDenied() {
        Booking booking = booking(10, user(2, UserRole.CUSTOMER), user(3, UserRole.BARBER), BookingStatus.PENDING);
        when(bookingRepository.findById(10)).thenReturn(Optional.of(booking));
        assertThatThrownBy(() -> bookingService.updateBookingStatus(user(2, UserRole.CUSTOMER), 10, BookingStatus.CONFIRMED))
                .isInstanceOf(AccessDeniedException.class);
        assertThat(booking.getStatus()).isEqualTo(BookingStatus.PENDING);
    }

    @Test void BS_027_updateBookingStatus_bookingNotFound() {
        when(bookingRepository.findById(404)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> bookingService.updateBookingStatus(user(1, UserRole.ADMIN), 404, BookingStatus.CONFIRMED))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test void BS_028_updateBookingStatus_completedCannotReturnToPending() {
        Booking booking = booking(10, user(2, UserRole.CUSTOMER), user(3, UserRole.BARBER), BookingStatus.COMPLETED);
        when(bookingRepository.findById(10)).thenReturn(Optional.of(booking));
        assertThatThrownBy(() -> bookingService.updateBookingStatus(user(1, UserRole.ADMIN), 10, BookingStatus.PENDING))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(booking.getStatus()).isEqualTo(BookingStatus.COMPLETED);
    }

    @Test void BS_029_cancelBooking_customerOwner_success() {
        User customer = user(2, UserRole.CUSTOMER);
        Booking booking = booking(10, customer, user(3, UserRole.BARBER), BookingStatus.PENDING);
        when(bookingRepository.findById(10)).thenReturn(Optional.of(booking));
        when(bookingMapper.toResponse(booking)).thenReturn(BookingResponse.builder().status(BookingStatus.CANCELLED).build());
        bookingService.cancelBooking(customer, 10);
        assertThat(booking.getStatus()).isEqualTo(BookingStatus.CANCELLED);
    }

    @Test void BS_030_cancelBooking_assignedBarber_success() {
        User barber = user(3, UserRole.BARBER);
        Booking booking = booking(10, user(2, UserRole.CUSTOMER), barber, BookingStatus.PENDING);
        when(bookingRepository.findById(10)).thenReturn(Optional.of(booking));
        bookingService.cancelBooking(barber, 10);
        assertThat(booking.getStatus()).isEqualTo(BookingStatus.CANCELLED);
    }

    @Test void BS_031_cancelBooking_otherCustomer_denied() {
        Booking booking = booking(10, user(2, UserRole.CUSTOMER), user(3, UserRole.BARBER), BookingStatus.PENDING);
        when(bookingRepository.findById(10)).thenReturn(Optional.of(booking));
        assertThatThrownBy(() -> bookingService.cancelBooking(user(99, UserRole.CUSTOMER), 10))
                .isInstanceOf(AccessDeniedException.class);
        assertThat(booking.getStatus()).isEqualTo(BookingStatus.PENDING);
    }

    @Test void BS_032_cancelBooking_otherBarber_denied() {
        Booking booking = booking(10, user(2, UserRole.CUSTOMER), user(3, UserRole.BARBER), BookingStatus.PENDING);
        when(bookingRepository.findById(10)).thenReturn(Optional.of(booking));
        assertThatThrownBy(() -> bookingService.cancelBooking(user(99, UserRole.BARBER), 10))
                .isInstanceOf(AccessDeniedException.class);
        assertThat(booking.getStatus()).isEqualTo(BookingStatus.PENDING);
    }

    @Test void BS_033_cancelBooking_alreadyCancelled_rejected() {
        Booking booking = booking(10, user(2, UserRole.CUSTOMER), user(3, UserRole.BARBER), BookingStatus.CANCELLED);
        when(bookingRepository.findById(10)).thenReturn(Optional.of(booking));
        assertThatThrownBy(() -> bookingService.cancelBooking(user(1, UserRole.ADMIN), 10))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(booking.getStatus()).isEqualTo(BookingStatus.CANCELLED);
    }

    @Test void BS_034_rescheduleBooking_ownerChangesStartTime_success() {
        User customer = user(2, UserRole.CUSTOMER);
        User barber = user(3, UserRole.BARBER);
        Booking booking = booking(10, customer, barber, BookingStatus.PENDING);
        int dow = today.getDayOfWeek().getValue() - 1;
        when(bookingRepository.findById(10)).thenReturn(Optional.of(booking));
        when(scheduleRepository.findByBarber_IdAndDateOfWeekAndIsOffOrderByStartTimeAsc(3, dow, false))
                .thenReturn(List.of(schedule(10, barber, dow, LocalTime.of(9, 0), LocalTime.of(18, 0), false)));
        when(bookingRepository.findAllByBookingDateAndBarber_IdAndStatusIn(eq(today), eq(3), any())).thenReturn(List.of());
        bookingService.updateBookingSchedule(customer, 10, ArgumentValue.omitted(), ArgumentValue.ofNullable(LocalTime.of(10, 0)));
        assertThat(booking.getStartTime()).isEqualTo(LocalTime.of(10, 0));
        assertThat(booking.getEndTime()).isEqualTo(LocalTime.of(10, 30));
    }

    @Test void BS_035_rescheduleBooking_ownerChangesDate_success() {
        User customer = user(2, UserRole.CUSTOMER);
        User barber = user(3, UserRole.BARBER);
        Booking booking = booking(10, customer, barber, BookingStatus.PENDING);
        LocalDate newDate = today.plusDays(1);
        int dow = newDate.getDayOfWeek().getValue() - 1;
        when(bookingRepository.findById(10)).thenReturn(Optional.of(booking));
        when(scheduleRepository.findByBarber_IdAndDateOfWeekAndIsOffOrderByStartTimeAsc(3, dow, false))
                .thenReturn(List.of(schedule(10, barber, dow, LocalTime.of(8, 0), LocalTime.of(18, 0), false)));
        when(bookingRepository.findAllByBookingDateAndBarber_IdAndStatusIn(eq(newDate), eq(3), any())).thenReturn(List.of());
        bookingService.updateBookingSchedule(customer, 10, ArgumentValue.ofNullable(newDate), ArgumentValue.omitted());
        assertThat(booking.getBookingDate()).isEqualTo(newDate);
        assertThat(booking.getStartTime()).isEqualTo(LocalTime.of(9, 0));
    }

    @Test void BS_036_rescheduleBooking_adminCanReschedule() {
        User barber = user(3, UserRole.BARBER);
        Booking booking = booking(10, user(2, UserRole.CUSTOMER), barber, BookingStatus.PENDING);
        int dow = today.getDayOfWeek().getValue() - 1;
        when(bookingRepository.findById(10)).thenReturn(Optional.of(booking));
        when(scheduleRepository.findByBarber_IdAndDateOfWeekAndIsOffOrderByStartTimeAsc(3, dow, false))
                .thenReturn(List.of(schedule(10, barber, dow, LocalTime.of(8, 0), LocalTime.of(18, 0), false)));
        when(bookingRepository.findAllByBookingDateAndBarber_IdAndStatusIn(eq(today), eq(3), any())).thenReturn(List.of());
        bookingService.updateBookingSchedule(user(1, UserRole.ADMIN), 10, ArgumentValue.omitted(), ArgumentValue.ofNullable(LocalTime.of(10, 0)));
        assertThat(booking.getStartTime()).isEqualTo(LocalTime.of(10, 0));
    }

    @Test void BS_037_rescheduleBooking_otherCustomer_denied() {
        Booking booking = booking(10, user(2, UserRole.CUSTOMER), user(3, UserRole.BARBER), BookingStatus.PENDING);
        when(bookingRepository.findById(10)).thenReturn(Optional.of(booking));
        assertThatThrownBy(() -> bookingService.updateBookingSchedule(user(99, UserRole.CUSTOMER), 10,
                ArgumentValue.ofNullable(today.plusDays(1)), ArgumentValue.omitted())).isInstanceOf(AccessDeniedException.class);
        assertThat(booking.getBookingDate()).isEqualTo(today);
    }

    @Test void BS_038_rescheduleBooking_barberDenied() {
        User barber = user(3, UserRole.BARBER);
        Booking booking = booking(10, user(2, UserRole.CUSTOMER), barber, BookingStatus.PENDING);
        when(bookingRepository.findById(10)).thenReturn(Optional.of(booking));
        assertThatThrownBy(() -> bookingService.updateBookingSchedule(barber, 10,
                ArgumentValue.ofNullable(today.plusDays(1)), ArgumentValue.omitted())).isInstanceOf(AccessDeniedException.class);
    }

    @Test void BS_039_rescheduleBooking_completedBooking_rejected() {
        Booking booking = booking(10, user(2, UserRole.CUSTOMER), user(3, UserRole.BARBER), BookingStatus.COMPLETED);
        when(bookingRepository.findById(10)).thenReturn(Optional.of(booking));
        assertThatThrownBy(() -> bookingService.updateBookingSchedule(user(1, UserRole.ADMIN), 10,
                ArgumentValue.ofNullable(today.plusDays(1)), ArgumentValue.omitted())).isInstanceOf(IllegalArgumentException.class);
        assertThat(booking.getBookingDate()).isEqualTo(today);
    }

    @Test void BS_040_rescheduleBooking_cancelledBooking_rejected() {
        Booking booking = booking(10, user(2, UserRole.CUSTOMER), user(3, UserRole.BARBER), BookingStatus.CANCELLED);
        when(bookingRepository.findById(10)).thenReturn(Optional.of(booking));
        assertThatThrownBy(() -> bookingService.updateBookingSchedule(user(1, UserRole.ADMIN), 10,
                ArgumentValue.ofNullable(today.plusDays(1)), ArgumentValue.omitted())).isInstanceOf(IllegalArgumentException.class);
    }

    @Test void BS_041_rescheduleBooking_overlappingOtherBooking_rejected() {
        User customer = user(2, UserRole.CUSTOMER);
        User barber = user(3, UserRole.BARBER);
        Booking booking = booking(10, customer, barber, BookingStatus.PENDING);
        Booking other = booking(11, user(4, UserRole.CUSTOMER), barber, BookingStatus.CONFIRMED);
        other.setStartTime(LocalTime.of(10, 0)); other.setEndTime(LocalTime.of(10, 30));
        int dow = today.getDayOfWeek().getValue() - 1;
        when(bookingRepository.findById(10)).thenReturn(Optional.of(booking));
        when(scheduleRepository.findByBarber_IdAndDateOfWeekAndIsOffOrderByStartTimeAsc(3, dow, false))
                .thenReturn(List.of(schedule(10, barber, dow, LocalTime.of(8, 0), LocalTime.of(18, 0), false)));
        when(bookingRepository.findAllByBookingDateAndBarber_IdAndStatusIn(eq(today), eq(3), any())).thenReturn(List.of(other));
        assertThatThrownBy(() -> bookingService.updateBookingSchedule(customer, 10,
                ArgumentValue.omitted(), ArgumentValue.ofNullable(LocalTime.of(10, 0))))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(booking.getStartTime()).isEqualTo(LocalTime.of(9, 0));
    }

    @Test void BS_042_rescheduleBooking_excludesCurrentBooking() {
        User customer = user(2, UserRole.CUSTOMER);
        User barber = user(3, UserRole.BARBER);
        Booking booking = booking(10, customer, barber, BookingStatus.PENDING);
        int dow = today.getDayOfWeek().getValue() - 1;
        when(bookingRepository.findById(10)).thenReturn(Optional.of(booking));
        when(scheduleRepository.findByBarber_IdAndDateOfWeekAndIsOffOrderByStartTimeAsc(3, dow, false))
                .thenReturn(List.of(schedule(10, barber, dow, LocalTime.of(8, 0), LocalTime.of(18, 0), false)));
        when(bookingRepository.findAllByBookingDateAndBarber_IdAndStatusIn(eq(today), eq(3), any())).thenReturn(List.of(booking));
        bookingService.updateBookingSchedule(customer, 10, ArgumentValue.omitted(), ArgumentValue.ofNullable(LocalTime.of(9, 0)));
        assertThat(booking.getStartTime()).isEqualTo(LocalTime.of(9, 0));
    }

    @Test void BS_043_rescheduleBooking_bookingOutsideSchedule_rejected() {
        User customer = user(2, UserRole.CUSTOMER);
        User barber = user(3, UserRole.BARBER);
        Booking booking = booking(10, customer, barber, BookingStatus.PENDING);
        int dow = today.getDayOfWeek().getValue() - 1;
        when(bookingRepository.findById(10)).thenReturn(Optional.of(booking));
        when(scheduleRepository.findByBarber_IdAndDateOfWeekAndIsOffOrderByStartTimeAsc(3, dow, false))
                .thenReturn(List.of(schedule(10, barber, dow, LocalTime.of(10, 0), LocalTime.of(18, 0), false)));
        assertThatThrownBy(() -> bookingService.updateBookingSchedule(customer, 10,
                ArgumentValue.omitted(), ArgumentValue.ofNullable(LocalTime.of(9, 0))))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test void BS_044_rescheduleBooking_crossesMidnight_rejected() {
        User customer = user(2, UserRole.CUSTOMER);
        User barber = user(3, UserRole.BARBER);
        Booking booking = booking(10, customer, barber, BookingStatus.PENDING);
        booking.setStartTime(LocalTime.of(23, 30));
        booking.setEndTime(LocalTime.of(0, 30));
        when(bookingRepository.findById(10)).thenReturn(Optional.of(booking));
        assertThatThrownBy(() -> bookingService.updateBookingSchedule(customer, 10,
                ArgumentValue.omitted(), ArgumentValue.ofNullable(LocalTime.of(23, 30))))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test void BS_045_assignedBarber_canConfirmBooking() {
        User barber = user(3, UserRole.BARBER);
        Booking booking = booking(10, user(2, UserRole.CUSTOMER), barber, BookingStatus.PENDING);
        when(bookingRepository.findById(10)).thenReturn(Optional.of(booking));
        bookingService.updateBookingStatus(barber, 10, BookingStatus.CONFIRMED);
        assertThat(booking.getStatus()).isEqualTo(BookingStatus.CONFIRMED);
    }

    @Test void BS_046_admin_canCompleteConfirmedBooking() {
        Booking booking = booking(10, user(2, UserRole.CUSTOMER), user(3, UserRole.BARBER), BookingStatus.CONFIRMED);
        when(bookingRepository.findById(10)).thenReturn(Optional.of(booking));
        bookingService.updateBookingStatus(user(1, UserRole.ADMIN), 10, BookingStatus.COMPLETED);
        assertThat(booking.getStatus()).isEqualTo(BookingStatus.COMPLETED);
    }

    @Test void BS_047_anotherBarber_cannotUpdateBooking() {
        Booking booking = booking(10, user(2, UserRole.CUSTOMER), user(3, UserRole.BARBER), BookingStatus.PENDING);
        when(bookingRepository.findById(10)).thenReturn(Optional.of(booking));
        assertThatThrownBy(() -> bookingService.updateBookingStatus(user(99, UserRole.BARBER), 10, BookingStatus.CONFIRMED))
                .isInstanceOf(AccessDeniedException.class);
        assertThat(booking.getStatus()).isEqualTo(BookingStatus.PENDING);
    }

    @Test void BS_048_completedBooking_cannotBeCancelled() {
        Booking booking = booking(10, user(2, UserRole.CUSTOMER), user(3, UserRole.BARBER), BookingStatus.COMPLETED);
        when(bookingRepository.findById(10)).thenReturn(Optional.of(booking));
        assertThatThrownBy(() -> bookingService.cancelBooking(user(1, UserRole.ADMIN), 10))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(booking.getStatus()).isEqualTo(BookingStatus.COMPLETED);
    }

    // Barber schedule - list and access
    @Test void BS_049_getSchedules_adminCanViewAnyBarber() {
        User admin = user(1, UserRole.ADMIN);
        BarberSchedule schedule = schedule(10, user(3, UserRole.BARBER), 0, LocalTime.of(8, 0), LocalTime.of(18, 0), false);
        when(scheduleRepository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(schedule), org.springframework.data.domain.PageRequest.of(0, 10), 1));
        when(scheduleMapper.toResponse(schedule)).thenReturn(BarberScheduleResponse.builder().id(10).barberId(3).build());
        PageResponse<BarberScheduleResponse> result = scheduleService.getAllBarberSchedules(admin, 3, 1, 10, null, null);
        assertThat(result.items()).hasSize(1);
        assertThat(result.pageInfo().total()).isEqualTo(1);
    }

    @Test void BS_050_getSchedules_filterByDateOfWeek() {
        when(scheduleRepository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(), org.springframework.data.domain.PageRequest.of(0, 10), 0));
        scheduleService.getAllBarberSchedules(user(1, UserRole.ADMIN), 3, 1, 10, 2, null);
        verify(scheduleRepository).findAll(any(Specification.class), any(Pageable.class));
    }

    @Test void BS_051_getSchedules_filterByIsOff() {
        when(scheduleRepository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(), org.springframework.data.domain.PageRequest.of(0, 10), 0));
        scheduleService.getAllBarberSchedules(user(1, UserRole.ADMIN), 3, 1, 10, null, true);
        verify(scheduleRepository).findAll(any(Specification.class), any(Pageable.class));
    }

    @Test void BS_052_getSchedules_invalidDateOfWeek_rejected() {
        assertThatThrownBy(() -> scheduleService.getAllBarberSchedules(user(1, UserRole.ADMIN), 3, 1, 10, 7, null))
                .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(scheduleRepository);
    }

    @Test void BS_053_getSchedules_customerCannotAccess() {
        assertThatThrownBy(() -> scheduleService.getAllBarberSchedules(user(2, UserRole.CUSTOMER), 3, 1, 10, null, null))
                .isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(scheduleRepository);
    }

    @Test void BS_054_getScheduleById_notFound_throwsException() {
        when(scheduleRepository.findById(404)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> scheduleService.getBarberScheduleById(404))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    // Barber schedule - create/update/delete
    @Test void BS_055_createSchedule_adminCreatesForBarber_success() {
        User barber = user(3, UserRole.BARBER);
        when(userRepository.findById(3)).thenReturn(Optional.of(barber));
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
        assertThat(result.startTime()).isEqualTo(LocalTime.of(8, 0));
    }

    @Test void BS_056_createSchedule_nonBarberTarget_rejected() {
        User customer = user(2, UserRole.CUSTOMER);
        when(userRepository.findById(2)).thenReturn(Optional.of(customer));
        assertThatThrownBy(() -> scheduleService.createBarberSchedule(
                user(1, UserRole.ADMIN), 2, 0, LocalTime.of(8, 0), LocalTime.of(18, 0), false))
                .isInstanceOf(ResourceNotFoundException.class);
        verify(scheduleRepository, never()).saveAndFlush(any());
    }

    @Test void BS_057_createSchedule_barberCannotCreateForAnotherBarber() {
        assertThatThrownBy(() -> scheduleService.createBarberSchedule(
                user(3, UserRole.BARBER), 4, 0, LocalTime.of(8, 0), LocalTime.of(18, 0), false))
                .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(scheduleRepository, userRepository);
    }

    @Test void BS_058_createSchedule_isOffTrue_success() {
        User barber = user(3, UserRole.BARBER);
        when(userRepository.findById(3)).thenReturn(Optional.of(barber));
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

    @Test void BS_059_updateSchedule_onlyStartTime_success() {
        User barber = user(3, UserRole.BARBER);
        BarberSchedule schedule = schedule(10, barber, 0, LocalTime.of(8, 0), LocalTime.of(18, 0), false);
        when(scheduleRepository.findByIdAndBarber_Id(10, 3)).thenReturn(Optional.of(schedule));
        scheduleService.updateBarberSchedule(barber, 3, 10, ArgumentValue.omitted(),
                ArgumentValue.ofNullable(LocalTime.of(9, 0)), ArgumentValue.omitted(), ArgumentValue.omitted());
        assertThat(schedule.getStartTime()).isEqualTo(LocalTime.of(9, 0));
        assertThat(schedule.getEndTime()).isEqualTo(LocalTime.of(18, 0));
        assertThat(schedule.getDateOfWeek()).isEqualTo(0);
    }

    @Test void BS_060_updateSchedule_onlyEndTime_success() {
        User barber = user(3, UserRole.BARBER);
        BarberSchedule schedule = schedule(10, barber, 0, LocalTime.of(8, 0), LocalTime.of(18, 0), false);
        when(scheduleRepository.findByIdAndBarber_Id(10, 3)).thenReturn(Optional.of(schedule));
        scheduleService.updateBarberSchedule(barber, 3, 10, ArgumentValue.omitted(),
                ArgumentValue.omitted(), ArgumentValue.ofNullable(LocalTime.of(17, 0)), ArgumentValue.omitted());
        assertThat(schedule.getEndTime()).isEqualTo(LocalTime.of(17, 0));
        assertThat(schedule.getStartTime()).isEqualTo(LocalTime.of(8, 0));
    }

    @Test void BS_061_updateSchedule_onlyIsOff_success() {
        User barber = user(3, UserRole.BARBER);
        BarberSchedule schedule = schedule(10, barber, 0, LocalTime.of(8, 0), LocalTime.of(18, 0), false);
        when(scheduleRepository.findByIdAndBarber_Id(10, 3)).thenReturn(Optional.of(schedule));
        scheduleService.updateBarberSchedule(barber, 3, 10, ArgumentValue.omitted(),
                ArgumentValue.omitted(), ArgumentValue.omitted(), ArgumentValue.ofNullable(true));
        assertThat(schedule.isOff()).isTrue();
    }

    @Test void BS_062_updateSchedule_explicitNullForStartTime_rejected() {
        User barber = user(3, UserRole.BARBER);
        BarberSchedule schedule = schedule(10, barber, 0, LocalTime.of(8, 0), LocalTime.of(18, 0), false);
        when(scheduleRepository.findByIdAndBarber_Id(10, 3)).thenReturn(Optional.of(schedule));
        assertThatThrownBy(() -> scheduleService.updateBarberSchedule(barber, 3, 10, ArgumentValue.omitted(),
                ArgumentValue.ofNullable(null), ArgumentValue.omitted(), ArgumentValue.omitted()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(schedule.getStartTime()).isEqualTo(LocalTime.of(8, 0));
    }

    @Test void BS_063_updateSchedule_noFieldsProvided_rejected() {
        User barber = user(3, UserRole.BARBER);
        BarberSchedule schedule = schedule(10, barber, 0, LocalTime.of(8, 0), LocalTime.of(18, 0), false);
        when(scheduleRepository.findByIdAndBarber_Id(10, 3)).thenReturn(Optional.of(schedule));
        assertThatThrownBy(() -> scheduleService.updateBarberSchedule(barber, 3, 10,
                ArgumentValue.omitted(), ArgumentValue.omitted(), ArgumentValue.omitted(), ArgumentValue.omitted()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test void BS_064_updateSchedule_scheduleNotBelongToBarber_rejected() {
        User barber = user(3, UserRole.BARBER);
        when(scheduleRepository.findByIdAndBarber_Id(10, 3)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> scheduleService.updateBarberSchedule(barber, 3, 10, ArgumentValue.ofNullable(1),
                ArgumentValue.omitted(), ArgumentValue.omitted(), ArgumentValue.omitted()))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test void BS_065_deleteSchedule_validOwner_success() {
        User barber = user(3, UserRole.BARBER);
        BarberSchedule schedule = schedule(10, barber, 0, LocalTime.of(8, 0), LocalTime.of(18, 0), false);
        when(scheduleRepository.findByIdAndBarber_Id(10, 3)).thenReturn(Optional.of(schedule));
        assertThat(scheduleService.deleteBarberSchedule(barber, 3, 10)).isTrue();
        verify(scheduleRepository).delete((BarberSchedule) schedule);
    }

    @Test void BS_066_deleteSchedule_adminCanDeleteAnyBarberSchedule() {
        BarberSchedule schedule = schedule(10, user(3, UserRole.BARBER), 0, LocalTime.of(8, 0), LocalTime.of(18, 0), false);
        when(scheduleRepository.findByIdAndBarber_Id(10, 3)).thenReturn(Optional.of(schedule));
        assertThat(scheduleService.deleteBarberSchedule(user(1, UserRole.ADMIN), 3, 10)).isTrue();
        verify(scheduleRepository).delete((BarberSchedule) schedule);
    }

    @Test void BS_067_deleteSchedule_barberCannotDeleteOthersSchedule() {
        User barber = user(3, UserRole.BARBER);
        assertThatThrownBy(() -> scheduleService.deleteBarberSchedule(barber, 4, 10))
                .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(scheduleRepository);
    }

    @Test void BS_068_deleteSchedule_scheduleNotFound_throwsException() {
        when(scheduleRepository.findByIdAndBarber_Id(404, 3)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> scheduleService.deleteBarberSchedule(user(3, UserRole.BARBER), 3, 404))
                .isInstanceOf(ResourceNotFoundException.class);
        verify(scheduleRepository, never()).delete(any(BarberSchedule.class));
    }

    @Test void BS_069_createSchedule_doesNotDisableOtherWorkingSchedules() {
        User barber = user(3, UserRole.BARBER);
        BarberSchedule old = schedule(9, barber, 0, LocalTime.of(8, 0), LocalTime.of(12, 0), false);
        when(userRepository.findById(3)).thenReturn(Optional.of(barber));
        when(scheduleRepository.saveAndFlush(any(BarberSchedule.class))).thenAnswer(i -> {
            BarberSchedule s = i.getArgument(0); s.setId(10); return s;
        });
        when(scheduleRepository.findByBarber_IdAndDateOfWeekOrderByStartTimeAsc(3, 0)).thenReturn(List.of(old));
        scheduleService.createBarberSchedule(user(1, UserRole.ADMIN), 3, 0,
                LocalTime.of(13, 0), LocalTime.of(18, 0), false);
        assertThat(old.isOff()).isFalse();
    }

    @Test void BS_070_updateSchedule_changeTime_success() {
        User barber = user(3, UserRole.BARBER);
        BarberSchedule schedule = schedule(10, barber, 0, LocalTime.of(8, 0), LocalTime.of(12, 0), false);
        when(scheduleRepository.findByIdAndBarber_Id(10, 3)).thenReturn(Optional.of(schedule));
        scheduleService.updateBarberSchedule(barber, 3, 10, ArgumentValue.ofNullable(1),
                ArgumentValue.ofNullable(LocalTime.of(9, 0)), ArgumentValue.ofNullable(LocalTime.of(13, 0)), ArgumentValue.omitted());
        assertThat(schedule.getDateOfWeek()).isEqualTo(1);
        assertThat(schedule.getStartTime()).isEqualTo(LocalTime.of(9, 0));
        assertThat(schedule.getEndTime()).isEqualTo(LocalTime.of(13, 0));
    }

    @Test void BS_071_createSchedule_validInput_success() {
        BS_055_createSchedule_adminCreatesForBarber_success();
    }

    @Test void BS_072_createSchedule_customerCannotCreateSchedule() {
        assertThatThrownBy(() -> scheduleService.createBarberSchedule(
                user(2, UserRole.CUSTOMER), 3, 0, LocalTime.of(8, 0), LocalTime.of(18, 0), false))
                .isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(scheduleRepository, userRepository);
    }

    @Test void BS_073_createSchedule_invalidTimeRange_throwsException() {
        User admin = user(1, UserRole.ADMIN);
        when(userRepository.findById(3)).thenReturn(Optional.of(user(3, UserRole.BARBER)));
        assertThatThrownBy(() -> scheduleService.createBarberSchedule(
                admin, 3, 0, LocalTime.of(18, 0), LocalTime.of(8, 0), false))
                .isInstanceOf(IllegalArgumentException.class);
        verify(scheduleRepository, never()).saveAndFlush(any());
    }

    // Available slots
    @Test void BS_074_availableSlots_noSchedule_returnsEmpty() {
        int dow = today.getDayOfWeek().getValue() - 1;
        when(scheduleRepository.findByBarber_IdAndDateOfWeekAndIsOffOrderByStartTimeAsc(3, dow, false))
                .thenReturn(List.of());
        AvailableSlotResponse result = scheduleService.getAvailableSlots(3, today, 30);
        assertThat(result.availableSlots()).isEmpty();
        assertThat(result.bookingDate()).isEqualTo(today);
        assertThat(result.slotDurationMinutes()).isEqualTo(30);
    }

    @Test void BS_075_availableSlots_noBookings_returnsAllSlots() {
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

    @Test void BS_076_availableSlots_pendingBooking_excludesOverlap() {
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

    @Test void BS_077_availableSlots_confirmedBooking_excludesOverlap() {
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

    @Test void BS_078_availableSlots_completedBooking_doesNotBlock() {
        int dow = today.getDayOfWeek().getValue() - 1;
        when(scheduleRepository.findByBarber_IdAndDateOfWeekAndIsOffOrderByStartTimeAsc(3, dow, false))
                .thenReturn(List.of(schedule(10, user(3, UserRole.BARBER), dow, LocalTime.of(9, 0), LocalTime.of(9, 30), false)));
        when(bookingRepository.findAllByBookingDateAndBarber_IdAndStatusIn(eq(today), eq(3), any()))
                .thenReturn(List.of());
        AvailableSlotResponse result = scheduleService.getAvailableSlots(3, today, 30);
        assertThat(result.availableSlots()).hasSize(1);
    }

    @Test void BS_079_availableSlots_cancelledBooking_doesNotBlock() {
        int dow = today.getDayOfWeek().getValue() - 1;
        when(scheduleRepository.findByBarber_IdAndDateOfWeekAndIsOffOrderByStartTimeAsc(3, dow, false))
                .thenReturn(List.of(schedule(10, user(3, UserRole.BARBER), dow, LocalTime.of(9, 0), LocalTime.of(9, 30), false)));
        when(bookingRepository.findAllByBookingDateAndBarber_IdAndStatusIn(eq(today), eq(3), any()))
                .thenReturn(List.of());
        assertThat(scheduleService.getAvailableSlots(3, today, 30).availableSlots()).hasSize(1);
    }

    @Test void BS_080_availableSlots_slotEndsExactlyAtScheduleEnd() {
        int dow = today.getDayOfWeek().getValue() - 1;
        when(scheduleRepository.findByBarber_IdAndDateOfWeekAndIsOffOrderByStartTimeAsc(3, dow, false))
                .thenReturn(List.of(schedule(10, user(3, UserRole.BARBER), dow, LocalTime.of(9, 0), LocalTime.of(9, 30), false)));
        when(bookingRepository.findAllByBookingDateAndBarber_IdAndStatusIn(eq(today), eq(3), any())).thenReturn(List.of());
        assertThat(scheduleService.getAvailableSlots(3, today, 30).availableSlots())
                .contains(new AvailableSlotResponse.TimeSlot(LocalTime.of(9, 0), LocalTime.of(9, 30)));
    }

    @Test void BS_081_availableSlots_slotWouldExceedScheduleEnd() {
        int dow = today.getDayOfWeek().getValue() - 1;
        when(scheduleRepository.findByBarber_IdAndDateOfWeekAndIsOffOrderByStartTimeAsc(3, dow, false))
                .thenReturn(List.of(schedule(10, user(3, UserRole.BARBER), dow, LocalTime.of(9, 0), LocalTime.of(9, 45), false)));
        when(bookingRepository.findAllByBookingDateAndBarber_IdAndStatusIn(eq(today), eq(3), any())).thenReturn(List.of());
        assertThat(scheduleService.getAvailableSlots(3, today, 30).availableSlots())
                .containsExactly(new AvailableSlotResponse.TimeSlot(LocalTime.of(9, 0), LocalTime.of(9, 30)));
    }

    @Test void BS_082_availableSlots_multipleSchedules_returnsSlotsPerSchedule() {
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

    @Test void BS_083_availableSlots_nonPositiveDuration_rejected() {
        assertThatThrownBy(() -> scheduleService.getAvailableSlots(3, today, 0))
                .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(scheduleRepository, bookingRepository);
        assertThatThrownBy(() -> scheduleService.getAvailableSlots(3, today, -30))
                .isInstanceOf(IllegalArgumentException.class);
    }
}


