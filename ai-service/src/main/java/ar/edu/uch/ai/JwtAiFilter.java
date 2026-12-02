package ar.edu.uch.ai;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import javax.crypto.SecretKey;
import java.io.*;
import java.nio.charset.StandardCharsets;

@Component @Order(1)
class JwtAiFilter implements Filter {
    private final SecretKey key;
    JwtAiFilter(@Value("${JWT_SECRET:change-me-this-secret-must-be-at-least-32-bytes-long}") String secret) {
        key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
    }
    @Override public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain) throws IOException, ServletException {
        var req = (HttpServletRequest) request; var res = (HttpServletResponse) response;
        if ("/actuator/health".equals(req.getRequestURI())) { chain.doFilter(request, response); return; }
        String auth = req.getHeader("Authorization"), subject;
        try {
            if (auth == null || !auth.startsWith("Bearer ")) throw new IllegalArgumentException();
            var claims = Jwts.parser().verifyWith(key).build().parseSignedClaims(auth.substring(7)).getPayload();
            subject = claims.getSubject();
            if (subject == null || subject.isBlank() || subject.length() > 200) throw new IllegalArgumentException();
        } catch (Exception e) {
            res.setStatus(401); res.setContentType("application/json");
            res.getWriter().write("{\"code\":\"UNAUTHORIZED\",\"message\":\"Iniciá sesión nuevamente para consultar al asistente.\"}"); return;
        }
        req.setAttribute("userId", subject);
        if ("POST".equals(req.getMethod()) && "/chat".equals(req.getRequestURI())) {
            byte[] bytes = req.getInputStream().readNBytes(32769);
            if (bytes.length > 32768) { res.setStatus(413); return; }
            var stream = new ByteArrayInputStream(bytes);
            req = new HttpServletRequestWrapper(req) {
                @Override public ServletInputStream getInputStream() {
                    return new ServletInputStream() {
                        @Override public int read() { return stream.read(); }
                        @Override public boolean isFinished() { return stream.available() == 0; }
                        @Override public boolean isReady() { return true; }
                        @Override public void setReadListener(ReadListener listener) { throw new UnsupportedOperationException(); }
                    };
                }
                @Override public BufferedReader getReader() { return new BufferedReader(new InputStreamReader(getInputStream(), StandardCharsets.UTF_8)); }
            };
        }
        chain.doFilter(req, response);
    }
}
