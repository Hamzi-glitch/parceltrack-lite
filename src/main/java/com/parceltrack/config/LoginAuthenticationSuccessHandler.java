package com.parceltrack.config;

import com.parceltrack.user.LoginAttemptService;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.SimpleUrlAuthenticationSuccessHandler;
import org.springframework.stereotype.Component;

import java.io.IOException;

@Component
public class LoginAuthenticationSuccessHandler extends SimpleUrlAuthenticationSuccessHandler {

    private final LoginAttemptService loginAttemptService;

    public LoginAuthenticationSuccessHandler(LoginAttemptService loginAttemptService) {
        super("/dashboard");
        this.loginAttemptService = loginAttemptService;
    }

    @Override
    public void onAuthenticationSuccess(HttpServletRequest request, HttpServletResponse response,
                                        Authentication authentication) throws IOException, ServletException {
        if (loginAttemptService.recordSuccess(authentication.getName())) {
            getRedirectStrategy().sendRedirect(request, response, request.getContextPath() + "/change-password");
            return;
        }
        super.onAuthenticationSuccess(request, response, authentication);
    }
}
