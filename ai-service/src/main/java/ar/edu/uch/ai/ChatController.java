package ar.edu.uch.ai;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.*;

@RestController
class ChatController {
    private final ChatService service;
    ChatController(ChatService service) { this.service = service; }
    @PostMapping("/chat")
    ChatService.Response chat(@RequestBody ChatService.Request body, HttpServletRequest request) {
        return service.chat(body, (String) request.getAttribute("userId"), request.getRemoteAddr(), request.getHeader("Authorization"));
    }
}
