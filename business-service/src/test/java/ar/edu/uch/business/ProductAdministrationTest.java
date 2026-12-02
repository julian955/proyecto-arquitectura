package ar.edu.uch.business;

import org.junit.jupiter.api.*;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.server.ResponseStatusException;
import java.math.BigDecimal;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ProductAdministrationTest {
    BusinessFacade facade = mock(BusinessFacade.class);
    BusinessController controller = new BusinessController(facade, mock(ProductRepository.class));
    MockHttpServletRequest admin = new MockHttpServletRequest();
    @BeforeEach void setup() { admin.setAttribute("role", "ADMIN"); }
    @Test void createsProductWithValidatedDataAndDefaultZeroStock() {
        when(facade.createProduct(any())).thenAnswer(call -> call.getArgument(0));
        var product = controller.create(new BusinessController.ProductRequest("  Nuevo artículo  ", new BigDecimal("150.50"), null, null), admin);
        assertEquals("Nuevo artículo", product.name); assertEquals(new BigDecimal("150.50"), product.price); assertEquals(0, product.stock);
    }
    @Test void onlyAdminCanCreateOrChangeStock() {
        var client = new MockHttpServletRequest(); client.setAttribute("role", "CLIENT");
        var body = new BusinessController.ProductRequest("Nuevo", BigDecimal.ONE, 10, 0L);
        assertEquals(403, assertThrows(ResponseStatusException.class, () -> controller.create(body, client)).getStatusCode().value());
        assertEquals(403, assertThrows(ResponseStatusException.class, () -> controller.update(1L, body, client)).getStatusCode().value());
        verifyNoInteractions(facade);
    }
    @Test void refusesInvalidNamesPricesAndNegativeStockBeforePersistence() {
        for (var body : java.util.List.of(
                new BusinessController.ProductRequest(" ", BigDecimal.ONE, 0, null),
                new BusinessController.ProductRequest("Nombre", new BigDecimal("-1"), 0, null),
                new BusinessController.ProductRequest("Nombre", new BigDecimal("1.234"), 0, null),
                new BusinessController.ProductRequest("Nombre", BigDecimal.ONE, -1, null),
                new BusinessController.ProductRequest(null, BigDecimal.ONE, 0, null))) {
            assertEquals(400, assertThrows(ResponseStatusException.class, () -> controller.create(body, admin)).getStatusCode().value());
        }
        verifyNoInteractions(facade);
    }
    @Test void updatesStockWithTheVersionReadByTheClient() {
        controller.update(12L, new BusinessController.ProductRequest(null, null, 0, 4L), admin);
        verify(facade).updateProduct(12L, null, null, 0, 4L);
    }
    @Test void refusesUpdatesWithoutVersionOrWithoutChanges() {
        assertEquals(400, assertThrows(ResponseStatusException.class, () -> controller.update(12L, new BusinessController.ProductRequest(null, null, 5, null), admin)).getStatusCode().value());
        assertEquals(400, assertThrows(ResponseStatusException.class, () -> controller.update(12L, new BusinessController.ProductRequest(null, null, null, 0L), admin)).getStatusCode().value());
        verifyNoInteractions(facade);
    }
}
