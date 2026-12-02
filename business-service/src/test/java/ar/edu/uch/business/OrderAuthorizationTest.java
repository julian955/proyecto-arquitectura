package ar.edu.uch.business;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.server.ResponseStatusException;
import java.math.BigDecimal;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class OrderAuthorizationTest {
    @Test void onlyOwnerOrAdminCanReadAnOrder() {
        var facade = mock(BusinessFacade.class);
        var controller = new BusinessController(facade, mock(ProductRepository.class));
        var id = UUID.randomUUID();
        var order = new OrderDtos.OrderResponse(id, "owner", BigDecimal.ONE, List.of());
        when(facade.get(id)).thenReturn(order);
        var request = new MockHttpServletRequest();
        request.setAttribute("role", "CLIENT"); request.setAttribute("userId", "other-user");
        assertEquals(404, assertThrows(ResponseStatusException.class, () -> controller.get(id, request)).getStatusCode().value());
        request.setAttribute("userId", "owner"); assertEquals(order, controller.get(id, request));
        request.setAttribute("userId", "administrator"); request.setAttribute("role", "ADMIN");
        assertEquals(order, controller.get(id, request));
    }
}
