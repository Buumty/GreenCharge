package pl.greencharge.identity;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class AnonymousUserServiceTest {

    private static final String COOKIE_NAME = "greencharge_user";
    private static final String EXISTING_ID = "123e4567-e89b-42d3-a456-426614174000";
    private static final String OTHER_ID = "123e4567-e89b-42d3-a456-426614174001";

    private final AnonymousUserService service = new AnonymousUserService(false);

    @Test
    void generatesVersionFourIdAndSetsCookieWithMatchingValue() {
        var response = new MockHttpServletResponse();

        UUID userId = service.resolveUserId(new MockHttpServletRequest(), response);

        assertThat(userId.version()).isEqualTo(4);
        assertThat(userId.variant()).isEqualTo(2);
        assertThat(response.getHeader(HttpHeaders.SET_COOKIE)).startsWith(COOKIE_NAME + "=" + userId + ";");
    }

    @ParameterizedTest
    @ValueSource(strings = {EXISTING_ID, "123E4567-E89B-42D3-A456-426614174000"})
    void reusesCanonicalVersionFourCookieWithoutSettingItAgain(String cookieValue) {
        var request = new MockHttpServletRequest();
        request.setCookies(new Cookie("other", OTHER_ID), new Cookie(COOKIE_NAME, cookieValue));
        var response = new MockHttpServletResponse();

        assertThat(service.resolveUserId(request, response)).isEqualTo(UUID.fromString(EXISTING_ID));
        assertThat(response.getHeaders(HttpHeaders.SET_COOKIE)).isEmpty();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {
            "not-a-uuid",
            "123e4567-e89b-12d3-a456-426614174000",
            "1-1-4000-8000-1",
            "123e4567-e89b-42d3-0456-426614174000",
            " 123e4567-e89b-42d3-a456-426614174000"
    })
    void replacesInvalidIdentityCookie(String cookieValue) {
        var request = new MockHttpServletRequest();
        request.setCookies(new Cookie(COOKIE_NAME, cookieValue));
        var response = new MockHttpServletResponse();

        UUID userId = service.resolveUserId(request, response);

        assertThat(userId.version()).isEqualTo(4);
        assertThat(userId.toString()).isNotEqualTo(cookieValue);
        assertThat(response.getHeader(HttpHeaders.SET_COOKIE)).startsWith(COOKIE_NAME + "=" + userId + ";");
    }

    @Test
    void ignoresOtherCookiesAndIdentitySuppliedOutsideCookies() {
        var request = new MockHttpServletRequest();
        request.setCookies(new Cookie("other", EXISTING_ID));
        request.setParameter(COOKIE_NAME, EXISTING_ID);
        request.addHeader(HttpHeaders.AUTHORIZATION, "Bearer " + EXISTING_ID);
        request.setContent(EXISTING_ID.getBytes(StandardCharsets.UTF_8));
        var response = new MockHttpServletResponse();

        UUID userId = service.resolveUserId(request, response);

        assertThat(userId).isNotEqualTo(UUID.fromString(EXISTING_ID));
        assertThat(response.getHeader(HttpHeaders.SET_COOKIE)).startsWith(COOKIE_NAME + "=" + userId + ";");
    }

    @ParameterizedTest
    @ValueSource(strings = {EXISTING_ID, OTHER_ID, "invalid"})
    void generatesNewIdentityWhenNameAppearsMoreThanOnce(String secondValue) {
        var request = new MockHttpServletRequest();
        request.setCookies(new Cookie(COOKIE_NAME, EXISTING_ID), new Cookie(COOKIE_NAME, secondValue));
        var response = new MockHttpServletResponse();

        UUID userId = service.resolveUserId(request, response);

        assertThat(userId).isNotIn(UUID.fromString(EXISTING_ID), UUID.fromString(OTHER_ID));
        assertThat(response.getHeader(HttpHeaders.SET_COOKIE)).startsWith(COOKIE_NAME + "=" + userId + ";");
    }

    @Test
    void generatesDifferentIdsForIndependentRequestsWithoutCookies() {
        UUID firstId = service.resolveUserId(new MockHttpServletRequest(), new MockHttpServletResponse());
        UUID secondId = service.resolveUserId(new MockHttpServletRequest(), new MockHttpServletResponse());

        assertThat(firstId).isNotEqualTo(secondId);
    }

    @Test
    void setsRequiredAttributesWithoutSecureOrDomainForLocalConfiguration() {
        var response = new MockHttpServletResponse();

        service.resolveUserId(new MockHttpServletRequest(), response);

        assertThat(response.getHeader(HttpHeaders.SET_COOKIE))
                .contains("; HttpOnly", "; SameSite=Lax", "; Path=/api", "; Max-Age=31536000")
                .doesNotContain("; Secure", "; Domain=");
    }

    @Test
    void setsSecureForProductionConfiguration() {
        var response = new MockHttpServletResponse();

        new AnonymousUserService(true).resolveUserId(new MockHttpServletRequest(), response);

        assertThat(response.getHeader(HttpHeaders.SET_COOKIE)).contains("; Secure");
    }

    @Test
    void appendsCookieWithoutOverwritingExistingSetCookieHeader() {
        var response = new MockHttpServletResponse();
        String existingHeader = "other=kept; Path=/";
        response.addHeader(HttpHeaders.SET_COOKIE, existingHeader);

        UUID userId = service.resolveUserId(new MockHttpServletRequest(), response);

        assertThat(response.getHeaders(HttpHeaders.SET_COOKIE)).satisfiesExactly(
                header -> assertThat(header).isEqualTo(existingHeader),
                header -> assertThat(header).startsWith(COOKIE_NAME + "=" + userId + ";"));
    }
}
