package com.j2ee.HaircutSchedule.controller;

import com.j2ee.HaircutSchedule.config.GraphQLConfig;
import com.j2ee.HaircutSchedule.dto.response.PageResponse;
import com.j2ee.HaircutSchedule.dto.response.ServiceResponse;
import com.j2ee.HaircutSchedule.enums.UserRole;
import com.j2ee.HaircutSchedule.service.ServiceService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.graphql.test.autoconfigure.GraphQlTest;
import org.springframework.context.annotation.Import;
import org.springframework.graphql.test.tester.GraphQlTester;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

@GraphQlTest(com.j2ee.HaircutSchedule.controller.graphql.ServiceController.class)
@Import({
        GraphQLConfig.class,
        GraphQlControllerTestSupport.MethodSecurityConfiguration.class
})
class ServiceControllerAuthorizationGraphQlTest {

    @Autowired
    private GraphQlTester graphQlTester;

    @MockitoBean
    private ServiceService serviceService;

    @AfterEach
    void clearAuthentication() {
        GraphQlControllerTestSupport.clearAuthentication();
    }

    @Test
    void adminServices_admin_returnsPage() {
        GraphQlControllerTestSupport.authenticate(UserRole.ADMIN);
        when(serviceService.getAdminServices(
                2, 5, "Cut", new BigDecimal("100"), new BigDecimal("500"), 20, 60, false
        )).thenReturn(servicePage(serviceResponse(1, false)));

        graphQlTester.document("""
                query {
                    adminServices(
                        page: 2
                        limit: 5
                        name: "Cut"
                        minPrice: 100
                        maxPrice: 500
                        minDurationMinutes: 20
                        maxDurationMinutes: 60
                        isActive: false
                    ) {
                        items { id name isActive }
                        pageInfo { total page limit pages }
                    }
                }
                """)
                .execute()
                .path("adminServices.items[0].isActive").entity(Boolean.class).isEqualTo(false);

        verify(serviceService).getAdminServices(
                2, 5, "Cut", new BigDecimal("100"), new BigDecimal("500"), 20, 60, false
        );
    }

    @Test
    void adminServices_customerDenied() {
        GraphQlControllerTestSupport.authenticate(UserRole.CUSTOMER);
        var result = graphQlTester.document("""
                query { adminServices { items { id } pageInfo { total } } }
                """).execute();

        result.errors().satisfy(errors -> assertThat(errors).isNotEmpty());
        verifyNoInteractions(serviceService);
    }

    @Test
    void adminService_adminCanReadInactive() {
        GraphQlControllerTestSupport.authenticate(UserRole.ADMIN);
        when(serviceService.getServiceById(12, false)).thenReturn(serviceResponse(12, false));

        graphQlTester.document("query { adminService(id: \"12\") { id isActive } }")
                .execute()
                .path("adminService.isActive").entity(Boolean.class).isEqualTo(false);

        verify(serviceService).getServiceById(12, false);
    }

    @Test
    void adminService_customerDenied() {
        GraphQlControllerTestSupport.authenticate(UserRole.CUSTOMER);
        var result = graphQlTester.document("query { adminService(id: \"12\") { id } }").execute();

        result.errors().satisfy(errors -> assertThat(errors).isNotEmpty());
        verifyNoInteractions(serviceService);
    }

    @Test
    void service_publicDoesNotExposeIsActive() {
        var result = graphQlTester.document("query { service(id: \"12\") { id isActive } }").execute();

        result.errors().satisfy(errors -> assertThat(errors).isNotEmpty());
        verifyNoInteractions(serviceService);
    }

    @Test
    void updateService_partialInput_success() {
        GraphQlControllerTestSupport.authenticate(UserRole.ADMIN);
        when(serviceService.updateService(
                eq(12),
                GraphQlControllerTestSupport.providedArgumentValue("Updated service"),
                GraphQlControllerTestSupport.omittedArgumentValue(),
                GraphQlControllerTestSupport.omittedArgumentValue(),
                GraphQlControllerTestSupport.omittedArgumentValue(),
                GraphQlControllerTestSupport.omittedArgumentValue()
        )).thenReturn(serviceResponse(12, true, "Updated service"));

        graphQlTester.document("""
                mutation {
                    updateService(id: "12", input: { name: "Updated service" }) {
                        id
                        name
                    }
                }
                """)
                .execute()
                .path("updateService.name").entity(String.class).isEqualTo("Updated service");

        verify(serviceService).updateService(
                eq(12),
                GraphQlControllerTestSupport.providedArgumentValue("Updated service"),
                GraphQlControllerTestSupport.omittedArgumentValue(),
                GraphQlControllerTestSupport.omittedArgumentValue(),
                GraphQlControllerTestSupport.omittedArgumentValue(),
                GraphQlControllerTestSupport.omittedArgumentValue()
        );
    }

    @Test
    void updateService_customerDenied() {
        GraphQlControllerTestSupport.authenticate(UserRole.CUSTOMER);
        var result = graphQlTester.document("""
                mutation { updateService(id: "12", input: { name: "Denied" }) { id } }
                """).execute();

        result.errors().satisfy(errors -> assertThat(errors).isNotEmpty());
        verifyNoInteractions(serviceService);
    }

    private PageResponse<ServiceResponse> servicePage(ServiceResponse item) {
        return new PageResponse<>(
                List.of(item),
                new PageResponse.PageInfo(1, 2, 5, 1)
        );
    }

    private ServiceResponse serviceResponse(int id, boolean active) {
        return serviceResponse(id, active, "Cut");
    }

    private ServiceResponse serviceResponse(int id, boolean active, String name) {
        return ServiceResponse.builder()
                .id(id)
                .name(name)
                .description("Description")
                .price(new BigDecimal("100"))
                .durationMinutes(30)
                .isActive(active)
                .build();
    }
}
