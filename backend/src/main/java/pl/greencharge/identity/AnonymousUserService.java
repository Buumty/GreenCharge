package pl.greencharge.identity;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
public class AnonymousUserService {

    private static final String COOKIE_NAME = "greencharge_user";
    private static final Pattern UUID_V4 = Pattern.compile(
            "(?i)[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}");

    private final boolean cookieSecure;

    public AnonymousUserService(@Value("${greencharge.identity.cookie-secure}") boolean cookieSecure) {
        this.cookieSecure = cookieSecure;
    }

    public UUID resolveUserId(HttpServletRequest request, HttpServletResponse response) {
        UUID existingUserId = readUserId(request.getCookies());
        if (existingUserId != null) {
            return existingUserId;
        }

        UUID userId = UUID.randomUUID();
        ResponseCookie cookie = ResponseCookie.from(COOKIE_NAME, userId.toString())
                .httpOnly(true)
                .sameSite("Lax")
                .path("/api")
                .maxAge(Duration.ofDays(365))
                .secure(cookieSecure)
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
        return userId;
    }

    private static UUID readUserId(Cookie[] cookies) {
        if (cookies == null) {
            return null;
        }

        Cookie identityCookie = null;
        for (Cookie cookie : cookies) {
            if (COOKIE_NAME.equals(cookie.getName())) {
                if (identityCookie != null) {
                    return null;
                }
                identityCookie = cookie;
            }
        }

        String value = identityCookie == null ? null : identityCookie.getValue();
        return value != null && UUID_V4.matcher(value).matches() ? UUID.fromString(value) : null;
    }
}
