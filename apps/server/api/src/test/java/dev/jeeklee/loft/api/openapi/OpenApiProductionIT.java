package dev.jeeklee.loft.api.openapi;

import static org.assertj.core.api.Assertions.assertThat;

import dev.jeeklee.loft.support.IntegrationTest;
import dev.jeeklee.loft.support.LoftHttp;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import org.springdoc.webmvc.api.OpenApiWebMvcResource;
import org.springdoc.webmvc.ui.SwaggerWelcomeWebMvc;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.ApplicationContext;

/**
 * Production (no profile) publishes no API description: springdoc's endpoints do not exist, and the paths are not
 * public either (anonymous → 401 like any unknown path), so enabling springdoc by mistake would expose nothing.
 */
@IntegrationTest
class OpenApiProductionIT {

    @LocalServerPort
    int port;

    @Autowired
    ApplicationContext context;

    @Test
    void springdocEndpointsDoNotExist() {
        assertThat(context.getBeanNamesForType(OpenApiWebMvcResource.class)).isEmpty();
        assertThat(context.getBeanNamesForType(SwaggerWelcomeWebMvc.class)).isEmpty();
    }

    @Test
    void apiDocsAndSwaggerUiAreNotPublic() {
        LoftHttp http = new LoftHttp(port);
        for (String path : new String[] {
            "/v3/api-docs",
            "/v3/api-docs.yaml",
            "/v3/api-docs/swagger-config",
            "/swagger-ui.html",
            "/swagger-ui/index.html"
        }) {
            HttpResponse<String> response = http.get(path, null);
            assertThat(response.statusCode()).as(path).isEqualTo(401);
            assertThat(response.body()).as(path).contains("\"code\":\"COM-401\"");
        }
    }
}
