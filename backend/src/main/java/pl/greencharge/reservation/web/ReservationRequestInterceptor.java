package pl.greencharge.reservation.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpMethod;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import pl.greencharge.reservation.web.exception.RequestProtectionException;

class ReservationRequestInterceptor implements HandlerInterceptor {

    private static final String PROTECTION_HEADER = "X-GreenCharge-Request";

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
}
