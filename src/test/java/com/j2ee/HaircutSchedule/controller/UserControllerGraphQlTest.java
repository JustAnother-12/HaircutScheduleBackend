package com.j2ee.HaircutSchedule.controller;

import com.j2ee.HaircutSchedule.config.GraphQLConfig;
import com.j2ee.HaircutSchedule.dto.response.PageResponse;
import com.j2ee.HaircutSchedule.dto.response.UserResponse;
import com.j2ee.HaircutSchedule.enums.UserRole;
import com.j2ee.HaircutSchedule.service.UserService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.graphql.test.autoconfigure.GraphQlTest;
import org.springframework.context.annotation.Import;
import org.springframework.graphql.test.tester.GraphQlTester;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

@GraphQlTest(com.j2ee.HaircutSchedule.controller.graphql.UserController.class)
@Import({
        GraphQLConfig.class,
        GraphQlControllerTestSupport.MethodSecurityConfiguration.class
})
class UserControllerGraphQlTest {

    @Autowired
    private GraphQlTester graphQlTester;

    @MockitoBean
    private UserService userService;

    @AfterEach
    void clearAuthentication() {
        GraphQlControllerTestSupport.clearAuthentication();
    }

    @Test
    void me_authenticated_returnsCurrentUser() {
        var currentUser = GraphQlControllerTestSupport.authenticate(UserRole.CUSTOMER);
        when(userService.getCurrentUser(currentUser)).thenReturn(userResponse(7, UserRole.CUSTOMER));

        graphQlTester.document("query { me { id fullName email role } }")
                .execute()
                .path("me.email").entity(String.class).isEqualTo("user7@example.com");

        verify(userService).getCurrentUser(currentUser);
    }

    @Test
    void me_anonymous_denied() {
        var result = graphQlTester.document("query { me { id } }").execute();

        result.errors().satisfy(errors -> assertThat(errors).isNotEmpty());
        verifyNoInteractions(userService);
    }

    @Test
    void users_admin_returnsPage() {
        GraphQlControllerTestSupport.authenticate(UserRole.ADMIN);
        when(userService.getUsers(2, 5, "Test", "a@example.com", null, UserRole.BARBER))
                .thenReturn(page(userResponse(2, UserRole.BARBER)));

        graphQlTester.document("""
                query {
                    users(page: 2, limit: 5, fullName: "Test", email: "a@example.com", role: BARBER) {
                        items { id role }
                        pageInfo { total page limit pages }
                    }
                }
                """)
                .execute()
                .path("users.items[0].role").entity(String.class).isEqualTo("BARBER");

        verify(userService).getUsers(2, 5, "Test", "a@example.com", null, UserRole.BARBER);
    }

    @Test
    void users_customer_denied() {
        GraphQlControllerTestSupport.authenticate(UserRole.CUSTOMER);
        var result = graphQlTester.document("query { users { items { id } pageInfo { total } } }").execute();

        result.errors().satisfy(errors -> assertThat(errors).isNotEmpty());
        verifyNoInteractions(userService);
    }

    @Test
    void barbers_public_returnsPage() {
        when(userService.getBarbers(1, 3, "Barber", null, null, true))
                .thenReturn(page(userResponse(3, UserRole.BARBER)));

        graphQlTester.document("""
                query {
                    barbers(page: 1, limit: 3, fullName: "Barber", isActive: true) {
                        items { id role }
                        pageInfo { total page }
                    }
                }
                """)
                .execute()
                .path("barbers.items[0].id").entity(Integer.class).isEqualTo(3);

        verify(userService).getBarbers(1, 3, "Barber", null, null, true);
    }

    @Test
    void barber_notFound_returnsError() {
        when(userService.getBarberById(404)).thenThrow(new IllegalArgumentException("Barber not found"));

        var result = graphQlTester.document("query { barber(id: \"404\") { id } }").execute();

        result.errors().satisfy(errors -> assertThat(errors).isNotEmpty());
    }

    @Test
    void barber_invalidId_returnsError() {
        var result = graphQlTester.document("query { barber(id: \"not-an-id\") { id } }").execute();

        result.errors().satisfy(errors -> assertThat(errors).isNotEmpty());
        verifyNoInteractions(userService);
    }

    @Test
    void user_adminQuery_returnsUser() {
        GraphQlControllerTestSupport.authenticate(UserRole.ADMIN);
        when(userService.getUserById(15)).thenReturn(userResponse(15, UserRole.CUSTOMER));

        graphQlTester.document("query { user(id: \"15\") { id email role } }")
                .execute()
                .path("user.id").entity(String.class).isEqualTo("15");

        verify(userService).getUserById(15);
    }

    @Test
    void user_customerDenied() {
        GraphQlControllerTestSupport.authenticate(UserRole.CUSTOMER);
        var result = graphQlTester.document("query { user(id: \"15\") { id } }").execute();

        result.errors().satisfy(errors -> assertThat(errors).isNotEmpty());
        verifyNoInteractions(userService);
    }

    @Test
    void updateMyProfile_bindsInputCorrectly() {
        var currentUser = GraphQlControllerTestSupport.authenticate(UserRole.CUSTOMER);
        when(userService.updateCurrentUserProfile(
                eq(currentUser),
                GraphQlControllerTestSupport.providedArgumentValue("Updated Name"),
                GraphQlControllerTestSupport.omittedArgumentValue(),
                GraphQlControllerTestSupport.providedArgumentValue("0912345678")
        )).thenReturn(userResponse(7, UserRole.CUSTOMER));

        graphQlTester.document("""
                mutation {
                    updateMyProfile(input: { fullName: "Updated Name", phone: "0912345678" }) {
                        id
                    }
                }
                """).execute().path("updateMyProfile.id").entity(String.class).isEqualTo("7");

        verify(userService).updateCurrentUserProfile(
                eq(currentUser),
                GraphQlControllerTestSupport.providedArgumentValue("Updated Name"),
                GraphQlControllerTestSupport.omittedArgumentValue(),
                GraphQlControllerTestSupport.providedArgumentValue("0912345678")
        );
    }

    @Test
    void updateMyProfile_anonymousDenied() {
        var result = graphQlTester.document("""
                mutation { updateMyProfile(input: { fullName: "New Name" }) { id } }
                """).execute();

        result.errors().satisfy(errors -> assertThat(errors).isNotEmpty());
        verifyNoInteractions(userService);
    }

    @Test
    void updateMyPassword_success() {
        var currentUser = GraphQlControllerTestSupport.authenticate(UserRole.CUSTOMER);
        when(userService.updateCurrentUserPassword(
                eq(currentUser),
                GraphQlControllerTestSupport.providedArgumentValue("old-secret"),
                GraphQlControllerTestSupport.providedArgumentValue("new-secret")
        )).thenReturn(true);

        graphQlTester.document("""
                mutation {
                    updateMyPassword(input: { oldPassword: "old-secret", newPassword: "new-secret" })
                }
                """).execute().path("updateMyPassword").entity(Boolean.class).isEqualTo(true);

        verify(userService).updateCurrentUserPassword(
                eq(currentUser),
                GraphQlControllerTestSupport.providedArgumentValue("old-secret"),
                GraphQlControllerTestSupport.providedArgumentValue("new-secret")
        );
    }

    @Test
    void createUser_admin_success() {
        GraphQlControllerTestSupport.authenticate(UserRole.ADMIN);
        when(userService.createUser("Barber", "barber@example.com", "0911111111", "secret", UserRole.BARBER))
                .thenReturn(userResponse(8, UserRole.BARBER));

        graphQlTester.document("""
                mutation {
                    createUser(
                        fullName: "Barber"
                        email: "barber@example.com"
                        phone: "0911111111"
                        password: "secret"
                        role: BARBER
                    ) { id role }
                }
                """)
                .execute()
                .path("createUser.role").entity(String.class).isEqualTo("BARBER");

        verify(userService).createUser("Barber", "barber@example.com", "0911111111", "secret", UserRole.BARBER);
    }

    @Test
    void createUser_customerDenied() {
        GraphQlControllerTestSupport.authenticate(UserRole.CUSTOMER);
        var result = graphQlTester.document("""
                mutation {
                    createUser(fullName: "New", email: "new@example.com", phone: "0900000000", password: "pw", role: CUSTOMER) { id }
                }
                """).execute();

        result.errors().satisfy(errors -> assertThat(errors).isNotEmpty());
        verifyNoInteractions(userService);
    }

    @Test
    void updateUser_partialInput_success() {
        GraphQlControllerTestSupport.authenticate(UserRole.ADMIN);
        when(userService.updateUser(
                eq(9),
                GraphQlControllerTestSupport.providedArgumentValue("Updated"),
                GraphQlControllerTestSupport.omittedArgumentValue(),
                GraphQlControllerTestSupport.omittedArgumentValue(),
                GraphQlControllerTestSupport.omittedArgumentValue(),
                GraphQlControllerTestSupport.omittedArgumentValue()
        )).thenReturn(userResponse(9, UserRole.CUSTOMER));

        graphQlTester.document("""
                mutation { updateUser(id: "9", input: { fullName: "Updated" }) { id } }
                """).execute().path("updateUser.id").entity(String.class).isEqualTo("9");

        verify(userService).updateUser(
                eq(9),
                GraphQlControllerTestSupport.providedArgumentValue("Updated"),
                GraphQlControllerTestSupport.omittedArgumentValue(),
                GraphQlControllerTestSupport.omittedArgumentValue(),
                GraphQlControllerTestSupport.omittedArgumentValue(),
                GraphQlControllerTestSupport.omittedArgumentValue()
        );
    }

    @Test
    void updateUser_customerDenied() {
        GraphQlControllerTestSupport.authenticate(UserRole.CUSTOMER);
        var result = graphQlTester.document("""
                mutation { updateUser(id: "9", input: { fullName: "Updated" }) { id } }
                """).execute();

        result.errors().satisfy(errors -> assertThat(errors).isNotEmpty());
        verifyNoInteractions(userService);
    }

    private PageResponse<UserResponse> page(UserResponse item) {
        return new PageResponse<>(
                List.of(item),
                new PageResponse.PageInfo(1, 1, 10, 1)
        );
    }

    private UserResponse userResponse(int id, UserRole role) {
        return UserResponse.builder()
                .id(id)
                .fullName("Test User")
                .email("user" + id + "@example.com")
                .phone("0901234567")
                .role(role)
                .isActive(true)
                .build();
    }
}
