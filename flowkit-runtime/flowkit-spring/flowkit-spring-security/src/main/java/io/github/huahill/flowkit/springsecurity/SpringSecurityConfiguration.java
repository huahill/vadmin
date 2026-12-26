package io.github.huahill.flowkit.springsecurity;

import com.vaadin.flow.spring.security.VaadinSecurityConfigurer;
import com.vaadin.flow.spring.security.VaadinDefaultRequestCache;
import com.vaadin.flow.spring.security.VaadinSavedRequestAwareAuthenticationSuccessHandler;
import io.github.huahill.flowkit.brand.AdminBrandProperties;
import io.github.huahill.flowkit.contracts.auth.AuthorizationService;
import io.github.huahill.flowkit.contracts.auth.CurrentUserProvider;
import io.github.huahill.flowkit.contracts.auth.ExternalAccessResolver;
import io.github.huahill.flowkit.contracts.auth.ExternalIdentityMapper;
import io.github.huahill.flowkit.contracts.auth.LocalUserAccountLookup;
import io.github.huahill.flowkit.contracts.auth.LocalUserSessionLookup;
import io.github.huahill.flowkit.springsecurity.auth.AuthenticationVersionFilter;
import io.github.huahill.flowkit.springsecurity.auth.ExternalAuthenticationSuccessHandler;
import io.github.huahill.flowkit.springsecurity.auth.DiscardingOAuth2AuthorizedClientRepository;
import io.github.huahill.flowkit.springsecurity.auth.LocalUserDetailsService;
import io.github.huahill.flowkit.springsecurity.auth.LocalLoginAuthenticator;
import io.github.huahill.flowkit.springsecurity.auth.OidcAccessDeniedFailureHandler;
import io.github.huahill.flowkit.springsecurity.auth.OidcLocalUserAuthenticationSuccessHandler;
import io.github.huahill.flowkit.springsecurity.auth.SecurityContextCurrentUserProvider;
import io.github.huahill.flowkit.springsecurity.auth.SpringAuthorizationService;
import io.github.huahill.flowkit.springsecurity.ui.LoginView;
import java.util.List;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.Environment;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.authentication.session.ChangeSessionIdAuthenticationStrategy;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;

@Configuration(proxyBeanMethods = false)
@EnableWebSecurity
@EnableConfigurationProperties({OidcLoginProperties.class, AdminBrandProperties.class})
public class SpringSecurityConfiguration {
    @Bean
    PasswordEncoder passwordEncoder() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }

    @Bean
    LocalUserDetailsService localUserDetailsService(LocalUserAccountLookup accountLookup) {
        return new LocalUserDetailsService(accountLookup);
    }

    @Bean
    DaoAuthenticationProvider localAuthenticationProvider(LocalUserDetailsService userDetailsService,
                                                          PasswordEncoder passwordEncoder) {
        var provider = new DaoAuthenticationProvider(userDetailsService);
        provider.setPasswordEncoder(passwordEncoder);
        return provider;
    }

    @Bean
    LocalLoginAuthenticator localLoginAuthenticator(AuthenticationConfiguration authenticationConfiguration) throws Exception {
        return new LocalLoginAuthenticator(authenticationConfiguration.getAuthenticationManager(),
                new ChangeSessionIdAuthenticationStrategy(), new HttpSessionSecurityContextRepository());
    }

    @Bean
    AuthorizationService authorizationService() {
        return new SpringAuthorizationService();
    }

    @Bean
    CurrentUserProvider currentUserProvider() {
        return new SecurityContextCurrentUserProvider();
    }

    @Bean
    LocalLoginAvailability localLoginAvailability(Environment environment) {
        boolean external = "external".equalsIgnoreCase(environment.getProperty("flowkit.identity.mode", "local"));
        return new LocalLoginAvailability(!external);
    }

    @Bean
    OidcLoginAvailability oidcLoginAvailability(
            ObjectProvider<ClientRegistrationRepository> registrations,
            ObjectProvider<ExternalIdentityMapper> identityMappers,
            OidcLoginProperties properties,
            ObjectProvider<ExternalAccessResolver> externalResolvers) {
        var registrationId = properties.registrationId();
        var registrationRepository = registrations.getIfAvailable();
        boolean external = externalResolvers.getIfAvailable() != null;
        if (external && registrationRepository == null) {
            throw new IllegalStateException("External identity requires an OAuth2 client registration");
        }
        if (registrationRepository == null) {
            return new OidcLoginAvailability(false, registrationId);
        }
        if (!external) {
            List<ExternalIdentityMapper> mappers = identityMappers.orderedStream().toList();
            if (mappers.size() != 1) {
                throw new IllegalStateException("OIDC client registrations require exactly one ExternalIdentityMapper bean "
                        + "to resolve external subjects to existing local users");
            }
        }
        if (registrationRepository.findByRegistrationId(registrationId) == null) {
            throw new IllegalStateException("OIDC client registrations must include the default registration id '"
                    + registrationId + "'");
        }
        return new OidcLoginAvailability(true, registrationId);
    }

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, DaoAuthenticationProvider authenticationProvider,
                                            LocalUserSessionLookup sessionLookup,
                                            LocalUserAccountLookup accountLookup,
                                            OidcLoginAvailability oidcLoginAvailability,
                                            ObjectProvider<ExternalIdentityMapper> identityMappers,
                                            ObjectProvider<ExternalAccessResolver> externalResolvers,
                                            VaadinDefaultRequestCache requestCache,
                                            Environment environment) throws Exception {
        http.authenticationProvider(authenticationProvider);
        http.addFilterBefore(new AuthenticationVersionFilter(sessionLookup), AuthorizationFilter.class);
        http.authorizeHttpRequests(authorize -> authorize
                .requestMatchers("/flowkit/**").permitAll()
                .requestMatchers("/VAADIN/**").permitAll());
        http.with(VaadinSecurityConfigurer.vaadin(), configurer -> configurer.loginView(LoginView.class));
        if (oidcLoginAvailability.isAvailable()) {
            String loginPath = OidcAccessDeniedFailureHandler.resolveLoginPath(
                    environment.getProperty("vaadin.url-mapping", "/*"));
            var deniedFailureHandler = new OidcAccessDeniedFailureHandler(loginPath);
            var resolver = externalResolvers.getIfAvailable();
            AuthenticationSuccessHandler successHandler;
            if (resolver != null) {
                successHandler = externalSuccessHandler(resolver, requestCache, deniedFailureHandler);
            } else {
                var mapper = identityMappers.getIfUnique();
                if (mapper == null) {
                    throw new IllegalStateException("OIDC login requires exactly one ExternalIdentityMapper bean");
                }
                successHandler = oidcSuccessHandler(mapper, accountLookup, requestCache, deniedFailureHandler);
            }
            http.oauth2Login(configurer -> configurer
                    .loginPage(loginPath)
                    .authorizedClientRepository(discardingAuthorizedClientRepository())
                    .successHandler(successHandler)
                    .failureHandler(deniedFailureHandler));
        }
        return http.build();
    }

    ExternalAuthenticationSuccessHandler externalSuccessHandler(ExternalAccessResolver resolver,
                                                                VaadinDefaultRequestCache requestCache) {
        return externalSuccessHandler(resolver, requestCache, new OidcAccessDeniedFailureHandler());
    }

    ExternalAuthenticationSuccessHandler externalSuccessHandler(ExternalAccessResolver resolver,
                                                                VaadinDefaultRequestCache requestCache,
                                                                OidcAccessDeniedFailureHandler deniedFailureHandler) {
        var savedRequestHandler = new VaadinSavedRequestAwareAuthenticationSuccessHandler();
        savedRequestHandler.setRequestCache(requestCache);
        return new ExternalAuthenticationSuccessHandler(resolver, savedRequestHandler, deniedFailureHandler);
    }

    OidcLocalUserAuthenticationSuccessHandler oidcSuccessHandler(ExternalIdentityMapper identityMapper,
                                                                   LocalUserAccountLookup accountLookup,
                                                                   VaadinDefaultRequestCache requestCache) {
        return oidcSuccessHandler(identityMapper, accountLookup, requestCache, new OidcAccessDeniedFailureHandler());
    }

    OidcLocalUserAuthenticationSuccessHandler oidcSuccessHandler(ExternalIdentityMapper identityMapper,
                                                                   LocalUserAccountLookup accountLookup,
                                                                   VaadinDefaultRequestCache requestCache,
                                                                   OidcAccessDeniedFailureHandler deniedFailureHandler) {
        var savedRequestHandler = new VaadinSavedRequestAwareAuthenticationSuccessHandler();
        savedRequestHandler.setRequestCache(requestCache);
        return new OidcLocalUserAuthenticationSuccessHandler(identityMapper, accountLookup, savedRequestHandler,
                deniedFailureHandler);
    }

    DiscardingOAuth2AuthorizedClientRepository discardingAuthorizedClientRepository() {
        return new DiscardingOAuth2AuthorizedClientRepository();
    }
}
