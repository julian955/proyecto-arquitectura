package ar.edu.uch.business;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

@Component @Order(1)
public class JwtBusinessFilter implements Filter {
 private final SecretKey key;
 public JwtBusinessFilter(@Value("${JWT_SECRET:change-me-this-secret-must-be-at-least-32-bytes-long}") String secret){key=Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));}
 @Override public void doFilter(ServletRequest request,ServletResponse response,FilterChain chain)throws IOException,ServletException{
   HttpServletRequest req=(HttpServletRequest)request; HttpServletResponse res=(HttpServletResponse)response;
   if(req.getRequestURI().startsWith("/actuator/")){chain.doFilter(request,response);return;}
   String auth=req.getHeader(HttpHeaders.AUTHORIZATION);
   if(auth==null||!auth.startsWith("Bearer ")){res.sendError(401);return;}
   try{
     var claims=Jwts.parser().verifyWith(key).build().parseSignedClaims(auth.substring(7)).getPayload();
     req.setAttribute("userId",claims.getSubject()); req.setAttribute("role",claims.get("role",String.class));
     chain.doFilter(request,response);
   }catch(Exception e){res.sendError(401);}
 }
}
