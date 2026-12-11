package br.com.fiap.vehiclecore.web;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class WebhookSecretFilterTest {

    @Test
    void shouldSkipWhenSecretIsNotConfigured() throws Exception {
        MockFilterChain chain = new MockFilterChain();
        new WebhookSecretFilter("").doFilter(new MockHttpServletRequest("POST", "/webhooks/payments"),
                new MockHttpServletResponse(), chain);
        assertThat(chain.getRequest()).isNotNull();
    }

    @Test
    void shouldNotProtectOtherRoutes() throws Exception {
        MockFilterChain chain = new MockFilterChain();
        new WebhookSecretFilter("s").doFilter(new MockHttpServletRequest("POST", "/vehicles"),
                new MockHttpServletResponse(), chain);
        assertThat(chain.getRequest()).isNotNull();
    }
}
