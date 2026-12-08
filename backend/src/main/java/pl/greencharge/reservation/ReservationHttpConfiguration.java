package pl.greencharge.reservation;

import jakarta.servlet.Filter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration(proxyBeanMethods = false)
class ReservationHttpConfiguration implements WebMvcConfigurer {

    private static final String PROTECTION_HEADER = "X-GreenCharge-Request";

    @Bean
    FilterRegistrationBean<Filter> reservationCacheControl() {
        Filter filter = (request, response, chain) -> {
            ((HttpServletResponse) response).setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
            chain.doFilter(request, response);
        };
        var registration = new FilterRegistrationBean<>(filter);
        registration.addUrlPatterns("/api/reservations", "/api/reservations/*");
        return registration;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new HandlerInterceptor() {
            @Override
            public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
                if (handler instanceof HandlerMethod method
                        && ReservationController.class.isAssignableFrom(method.getBeanType())
                        && (HttpMethod.POST.matches(request.getMethod())
                        || HttpMethod.DELETE.matches(request.getMethod()))) {
                    var values = request.getHeaders(PROTECTION_HEADER);
                    if (values == null || !values.hasMoreElements()
                            || !"true".equals(values.nextElement()) || values.hasMoreElements()) {
                        throw new RequestProtectionException();
                    }
                }
                return true;
            }
        }).addPathPatterns("/api/reservations", "/api/reservations/{id}");
    }

    static final class RequestProtectionException extends RuntimeException {
    }
}
