package com.example.claims.identity;
import org.springframework.web.bind.annotation.*;
import org.springframework.security.web.csrf.CsrfToken;
import java.util.Map;
@RestController @RequestMapping("/api/v1")
public class IdentityController {
    private final Actor.Current current;public IdentityController(Actor.Current current){this.current=current;}
    @GetMapping("/auth/csrf") public Map<String,String> csrf(CsrfToken token){return Map.of("token",token.getToken(),"headerName",token.getHeaderName());}
    @GetMapping("/me") public Actor me(){return current.get();}
}
