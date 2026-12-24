package com.woopaca.likeknu.config;

import com.woopaca.likeknu.admin.AdminLoginGuard;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.savedrequest.HttpSessionRequestCache;
import org.springframework.security.web.savedrequest.SavedRequest;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.filter.RelativeRedirectFilter;
import org.springframework.web.util.UriComponentsBuilder;

import java.io.IOException;
import java.time.Duration;

@Configuration
@EnableWebSecurity
public class SecurityConfiguration {

    /** 앱, 수집, 동아리 관리에서 로그인 없이 부르는 주소 */
    private static final String[] PUBLIC_PATHS = {"/api/**", "/actuator/**", "/collect/**", "/univ-club/**"};
    private static final String LOGIN_PATH = "/admin/login";
    private static final Duration REMEMBER_ME_DURATION = Duration.ofDays(30);

    @Value("${admin.username}")
    private String username;
    @Value("${admin.password}")
    private String password;

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http, Environment environment)
            throws Exception {
        boolean isLocal = environment.acceptsProfiles(Profiles.of("local", "local-dev", "test"));
        AdminLoginGuard loginGuard = new AdminLoginGuard();
        HttpSessionRequestCache requestCache = new HttpSessionRequestCache();
        // 로그인한 뒤에는 어드민에서 열려던 화면으로만 돌아간다.
        requestCache.setRequestMatcher(PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.GET, "/admin/**"));

        return http.authorizeHttpRequests(authorize -> authorize
                        .requestMatchers(PUBLIC_PATHS).permitAll()
                        .requestMatchers(LOGIN_PATH, "/admin/assets/**").permitAll()
                        .requestMatchers("/admin/**").hasRole("ADMIN")
                        .anyRequest().authenticated())
                .formLogin(formLogin -> formLogin.loginPage(LOGIN_PATH)
                        .successHandler((request, response, authentication) -> {
                            loginGuard.reset(clientOf(request));
                            SavedRequest savedRequest = requestCache.getRequest(request, response);
                            requestCache.removeRequest(request, response);
                            response.sendRedirect(savedRequest == null ? "/admin" : toPath(savedRequest));
                        })
                        .failureHandler((request, response, exception) -> {
                            loginGuard.recordFailure(clientOf(request));
                            response.sendRedirect(LOGIN_PATH + "?error");
                        }))
                .rememberMe(rememberMe -> rememberMe
                        .tokenValiditySeconds((int) REMEMBER_ME_DURATION.toSeconds())
                        .useSecureCookie(!isLocal))
                .logout(logout -> logout.logoutUrl("/admin/logout")
                        .logoutSuccessUrl(LOGIN_PATH))
                .exceptionHandling(handling -> handling.authenticationEntryPoint(
                        (request, response, exception) -> response.sendRedirect(LOGIN_PATH))
                        // 화면을 오래 열어 두어 요청을 확인할 수 없을 때
                        .accessDeniedHandler((request, response, exception) -> response.sendRedirect("/admin?expired")))
                .requestCache(cache -> cache.requestCache(requestCache))
                .csrf(csrf -> csrf
                        // 세션이 끝나거나 서버를 다시 켜도 열어 둔 화면의 버튼이 동작하게 쿠키에 둔다.
                        .csrfTokenRepository(new CookieCsrfTokenRepository())
                        .ignoringRequestMatchers(PUBLIC_PATHS))
                .addFilterBefore(new LoginLockFilter(loginGuard), UsernamePasswordAuthenticationFilter.class)
                .build();
    }

    /** 앞단에서 HTTPS를 처리해 서버는 주소를 http로 알고 있으므로, 도메인 없이 경로로만 이동시킨다. */
    @Bean
    public FilterRegistrationBean<RelativeRedirectFilter> adminRelativeRedirectFilter() {
        FilterRegistrationBean<RelativeRedirectFilter> registration =
                new FilterRegistrationBean<>(new RelativeRedirectFilter());
        registration.addUrlPatterns("/admin", "/admin/*");
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE);
        return registration;
    }

    @Bean
    public UserDetailsService userDetailsService() {
        BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
        UserDetails admin = User.withUsername(username)
                .password(password)
                .passwordEncoder(encoder::encode)
                .roles("USER", "ADMIN")
                .build();
        return new InMemoryUserDetailsManager(admin);
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    /** nginx가 맨 뒤에 붙인 주소가 실제로 접속한 곳이다. 앞의 값은 보낸 사람이 꾸며 쓸 수 있다. */
    private static String clientOf(HttpServletRequest request) {
        String forwardedFor = request.getHeader("X-Forwarded-For");
        if (!StringUtils.hasText(forwardedFor)) {
            return request.getRemoteAddr();
        }
        return forwardedFor.substring(forwardedFor.lastIndexOf(',') + 1).strip();
    }

    private static String toPath(SavedRequest savedRequest) {
        var uri = UriComponentsBuilder.fromUriString(savedRequest.getRedirectUrl())
                .replaceQueryParam("continue")
                .build();
        return uri.getQuery() == null ? uri.getPath() : uri.getPath() + "?" + uri.getQuery();
    }

    private static class LoginLockFilter extends OncePerRequestFilter {

        /** /%61dmin/login처럼 바꿔 쓴 주소도 잡도록 로그인 처리와 같은 방식으로 비교한다. */
        private final RequestMatcher loginMatcher = PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.POST, LOGIN_PATH);
        private final AdminLoginGuard loginGuard;

        private LoginLockFilter(AdminLoginGuard loginGuard) {
            this.loginGuard = loginGuard;
        }

        @Override
        protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
                throws ServletException, IOException {
            if (loginMatcher.matches(request) && loginGuard.isLocked(clientOf(request))) {
                response.sendRedirect(LOGIN_PATH + "?locked");
                return;
            }
            chain.doFilter(request, response);
        }
    }
}
