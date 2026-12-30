package de.leitstellelive.users;

import de.leitstellelive.creators.CreatorController;
import de.leitstellelive.deck.DeckDevices;
import de.leitstellelive.deck.DeckFilter;
import de.leitstellelive.discord.DiscordGate;
import de.leitstellelive.newsletter.NewsletterController;
import de.leitstellelive.system.MaintenanceFilter;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;

@Configuration
@ConditionalOnWebApplication
class SecurityConfig {

    @Bean
    SecurityFilterChain security(HttpSecurity http, SecurityContextRepository contexts, MaintenanceFilter maintenance,
                                 IpBlocks blocks, DiscordGate discord, DeckDevices decks,
                                 UserService users, ObjectProvider<SignIn> signIn) throws Exception {
        // Token steht im lesbaren Cookie XSRF-TOKEN, der Client schickt es im Header X-XSRF-TOKEN zurück.
        CsrfTokenRequestAttributeHandler csrfHandler = new CsrfTokenRequestAttributeHandler();
        csrfHandler.setCsrfRequestAttributeName(null);
        return http
                .csrf(c -> c.csrfTokenRepository(CookieCsrfTokenRepository.withHttpOnlyFalse())
                        .csrfTokenRequestHandler(csrfHandler)
                        // Eigenes Token, nur lokal erreichbar (siehe InternalController).
                        .ignoringRequestMatchers("/internal/**")
                        // Mailprogramme melden direkt ab, den Zugang gibt der geheime Schlüssel in der Adresse.
                        .ignoringRequestMatchers(NewsletterController.UNSUBSCRIBE)
                        // Dort gilt nur der Schlüssel des Stream Decks, keine Sitzung.
                        .ignoringRequestMatchers(DeckFilter::covers))
                .securityContext(c -> c.securityContextRepository(contexts))
                .authorizeHttpRequests(a -> a
                        .requestMatchers(HttpMethod.GET, "/api/health", "/api/v1/config", "/api/v1/icons/*", "/api/v1/alliance-images/*", "/api/v1/discord/callback",
                                GoogleIdentity.CALLBACK, "/api/v1/auth/external", CreatorController.OFFER, NewsletterController.UNSUBSCRIBE,
                                "/api/v1/forum", "/api/v1/forum/**", "/api/v1/wiki", "/api/v1/wiki/**", "/api/v1/news/web", "/api/v1/news/web/**", "/api/v1/donation").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/auth/login", "/api/v1/auth/register", "/api/v1/auth/forgot",
                                "/api/v1/auth/reset", "/api/v1/auth/external/*", "/api/v1/auth/register/external",
                                NewsletterController.UNSUBSCRIBE, "/api/v1/forum/login", "/api/v1/donation/paypal", "/api/v1/donation/paypal/finish", "/api/v1/deck/pair").permitAll()
                        .requestMatchers("/internal/**", "/error", "/api/v1/site/**").permitAll()
                        .requestMatchers("/api/v1/**", "/ws").authenticated()
                        .anyRequest().denyAll())
                .addFilterBefore(new DeckFilter(decks), AuthorizationFilter.class)
                .addFilterBefore(new SessionCheckFilter(users, signIn), AuthorizationFilter.class)
                // Erst nach der Sitzungsprüfung ist sicher, ob jemand zum Team gehört.
                .addFilterBefore(blocks, AuthorizationFilter.class)
                .addFilterAfter(maintenance, AuthorizationFilter.class)
                .addFilterAfter(discord, MaintenanceFilter.class)
                .exceptionHandling(e -> e
                        .authenticationEntryPoint((req, res, ex) -> message(res, 401, "Bitte melde dich an."))
                        .accessDeniedHandler((req, res, ex) -> message(res, 403, "Zugriff verweigert.")))
                .logout(l -> l.logoutUrl("/api/v1/auth/logout")
                        .logoutSuccessHandler((req, res, auth) -> res.setStatus(HttpServletResponse.SC_NO_CONTENT)))
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable)
                .build();
    }

    static void message(HttpServletResponse response, int status, String text) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write("{\"message\":\"" + text + "\"}");
    }

    /** Der Filter läuft nur in der Sicherheitskette, nicht zusätzlich als allgemeiner Servlet-Filter. */
    @Bean
    FilterRegistrationBean<MaintenanceFilter> maintenanceRegistration(MaintenanceFilter filter) {
        FilterRegistrationBean<MaintenanceFilter> bean = new FilterRegistrationBean<>(filter);
        bean.setEnabled(false);
        return bean;
    }

    @Bean
    FilterRegistrationBean<DiscordGate> discordGateRegistration(DiscordGate filter) {
        FilterRegistrationBean<DiscordGate> bean = new FilterRegistrationBean<>(filter);
        bean.setEnabled(false);
        return bean;
    }

    @Bean
    FilterRegistrationBean<IpBlocks> ipBlocksRegistration(IpBlocks filter) {
        FilterRegistrationBean<IpBlocks> bean = new FilterRegistrationBean<>(filter);
        bean.setEnabled(false);
        return bean;
    }

    @Bean
    SecurityContextRepository securityContextRepository() {
        return new HttpSessionSecurityContextRepository();
    }

    /** Verhindert das automatisch erzeugte Standardkonto. Die Anmeldung läuft über den AuthController. */
    @Bean
    UserDetailsService noDefaultUser() {
        return name -> {
            throw new UsernameNotFoundException(name);
        };
    }
}
