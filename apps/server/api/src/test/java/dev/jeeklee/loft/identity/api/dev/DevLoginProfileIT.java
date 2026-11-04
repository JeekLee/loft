package dev.jeeklee.loft.identity.api.dev;

import static org.assertj.core.api.Assertions.assertThat;

import dev.jeeklee.loft.support.IntegrationTest;
import dev.jeeklee.loft.support.LoftHttp;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.ApplicationContext;

/**
 * Review Focus 1: the production configuration (no profile, as {@code compose.prod.yml} runs it) has no dev
 * login. The bean is absent and the path is a plain 404, even with a valid CSRF pair.
 */
@IntegrationTest
class DevLoginProfileIT {

    @LocalServerPort
    int port;

    @Autowired
    ApplicationContext context;

    @Test
    void noDevLoginBeanInProduction() {
        assertThat(context.getBeanNamesForType(DevLoginController.class)).isEmpty();
    }

    @Test
    void devLoginIs404InProduction() {
        HttpResponse<String> response =
                new LoftHttp(port).send("POST", "/api/dev/login", null, "{\"email\":\"a@example.com\"}", true);

        assertThat(response.statusCode()).isEqualTo(404);
        assertThat(response.body()).contains("\"code\":\"COM-404\"");
        assertThat(LoftHttp.setCookie(response, LoftHttp.SESSION_COOKIE)).isEmpty();
    }
}
