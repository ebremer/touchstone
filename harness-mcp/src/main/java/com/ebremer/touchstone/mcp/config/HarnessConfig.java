package com.ebremer.touchstone.mcp.config;

import java.time.Duration;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import com.ebremer.touchstone.mcp.definitions.TestDefinitions;
import com.ebremer.touchstone.mcp.run.RunStore;
import io.modelcontextprotocol.spec.McpStreamableServerTransportProvider;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.ApplicationListener;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.core.Ordered;

/** Wires the harness-core services the MCP tools sit on top of. */
@Configuration
@EnableConfigurationProperties({TouchstoneProperties.class, ClientSessionProperties.class, DriverProperties.class,
        McpEndpointProperties.class})
public class HarnessConfig {

    private static final Logger log = LoggerFactory.getLogger(HarnessConfig.class);

    /** Ahead of everything else that answers over HTTP; over stdio there is no server to put it in. */
    @Bean
    FilterRegistrationBean<McpEndpointGuard> mcpEndpointGuard(McpEndpointProperties allowed) {
        FilterRegistrationBean<McpEndpointGuard> guard = new FilterRegistrationBean<>(new McpEndpointGuard(allowed));
        guard.setOrder(Ordered.HIGHEST_PRECEDENCE);
        return guard;
    }

    @Bean
    Catalog catalog(TouchstoneProperties props) {
        return new Catalog(props);
    }

    @Bean
    Targets targets(TouchstoneProperties props) {
        return new Targets(props);
    }

    @Bean
    TestDefinitions testDefinitions(TouchstoneProperties props, Catalog catalog) {
        return new TestDefinitions(props, catalog);
    }

    /** Async runs execute here (DESIGN.md paragraph 6: virtual-thread executor). */
    @Bean(destroyMethod = "shutdown")
    ExecutorService runExecutor() {
        return Executors.newVirtualThreadPerTaskExecutor();
    }

    /** Closed after the runs and the drives, whose last spans it sends. */
    @Bean(destroyMethod = "close")
    Traces traces() {
        return Traces.of(System.getenv());
    }

    /** Closed before {@link #runExecutor}, which its runs use. */
    @Bean(destroyMethod = "close")
    RunStore runStore(TouchstoneProperties props, Catalog catalog, TestDefinitions definitions,
                      ExecutorService runExecutor, Traces traces) {
        return new RunStore(props, catalog.all(), definitions, runExecutor, traces);
    }

    /**
     * The runs are told first (D-0149), and then the connected clients' event streams are ended. Closing the
     * context stops the web server before it closes any bean, and that waits for the requests under way:
     * a stream is one, open as long as its client is, so it held the server for as long as it may wait.
     */
    @Bean
    ApplicationListener<ContextClosedEvent> stopRuns(RunStore runStore,
            ObjectProvider<McpStreamableServerTransportProvider> transports) {
        return closed -> {
            runStore.stop();
            transports.forEach(transport -> {
                try {
                    transport.closeGracefully().block(Duration.ofSeconds(5));
                } catch (RuntimeException e) {
                    // The web server then waits for the streams, as it did before.
                    log.warn("the clients' event streams could not be ended: {}", e.toString());
                }
            });
        };
    }
}
