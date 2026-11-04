package dev.jeeklee.loft.api.config;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The single source of time for the backend. Bean-definition overriding is off, so a test pins time
 * with {@code @MockitoBean}/{@code @TestBean} on {@code Clock}, not by declaring another
 * {@code clock} bean.
 */
@Configuration(proxyBeanMethods = false)
public class ClockConfig {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }
}
