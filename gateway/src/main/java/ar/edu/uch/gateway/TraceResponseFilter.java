package ar.edu.uch.gateway;

import io.micrometer.tracing.Tracer;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

@Component
public class TraceResponseFilter implements GlobalFilter, Ordered {
    private final Tracer tracer;

    public TraceResponseFilter(Tracer tracer) {
        this.tracer = tracer;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        var span = tracer.currentSpan();
        if (span != null) {
            exchange.getResponse().getHeaders().set("X-Trace-Id", span.context().traceId());
        }
        return chain.filter(exchange);
    }

    @Override
    public int getOrder() {
        return -90;
    }
}
